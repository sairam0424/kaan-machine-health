package app.kaan

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kaan.capture.CaptureExporter
import app.kaan.capture.RawCapture
import app.kaan.capture.ScanSession
import app.kaan.capture.toCaptureData
import app.kaan.domain.CaptureFiles
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckOutcome
import app.kaan.domain.CheckRecord
import app.kaan.domain.Explainer
import app.kaan.domain.JsonFileMachineRepository
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.domain.Problem
import java.io.File
import java.io.IOException
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CancellationException

/** Which screen is showing. */
sealed interface Screen {
    data object MachineList : Screen
    data class MachineDetail(val id: String) : Screen
    data class Checking(val id: String, val phase: CheckPhase) : Screen
    data class Result(val id: String, val result: ResultUi) : Screen
    data object Lab : Screen
}

sealed interface CheckPhase {
    data class GetReady(val secondsLeft: Int) : CheckPhase
    data class Recording(val elapsedMs: Long, val totalMs: Long) : CheckPhase
    data object Analysing : CheckPhase
}

sealed interface ResultUi {
    data class BaselineSaved(val have: Int, val need: Int) : ResultUi
    data class Scored(val record: CheckRecord) : ResultUi
    data class Rejected(val problems: List<Problem>) : ResultUi
    data class Failed(val message: String) : ResultUi
}

/** What the Lab screen is doing. */
sealed interface LabUi {
    data object Idle : LabUi
    data class Recording(val elapsedMs: Long, val totalMs: Long, val samples: Int) : LabUi
    data class Done(val lines: List<String>, val folder: String) : LabUi
    data class Failed(val message: String) : LabUi
}

/**
 * Holds what the screens show and runs the check workflow. There is exactly one per process (see
 * [KaanApp]), so recreating the Activity never orphans a running scan. Compose state is written on
 * the main thread only: background work posts through [main]. Only one recording runs at a time,
 * because there is one microphone and one accelerometer.
 */
class AppController(private val context: Context) {
    private val repository = JsonFileMachineRepository(File(context.filesDir, "machines"))
    private val prefs = context.getSharedPreferences("kaan", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var cancelRequested = false

    @Volatile
    private var scanRunning = false

    var machines by mutableStateOf(emptyList<Machine>()); private set
    var unreadableFiles by mutableStateOf(emptyList<String>()); private set
    var language by mutableStateOf(readLanguage()); private set
    var screen by mutableStateOf<Screen>(Screen.MachineList); private set
    var lab by mutableStateOf<LabUi>(LabUi.Idle); private set

    init {
        refresh()
    }

    fun machine(id: String): Machine? = machines.firstOrNull { it.id == id }

    fun open(target: Screen) {
        screen = target
    }

    fun toggleLanguage() {
        language = if (language == Language.EN) Language.HI else Language.EN
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    fun addMachine(name: String, kind: MachineKind): Machine {
        val machine = Machine(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Machine" },
            kind = kind,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        repository.save(machine)
        refresh()
        return machine
    }

    fun deleteMachine(id: String) {
        repository.delete(id)
        refresh()
        screen = Screen.MachineList
    }

    /** Forget the learned normal (the history is kept) so the machine can be taught again. */
    fun resetBaseline(id: String) {
        val machine = repository.get(id) ?: return
        repository.save(machine.withoutBaseline())
        refresh()
    }

    fun cancelScan() {
        cancelRequested = true
    }

    /** The sensors stop when the app is not visible, so a recording cannot continue in the background. */
    fun onActivityStopped() {
        if (scanRunning) cancelRequested = true
    }

    /** Counts down, records 30 seconds, analyses on the phone and saves the result. */
    fun startCheck(machineId: String) {
        if (scanRunning || machine(machineId) == null) return
        scanRunning = true
        cancelRequested = false
        screen = Screen.Checking(machineId, CheckPhase.GetReady(PRE_ROLL_SECONDS))
        Thread({
            try {
                for (left in PRE_ROLL_SECONDS downTo 1) {
                    post { screen = Screen.Checking(machineId, CheckPhase.GetReady(left)) }
                    Thread.sleep(1000)
                    if (cancelRequested) throw CancellationException()
                }
                buzz(60)
                val raw = ScanSession(context).run(SCAN_MS, isCancelled = { cancelRequested }) { p ->
                    post { screen = Screen.Checking(machineId, CheckPhase.Recording(p.elapsedMs, p.totalMs)) }
                }
                buzz(200)
                post { screen = Screen.Checking(machineId, CheckPhase.Analysing) }
                // Read the machine again now: the copy from 36 seconds ago may be out of date.
                val machine = repository.get(machineId) ?: throw IllegalStateException("This machine no longer exists.")
                val result = persist(analyse(machine, raw))
                post {
                    refresh()
                    screen = Screen.Result(machineId, result)
                }
            } catch (e: CancellationException) {
                post { screen = Screen.MachineDetail(machineId) }
            } catch (e: Exception) {
                Log.w(TAG, "check failed", e)
                post { screen = Screen.Result(machineId, ResultUi.Failed(e.message ?: e.javaClass.simpleName)) }
            } finally {
                scanRunning = false
            }
        }, "kaan-check").start()
    }

    /** Records 30 seconds and saves the raw data without scoring it (field recordings). */
    fun startLab(label: String) {
        if (scanRunning) return
        scanRunning = true
        cancelRequested = false
        lab = LabUi.Recording(0, SCAN_MS, 0)
        Thread({
            try {
                val raw = ScanSession(context).run(SCAN_MS, isCancelled = { cancelRequested }) { p ->
                    post { lab = LabUi.Recording(p.elapsedMs, p.totalMs, p.imuSamples) }
                }
                val lines = LabAnalysis.summarise(raw)
                val folder = CaptureExporter.write(context, label, raw)
                CaptureExporter.prune(context)
                post { lab = LabUi.Done(lines, folder.absolutePath) }
            } catch (e: CancellationException) {
                post { lab = LabUi.Idle }
            } catch (e: Exception) {
                Log.w(TAG, "lab recording failed", e)
                post { lab = LabUi.Failed(e.message ?: e.javaClass.simpleName) }
            } finally {
                scanRunning = false
            }
        }, "kaan-lab").start()
    }

    fun reportText(machineId: String): String? {
        val machine = machine(machineId) ?: return null
        val lines = Explainer.reportLines(machine, machine.checks.lastOrNull(), language, ZoneId.systemDefault())
        return lines.joinToString("\n")
    }

    fun shareReport(machineId: String) {
        val text = reportText(machineId) ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Runs the check on the worker thread. The conversion is the same one the laptop tools use. */
    private fun analyse(machine: Machine, raw: RawCapture): CheckOutcome {
        val stamp = CaptureExporter.timestamp()
        val input = CaptureFiles.toRecordingInput(raw.toCaptureData(machine.name, stamp))
        val outcome = CheckEngine.run(machine, input, System.currentTimeMillis())
        // Raw data is kept on the phone so field recordings can be analysed and thresholds calibrated.
        val tag = when (outcome) {
            is CheckOutcome.BaselineAdded -> "baseline"
            is CheckOutcome.Scored -> "check"
            is CheckOutcome.Rejected -> "rejected"
        }
        // A failed export must not lose the check result, but it must not be silent either.
        try {
            CaptureExporter.write(context, "${machine.name}_$tag", raw, stamp)
            CaptureExporter.prune(context)
        } catch (e: IOException) {
            Log.w(TAG, "could not save the raw recording", e)
        }
        return outcome
    }

    /** Saves on the worker thread, so a full disk becomes a message instead of a crash on the main thread. */
    private fun persist(outcome: CheckOutcome): ResultUi = try {
        when (outcome) {
            is CheckOutcome.BaselineAdded -> {
                repository.save(outcome.machine)
                ResultUi.BaselineSaved(outcome.have, outcome.need)
            }
            is CheckOutcome.Scored -> {
                repository.save(outcome.machine)
                ResultUi.Scored(outcome.record)
            }
            is CheckOutcome.Rejected -> ResultUi.Rejected(outcome.problems)
        }
    } catch (e: IOException) {
        Log.w(TAG, "could not save the machine", e)
        ResultUi.Failed("Could not save the result (is the phone storage full?). ${e.message.orEmpty()}")
    }

    private fun refresh() {
        val loaded = repository.loadAll()
        machines = loaded.machines
        unreadableFiles = loaded.unreadableFiles
    }

    private fun readLanguage(): Language =
        runCatching { Language.valueOf(prefs.getString(KEY_LANGUAGE, null) ?: Language.EN.name) }
            .getOrDefault(Language.EN)

    private fun post(block: () -> Unit) {
        main.post(block)
    }

    private fun buzz(ms: Long) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    companion object {
        const val SCAN_MS = 30_000L
        const val PRE_ROLL_SECONDS = 3
        private const val TAG = "Kaan"
        private const val KEY_LANGUAGE = "language"
    }
}
