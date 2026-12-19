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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kaan.capture.CaptureExporter
import app.kaan.capture.RawCapture
import app.kaan.capture.ScanSession
import app.kaan.capture.toCaptureData
import app.kaan.domain.CaptureFiles
import app.kaan.domain.CancelAction
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckOutcome
import app.kaan.domain.CheckPersistence
import app.kaan.domain.CheckRecord
import app.kaan.domain.Explainer
import app.kaan.domain.JsonFileMachineRepository
import app.kaan.domain.Language
import app.kaan.domain.LeftScreenAction
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.domain.PersistResult
import app.kaan.domain.Problem
import app.kaan.domain.SampleMachine
import app.kaan.domain.ScanLifecycle
import app.kaan.domain.ScanPhase
import app.kaan.ui.Ui
import java.io.File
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
    data class Recording(val elapsedMs: Long, val totalMs: Long, val vibration: Float = 0f, val sound: Float = 0f) : CheckPhase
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

    /** Counting down so the phone can be put on the machine before the recording starts. */
    data class GetReady(val secondsLeft: Int) : LabUi
    data class Recording(
        val elapsedMs: Long,
        val totalMs: Long,
        val samples: Int,
        val vibration: Float = 0f,
        val sound: Float = 0f,
    ) : LabUi

    /** The recording is complete and is being written to the phone. It can no longer be cancelled. */
    data object Saving : LabUi
    data class Done(val lines: List<String>, val folder: String) : LabUi
    data class Failed(val message: String) : LabUi
}

/**
 * Holds what the screens show and runs the check workflow. There is exactly one per process (see
 * [KaanApp]), so recreating the Activity never orphans a running scan. Compose state is written on
 * the main thread only: background work posts through [main]. Only one recording runs at a time,
 * because there is one microphone and one accelerometer.
 *
 * Ordinary checks keep nothing but the machine's own file (spectra and history). Only the Lab
 * screen saves a raw recording, because the user asked for one there.
 */
class AppController(private val context: Context) {
    private val repository = JsonFileMachineRepository(File(context.filesDir, "machines"))
    private val prefs = context.getSharedPreferences("kaan", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    /** The rules for one scan at a time: countdown, recording, then analysing and saving. */
    private val scan = ScanLifecycle()

    var machines by mutableStateOf(emptyList<Machine>()); private set
    var unreadableFiles by mutableStateOf(emptyList<String>()); private set
    var language by mutableStateOf(readLanguage()); private set
    var screen by mutableStateOf<Screen>(Screen.MachineList); private set
    var lab by mutableStateOf<LabUi>(LabUi.Idle); private set

    /** Raw recordings saved by the Lab screen and still on the phone. */
    var recordingCount by mutableStateOf(0); private set

    /** True from the Lab's countdown until its recording is saved, so the screen can lock its controls. */
    val labBusy: Boolean get() = lab is LabUi.GetReady || lab is LabUi.Recording || lab is LabUi.Saving

    /** True while the "stop this recording?" question is on screen. */
    var cancelPrompt by mutableStateOf(false); private set

    /** False until the user has seen the welcome pages once. */
    var onboarded by mutableStateOf(prefs.getBoolean(KEY_ONBOARDED, false)); private set

    /** A message the user must see (for example a failed save), shown until dismissed. */
    var notice by mutableStateOf<String?>(null); private set

    init {
        val loaded = repository.loadAll()
        machines = loaded.machines
        unreadableFiles = loaded.unreadableFiles
    }

    fun machine(id: String): Machine? = machines.firstOrNull { it.id == id }

    fun open(target: Screen) {
        if (target == Screen.Lab) recordingCount = CaptureExporter.count(context)
        screen = target
    }

    /** Shows [message] until the user dismisses it. */
    fun tell(message: String) {
        notice = message
    }

    fun dismissNotice() {
        notice = null
    }

    fun finishOnboarding() {
        onboarded = true
        prefs.edit().putBoolean(KEY_ONBOARDED, true).apply()
    }

    fun chooseLanguage(target: Language) {
        if (language == target) return
        language = target
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    /**
     * Opens the built-in example machine, for people with no machine at hand. It is rebuilt each time so
     * its newest check is always "a few hours ago": a sample that aged on the phone would look like a real log.
     */
    fun openSample() {
        val sample = SampleMachine.create(System.currentTimeMillis())
        guarded("Could not open the sample", "सैंपल नहीं खुल सका") { repository.save(sample) } ?: return
        replaceMachine(sample)
        screen = Screen.MachineDetail(sample.id)
    }

    /** True while the Add machine dialog has been asked for from another screen (for example the sample). */
    var addMachineRequested by mutableStateOf(false); private set

    /** Goes to the machine list and opens the Add machine dialog there. */
    fun requestAddMachine() {
        addMachineRequested = true
        screen = Screen.MachineList
    }

    fun addMachineRequestHandled() {
        addMachineRequested = false
    }

    fun toggleLanguage() {
        language = if (language == Language.EN) Language.HI else Language.EN
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    /** Returns the new machine, or null when it could not be saved (the user is told why). */
    fun addMachine(name: String, kind: MachineKind): Machine? {
        val machine = Machine(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Machine" },
            kind = kind,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        guarded("Could not save the machine", "मशीन सहेजी नहीं जा सकी") { repository.save(machine) } ?: return null
        replaceMachine(machine)
        return machine
    }

    fun deleteMachine(id: String) {
        guarded("Could not delete the machine", "मशीन हटाई नहीं जा सकी") { repository.delete(id) } ?: return
        machines = machines.filterNot { it.id == id }
        screen = Screen.MachineList
    }

    /** Forget the learned normal (the history is kept) so the machine can be taught again. */
    fun resetBaseline(id: String) {
        // The example machine is fixed example data: resetting it would leave a fake history over a real baseline.
        if (machine(id)?.isSample == true) return
        guarded("Could not reset this machine", "मशीन रीसेट नहीं हो सकी") {
            val machine = repository.get(id) ?: return@guarded
            val reset = machine.withoutBaseline()
            repository.save(reset)
            replaceMachine(reset)
        }
    }

    /**
     * Cancel or Back during a scan. Asks first once recording has started, because stopping throws
     * away up to 30 s of work; cancels at once during the countdown; does nothing once the
     * recording is finished and being saved, because there is nothing left to stop.
     */
    fun requestCancel() {
        when (scan.requestCancel()) {
            CancelAction.ASK_FIRST -> cancelPrompt = true
            CancelAction.CANCEL_NOW -> cancelScan()
            CancelAction.IGNORE -> Unit
        }
    }

    /** The user chose to keep recording. */
    fun keepRecording() {
        cancelPrompt = false
    }

    fun cancelScan() {
        cancelPrompt = false
        scan.confirmCancel()
    }

    /**
     * Counts how often the app came back to the front. Screens watch it to re-read things that can change while the
     * app is away, such as the microphone permission switched on under Settings.
     */
    var resumeCount by mutableIntStateOf(0); private set

    fun onActivityResumed() {
        resumeCount++
    }

    /** The sensors stop when the app is not visible, so a recording cannot continue in the background. */
    fun onActivityStopped() {
        if (scan.onLeftScreen() != LeftScreenAction.STOP_AND_TELL) return
        // Do not bury a message the user has not read yet (for example a failed save).
        if (notice == null) {
            notice = Ui.t(
                language,
                "The recording stopped because Kaan left the screen. Nothing was saved. Keep the app open while recording.",
                "Kaan के स्क्रीन से हटने पर रिकॉर्डिंग रुक गई। कुछ भी सहेजा नहीं गया। रिकॉर्डिंग के दौरान ऐप खुला रखें।",
            )
        }
    }

    /** Counts down, records 30 seconds, analyses on the phone and saves the result. */
    fun startCheck(machineId: String) {
        val machine = machine(machineId) ?: return
        if (machine.isSample) {
            tell(Ui.t(language, "This is example data, not a real machine, so it cannot be checked. Add your own machine to record.",
                "यह उदाहरण का डेटा है, असली मशीन नहीं, इसलिए इसकी जाँच नहीं हो सकती। रिकॉर्ड करने के लिए अपनी मशीन जोड़ें।"))
            return
        }
        if (!scan.start()) return
        // A machine whose sound baseline was made with one microphone source must be checked with the same one.
        val requiredSource = machine.sound?.audioSource
        screen = Screen.Checking(machineId, CheckPhase.GetReady(PRE_ROLL_SECONDS))
        Thread({
            try {
                for (left in PRE_ROLL_SECONDS downTo 1) {
                    post { screen = Screen.Checking(machineId, CheckPhase.GetReady(left)) }
                    Thread.sleep(1000)
                    if (scan.cancelRequested) throw CancellationException()
                }
                buzz(60)
                scan.recordingStarted()
                val raw = ScanSession(context).run(
                    SCAN_MS, isCancelled = { scan.cancelRequested }, requiredAudioSource = requiredSource,
                ) { p ->
                    post { screen = Screen.Checking(machineId, CheckPhase.Recording(p.elapsedMs, p.totalMs, p.vibrationLevel, p.soundLevel)) }
                }
                // From here the recording is complete and will be saved: there is nothing left to cancel.
                scan.recordingEnded()
                post { cancelPrompt = false }
                buzz(200)
                post { screen = Screen.Checking(machineId, CheckPhase.Analysing) }
                // Read the machine again now: the copy from before the recording may be out of date.
                val current = repository.get(machineId) ?: throw IllegalStateException("This machine no longer exists.")
                val persisted = CheckPersistence.apply(repository, analyse(current, raw))
                post {
                    when (persisted) {
                        is PersistResult.BaselineSaved -> replaceMachine(persisted.machine)
                        is PersistResult.Scored -> replaceMachine(persisted.machine)
                        is PersistResult.Rejected, is PersistResult.SaveFailed -> Unit
                    }
                    screen = Screen.Result(machineId, persisted.toUi())
                }
            } catch (e: CancellationException) {
                post { screen = Screen.MachineDetail(machineId) }
            } catch (e: Exception) {
                Log.w(TAG, "check failed", e)
                post { screen = Screen.Result(machineId, ResultUi.Failed(e.message ?: e.javaClass.simpleName)) }
            } finally {
                scan.finish()
                post { cancelPrompt = false }
            }
        }, "kaan-check").start()
    }

    /** Records 30 seconds and saves the raw data without scoring it (field recordings). */
    fun startLab(label: String) {
        if (!scan.start()) return
        lab = LabUi.GetReady(LAB_PRE_ROLL_SECONDS)
        Thread({
            try {
                // Time to put the phone on the machine: the countdown is not recorded.
                for (left in LAB_PRE_ROLL_SECONDS downTo 1) {
                    post { lab = LabUi.GetReady(left) }
                    Thread.sleep(1000)
                    if (scan.cancelRequested) throw CancellationException()
                }
                buzz(60)
                scan.recordingStarted()
                post { lab = LabUi.Recording(0, SCAN_MS, 0) }
                val raw = ScanSession(context).run(SCAN_MS, isCancelled = { scan.cancelRequested }) { p ->
                    post { lab = LabUi.Recording(p.elapsedMs, p.totalMs, p.imuSamples, p.vibrationLevel, p.soundLevel) }
                }
                scan.recordingEnded()
                post {
                    cancelPrompt = false
                    lab = LabUi.Saving
                }
                buzz(200)
                // Save first: the recording is the point of a field trip, the summary is a bonus.
                val folder = CaptureExporter.write(context, label, raw)
                CaptureExporter.prune(context)
                val lines = LabAnalysis.summarise(raw)
                val count = CaptureExporter.count(context)
                post {
                    recordingCount = count
                    lab = LabUi.Done(lines, folder.absolutePath)
                }
            } catch (e: CancellationException) {
                post { lab = LabUi.Idle }
            } catch (e: Exception) {
                Log.w(TAG, "lab recording failed", e)
                post { lab = LabUi.Failed(e.message ?: e.javaClass.simpleName) }
            } finally {
                scan.finish()
                post { cancelPrompt = false }
            }
        }, "kaan-lab").start()
    }

    /** Deletes every raw recording the Lab screen saved. */
    fun deleteRecordings() {
        if (scan.phase != ScanPhase.IDLE) return
        Thread({
            val removal = try {
                CaptureExporter.deleteAll(context)
            } catch (e: Exception) {
                Log.w(TAG, "could not delete recordings", e)
                null
            }
            val left = CaptureExporter.count(context)
            post {
                recordingCount = left
                if (removal != null && removal.failed == 0) lab = LabUi.Idle
                // "Deleted" is only said for what is really gone: raw microphone recordings can hold speech.
                notice = when {
                    removal == null -> Ui.t(language, "Some recordings could not be deleted.", "कुछ रिकॉर्डिंग हटाई नहीं जा सकीं।")
                    removal.failed > 0 -> Ui.t(language,
                        "Deleted ${removal.removed} recording(s). ${removal.failed} could not be deleted and are still on this phone.",
                        "${removal.removed} रिकॉर्डिंग हटाई गईं। ${removal.failed} हटाई नहीं जा सकीं और अब भी इस फ़ोन पर हैं।")
                    else -> Ui.t(language, "Deleted ${removal.removed} recording(s) from this phone.", "इस फ़ोन से ${removal.removed} रिकॉर्डिंग हटाई गईं।")
                }
            }
        }, "kaan-cleanup").start()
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
        val input = CaptureFiles.toRecordingInput(raw.toCaptureData(machine.name, CaptureExporter.timestamp()))
        return CheckEngine.run(machine, input, System.currentTimeMillis())
    }

    private fun PersistResult.toUi(): ResultUi = when (this) {
        is PersistResult.BaselineSaved -> ResultUi.BaselineSaved(have, need)
        is PersistResult.Scored -> ResultUi.Scored(record)
        is PersistResult.Rejected -> ResultUi.Rejected(problems)
        is PersistResult.SaveFailed ->
            ResultUi.Failed("Could not save the result (is the phone storage full?) $reason")
    }

    /** Puts [machine] into the list (new or updated) without re-reading every file. */
    private fun replaceMachine(machine: Machine) {
        val others = machines.filterNot { it.id == machine.id }
        machines = (others + machine).sortedBy { it.createdAtEpochMs }
    }

    /** Runs a storage call on the main thread; a failure becomes a visible [notice], never a crash. */
    private fun <T> guarded(en: String, hi: String, block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, en, e)
        val reason = e.message ?: e.javaClass.simpleName
        notice = Ui.t(language, "$en ($reason).", "$hi ($reason)।")
        null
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

        /** Longer than a check's: in the field the phone must be carried to and set on the machine. */
        const val LAB_PRE_ROLL_SECONDS = 5
        private const val TAG = "Kaan"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_ONBOARDED = "onboarded"
    }
}
