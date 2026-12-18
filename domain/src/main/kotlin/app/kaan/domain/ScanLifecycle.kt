package app.kaan.domain

/** Where a scan is: counting down, recording, or past the sensors and being analysed and saved. */
enum class ScanPhase { IDLE, COUNTDOWN, RECORDING, FINISHING }

/** What Back or Cancel should do right now. */
enum class CancelAction {
    /** Ask first: stopping would throw away a recording in progress. */
    ASK_FIRST,

    /** Cancel at once: nothing has been recorded yet. */
    CANCEL_NOW,

    /** Do nothing: the recording is finished and is being saved, so there is nothing left to stop. */
    IGNORE,
}

/** What leaving the app (a call, the power button, Home) should do right now. */
enum class LeftScreenAction {
    /** The sensors stop with the app, so the recording is lost: stop, and tell the user. */
    STOP_AND_TELL,

    /** Still counting down: stop, and say nothing because nothing was recorded. */
    STOP_QUIETLY,

    /** Nothing to stop: idle, or the recording is already complete and is being saved. */
    KEEP_GOING,
}

/**
 * The rules for one scan at a time, kept apart from the Android code so they can be tested. A scan
 * is the countdown, the recording, and the analysing and saving that follow it. It is touched by
 * the worker thread and by the main thread, so the state is volatile and the transitions are
 * synchronised.
 *
 * The rule that matters most: once the recording has ended there is nothing to cancel. A late
 * "Stop" must not claim that nothing will be saved when the result is about to be saved.
 */
class ScanLifecycle {
    @Volatile
    var phase: ScanPhase = ScanPhase.IDLE
        private set

    @Volatile
    var cancelRequested: Boolean = false
        private set

    /** Starts a scan. Returns false, and changes nothing, when one is already running. */
    @Synchronized
    fun start(): Boolean {
        if (phase != ScanPhase.IDLE) return false
        phase = ScanPhase.COUNTDOWN
        cancelRequested = false
        return true
    }

    @Synchronized
    fun recordingStarted() {
        phase = ScanPhase.RECORDING
    }

    /** The sensors are released and the data is in hand. */
    @Synchronized
    fun recordingEnded() {
        phase = ScanPhase.FINISHING
    }

    @Synchronized
    fun finish() {
        phase = ScanPhase.IDLE
    }

    @Synchronized
    fun requestCancel(): CancelAction = when (phase) {
        ScanPhase.RECORDING -> CancelAction.ASK_FIRST
        ScanPhase.COUNTDOWN -> CancelAction.CANCEL_NOW
        ScanPhase.FINISHING, ScanPhase.IDLE -> CancelAction.IGNORE
    }

    /** The user confirmed. Only counts while there is still something to stop. */
    @Synchronized
    fun confirmCancel() {
        if (phase == ScanPhase.COUNTDOWN || phase == ScanPhase.RECORDING) cancelRequested = true
    }

    @Synchronized
    fun onLeftScreen(): LeftScreenAction = when (phase) {
        ScanPhase.RECORDING -> {
            cancelRequested = true
            LeftScreenAction.STOP_AND_TELL
        }
        ScanPhase.COUNTDOWN -> {
            cancelRequested = true
            LeftScreenAction.STOP_QUIETLY
        }
        ScanPhase.FINISHING, ScanPhase.IDLE -> LeftScreenAction.KEEP_GOING
    }
}
