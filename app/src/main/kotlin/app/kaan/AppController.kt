package app.kaan

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import app.kaan.domain.CancellableWait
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
import app.kaan.domain.MachineNames
import app.kaan.domain.PersistResult
import app.kaan.domain.Problem
import app.kaan.domain.SampleMachine
import app.kaan.domain.ScanLifecycle
import app.kaan.domain.ScanPhase
import app.kaan.ui.Ui
import app.kaan.ui.theme.ThemeChoice
import java.io.File
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CancellationException

/** Which screen is showing. */
sealed interface Screen {
    data object MachineList : Screen
    data class MachineDetail(val id: String) : Screen
    data class Checking(val id: String, val phase: CheckPhase) : Screen
    data class Result(val id: String, val result: ResultUi) : Screen
    data object Lab : Screen

    /** What Kaan does, its limits, what it stores and how to delete it. */
    data object About : Screen
}

sealed interface CheckPhase {
    /** [totalSeconds] is the length of this countdown, so a ring can fill from empty to full whatever it is. */
    data class GetReady(val secondsLeft: Int, val totalSeconds: Int = AppController.PRE_ROLL_SECONDS) : CheckPhase
    data class Recording(val elapsedMs: Long, val totalMs: Long, val vibration: Float = 0f, val sound: Float = 0f) : CheckPhase
    data object Analysing : CheckPhase
}

sealed interface ResultUi {
    data class BaselineSaved(val have: Int, val need: Int) : ResultUi
    data class Scored(val record: CheckRecord) : ResultUi
    /**
     * [earlierChecks] is how many normal checks the machine held when this check was refused. The screen passes it to
     * [Explainer.problemText], which says an earlier check may have been the odd one while there are only one or two.
     */
    data class Rejected(val problems: List<Problem>, val earlierChecks: Int = 0) : ResultUi
    /**
     * [message] is the sentence in the language chosen when the failure happened. The result screen words the
     * failure from [reason] in the language chosen now, and falls back to [message] for [FailureReason.UNKNOWN].
     */
    data class Failed(val message: String, val reason: FailureReason = FailureReason.UNKNOWN) : ResultUi
}

/** Why a check ended in a failure, with its plain sentence in both languages (the one place these sentences live). */
enum class FailureReason(val en: String, val hi: String) {
    CHECK_FAILED(
        "Something went wrong while checking. Nothing was saved. Please try again.",
        "जाँच के दौरान कुछ गड़बड़ हो गई। कुछ भी सहेजा नहीं गया। फिर से कोशिश करें।",
    ),
    SAVE_FAILED(
        "Could not save the result. The phone storage may be full. Please try again.",
        "नतीजा सहेजा नहीं जा सका। हो सकता है फ़ोन की जगह भर गई हो। फिर से कोशिश करें।",
    ),
    NO_SENSOR(
        "This phone has no vibration sensor, so Kaan cannot check machines on it. Trying again will not help.",
        "इस फ़ोन में कंपन सेंसर नहीं है, इसलिए Kaan इस पर मशीनें नहीं जाँच सकता। दोबारा कोशिश से कुछ नहीं बदलेगा।",
    ),
    SENSOR_DID_NOT_START(
        "The phone's vibration sensor did not start. If sensors are switched off in the phone's settings, switch them on, then try again.",
        "फ़ोन का कंपन सेंसर चालू नहीं हो सका। अगर फ़ोन की सेटिंग में सेंसर बंद हैं तो उन्हें चालू करें, फिर कोशिश करें।",
    ),
    SENSOR_SILENT(
        "The phone's vibration sensor started but gave no readings. Nothing was saved. Close other apps that use sensors or restart the phone, then try again.",
        "फ़ोन का कंपन सेंसर चालू तो हुआ, पर उससे कोई माप नहीं मिला। कुछ भी सहेजा नहीं गया। सेंसर इस्तेमाल करने वाले दूसरे ऐप बंद करें या फ़ोन को बंद करके फिर चालू करें, फिर कोशिश करें।",
    ),
    MIC_DID_NOT_START(
        "The microphone did not start. Close any call or other app that is using it, then try again.",
        "माइक्रोफ़ोन चालू नहीं हो सका। कोई कॉल या दूसरा ऐप उसे इस्तेमाल कर रहा हो तो उसे बंद करें, फिर कोशिश करें।",
    ),
    MIC_STOPPED(
        "The microphone stopped during the recording. Nothing was saved. Please try again.",
        "रिकॉर्डिंग के बीच में माइक्रोफ़ोन रुक गया। कुछ भी सहेजा नहीं गया। फिर से कोशिश करें।",
    ),

    /** A reason this version does not know: the screen shows the message the failure arrived with. */
    UNKNOWN("", ""),
    ;

    /** False only when repeating the check cannot help (the phone has no vibration sensor). */
    val isRetryUseful: Boolean get() = this != NO_SENSOR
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

    /** Light, dark or the phone's setting. Light until the user chooses. */
    var themeChoice by mutableStateOf(ThemeChoice.fromSaved(prefs.getString(KEY_THEME, null))); private set
    var screen by mutableStateOf<Screen>(Screen.MachineList); private set
    var lab by mutableStateOf<LabUi>(LabUi.Idle); private set

    /** The screen About was opened from; read through [aboutReturnTarget]. */
    private var aboutOpenedFrom by mutableStateOf<Screen>(Screen.MachineList)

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
        // Remember where About was opened from, so Back returns there and not always to the list.
        if (target == Screen.About) aboutOpenedFrom = screen
        screen = target
    }

    /**
     * Where Back from About goes: the machine screen About was opened from, or the machine list. Falls back
     * to the list when About was opened from anywhere else, or when that machine no longer exists.
     */
    fun aboutReturnTarget(): Screen {
        val from = aboutOpenedFrom
        return if (from is Screen.MachineDetail && machine(from.id) != null) from else Screen.MachineList
    }

    /** Leaves About for the screen it was opened from (see [aboutReturnTarget]). */
    fun closeAbout() {
        screen = aboutReturnTarget()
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

    /** Always saves the choice, even when it matches the phone's default: tapping the shown language confirms it. */
    fun chooseLanguage(target: Language) {
        if (language != target) language = target
        prefs.edit().putString(KEY_LANGUAGE, target.name).apply()
    }

    fun chooseTheme(choice: ThemeChoice) {
        themeChoice = choice
        prefs.edit().putString(KEY_THEME, choice.name).apply()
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
            name = MachineNames.capped(name, MachineNames.MAX_CHARS).ifEmpty { defaultMachineName(kind) },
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
     * recording is finished and being saved, because there is nothing left to stop. A Cancel (or Back) in the first moments of
     * a check's countdown is ignored: it is the second tap of a double tap on the button that started the check.
     */
    fun requestCancel() {
        when (scan.requestCancel(SystemClock.elapsedRealtime())) {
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
        if (!scan.start(SystemClock.elapsedRealtime())) return
        // A machine whose sound baseline was made with one microphone source must be checked with the same one.
        val requiredSource = machine.sound?.audioSource
        // The first checks teach the machine's normal and are done by people still learning the spot: more time to place the phone.
        val preRoll = if (machine.baselineComplete) PRE_ROLL_SECONDS else PRE_ROLL_BASELINE_SECONDS
        screen = Screen.Checking(machineId, CheckPhase.GetReady(preRoll, preRoll))
        Thread({
            try {
                for (left in preRoll downTo 1) {
                    post { screen = Screen.Checking(machineId, CheckPhase.GetReady(left, preRoll)) }
                    // Sliced, so a Cancel acts within 100 ms instead of after up to a second.
                    if (CancellableWait.sleep(1000L, isCancelled = { scan.cancelRequested })) throw CancellationException()
                }
                buzz(60)
                scan.recordingStarted()
                val raw = ScanSession(context).run(
                    SCAN_MS, isCancelled = { scan.cancelRequested }, requiredAudioSource = requiredSource,
                ) { p ->
                    post { screen = Screen.Checking(machineId, CheckPhase.Recording(p.elapsedMs, p.totalMs, p.vibrationLevel, p.soundLevel)) }
                }
                // From here the recording is complete and will be saved: there is nothing left to cancel. Unless a Stop or a
                // leave landed just as it ended: the screen said nothing would be saved, so drop it.
                if (!scan.recordingEnded()) throw CancellationException()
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
                    screen = Screen.Result(machineId, persisted.toUi(current.baselineChecks))
                }
            } catch (e: CancellationException) {
                post { screen = Screen.MachineDetail(machineId) }
            } catch (e: Exception) {
                Log.w(TAG, "check failed", e)
                val reason = failureReasonOf(e)
                post { screen = Screen.Result(machineId, failed(reason)) }
            } finally {
                scan.finish()
                post { cancelPrompt = false }
            }
        }, "kaan-check").start()
    }

    /** Records 30 seconds and saves the raw data without scoring it (field recordings). */
    fun startLab(label: String) {
        // No tap guard here: on this screen Cancel is not where the button that starts the recording was.
        if (!scan.start()) return
        lab = LabUi.GetReady(LAB_PRE_ROLL_SECONDS)
        Thread({
            try {
                // Time to put the phone on the machine: the countdown is not recorded.
                for (left in LAB_PRE_ROLL_SECONDS downTo 1) {
                    post { lab = LabUi.GetReady(left) }
                    // Sliced, so a Cancel acts within 100 ms instead of after up to a second.
                    if (CancellableWait.sleep(1000L, isCancelled = { scan.cancelRequested })) throw CancellationException()
                }
                buzz(60)
                scan.recordingStarted()
                post { lab = LabUi.Recording(0, SCAN_MS, 0) }
                val raw = ScanSession(context).run(SCAN_MS, isCancelled = { scan.cancelRequested }) { p ->
                    post { lab = LabUi.Recording(p.elapsedMs, p.totalMs, p.imuSamples, p.vibrationLevel, p.soundLevel) }
                }
                if (!scan.recordingEnded()) throw CancellationException()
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
                post { lab = LabUi.Failed(labFailedMessage()) }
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
                    else -> deletedRecordingsMessage(removal.removed)
                }
            }
        }, "kaan-cleanup").start()
    }

    fun reportText(machineId: String): String? {
        val machine = machine(machineId) ?: return null
        val lines = Explainer.reportLines(machine, machine.currentCheck, language, ZoneId.systemDefault())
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

    private fun PersistResult.toUi(earlierChecks: Int): ResultUi = when (this) {
        is PersistResult.BaselineSaved -> ResultUi.BaselineSaved(have, need)
        is PersistResult.Scored -> ResultUi.Scored(record)
        is PersistResult.Rejected -> ResultUi.Rejected(problems, earlierChecks)
        is PersistResult.SaveFailed -> {
            Log.w(TAG, "could not save the check result: $reason")
            failed(FailureReason.SAVE_FAILED)
        }
    }

    /** A failed result for [reason], with the fallback message in the language chosen now. Not for [FailureReason.UNKNOWN]. */
    private fun failed(reason: FailureReason): ResultUi.Failed =
        ResultUi.Failed(Ui.t(language, reason.en, reason.hi), reason)

    /**
     * Why a scan failed: the technical reason is logged, never shown to the user. The setup failures [ScanSession]
     * reports (no motion sensor, sensor or microphone would not start, microphone stopped) each get their own
     * reason; anything else is the generic one. They are told apart by their message, so a reworded message
     * only falls back to the generic reason.
     */
    private fun failureReasonOf(error: Exception): FailureReason {
        // A recording with fewer than two accelerometer readings (the sensor registered but sent nothing) is refused by
        // the domain with an IllegalArgumentException whose message is CaptureFiles.NO_MOTION_SAMPLES_MESSAGE. The
        // sensor exists, it only gave nothing, and trying again after closing other apps can help. The setup marks
        // below are read from an IllegalStateException only, so this refusal is never taken for a missing sensor.
        if (error is IllegalArgumentException && error.message.orEmpty().contains(CaptureFiles.NO_MOTION_SAMPLES_MESSAGE)) {
            return FailureReason.SENSOR_SILENT
        }
        val text = if (error is IllegalStateException) error.message.orEmpty() else ""
        return when {
            text.contains(NO_MOTION_SENSOR_MARK) -> FailureReason.NO_SENSOR
            text.contains(MOTION_SENSOR_START_MARK) -> FailureReason.SENSOR_DID_NOT_START
            text.contains(MICROPHONE_STOPPED_MARK) -> FailureReason.MIC_STOPPED
            text.contains(MICROPHONE_MARK) -> FailureReason.MIC_DID_NOT_START
            else -> FailureReason.CHECK_FAILED
        }
    }

    private fun labFailedMessage(): String = Ui.t(
        language,
        "Something went wrong while recording. Please try again.",
        "रिकॉर्डिंग के दौरान कुछ गड़बड़ हो गई। फिर से कोशिश करें।",
    )

    private fun deletedRecordingsMessage(count: Int): String = when (count) {
        1 -> Ui.t(language, "Deleted 1 recording from this phone.", "इस फ़ोन से 1 रिकॉर्डिंग हटाई गई।")
        else -> Ui.t(language, "Deleted $count recordings from this phone.", "इस फ़ोन से $count रिकॉर्डिंग हटाई गईं।")
    }

    /**
     * The name for a machine added without one: "Pump", then "Pump 2", "Pump 3" for more of the same kind;
     * a machine of no particular kind is "Machine", "Machine 2" and so on, never "Other". It is the first of
     * those not already used as a machine name, so a deleted or renamed machine never leaves a duplicate or
     * a gap that matters.
     */
    private fun defaultMachineName(kind: MachineKind): String {
        val base = if (kind == MachineKind.OTHER) Ui.t(language, "Machine", "मशीन") else Ui.kindName(kind, language)
        val taken = machines.map { it.name.trim().lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        val number = generateSequence(2) { it + 1 }.first { "$base $it".lowercase() !in taken }
        return "$base $number"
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
        // The technical reason stays in the log; the user gets one short sentence in their own language.
        Log.w(TAG, en, e)
        notice = Ui.t(language, "$en. Please try again.", "$hi। फिर से कोशिश करें।")
        null
    }

    /** The saved choice; before the user has chosen, the phone's own language when it is Hindi. */
    private fun readLanguage(): Language {
        val saved = prefs.getString(KEY_LANGUAGE, null) ?: return phoneLanguage()
        return runCatching { Language.valueOf(saved) }.getOrDefault(phoneLanguage())
    }

    private fun phoneLanguage(): Language =
        if (Locale.getDefault().language == HINDI_CODE) Language.HI else Language.EN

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

        /** Used while a machine is still learning its normal (its first checks): people are still finding the right spot. */
        const val PRE_ROLL_BASELINE_SECONDS = 5

        /** Longer than a check's: in the field the phone must be carried to and set on the machine. */
        const val LAB_PRE_ROLL_SECONDS = 5

        private const val TAG = "Kaan"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme"
        private const val KEY_ONBOARDED = "onboarded"
        private const val HINDI_CODE = "hi"

        // Fragments of the messages ScanSession throws when a scan cannot even start.
        private const val NO_MOTION_SENSOR_MARK = "no accelerometer"
        private const val MOTION_SENSOR_START_MARK = "start the accelerometer"
        private const val MICROPHONE_STOPPED_MARK = "stopped during the recording"
        private const val MICROPHONE_MARK = "microphone"
    }
}
