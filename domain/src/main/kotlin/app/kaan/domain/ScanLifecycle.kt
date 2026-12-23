package app.kaan.domain

/** Where a scan is: counting down, recording, or past the sensors and being analysed and saved. */
enum class ScanPhase { IDLE, COUNTDOWN, RECORDING, FINISHING }

/** What Back or Cancel should do right now. */
enum class CancelAction {
    /** Ask first: stopping would throw away a recording in progress. */
    ASK_FIRST,

    /** Cancel at once: nothing has been recorded yet. */
    CANCEL_NOW,

    /**
     * Do nothing: the recording is finished and is being saved, a Stop is already being carried out, or (during the
     * countdown) the tap came so soon after the start that it is the second tap of a double tap.
     */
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

    /** When the scan was started, on the same clock as the [requestCancel] calls (see [TAP_GUARD_MS]). */
    private var startedAtMs: Long = 0L

    /**
     * Starts a scan. Returns false, and changes nothing, when one is already running. [nowMs] is the time on any
     * monotonic clock; pass the same clock to [requestCancel] to get the tap guard.
     */
    @Synchronized
    fun start(nowMs: Long = 0L): Boolean {
        if (phase != ScanPhase.IDLE) return false
        phase = ScanPhase.COUNTDOWN
        cancelRequested = false
        startedAtMs = nowMs
        return true
    }

    @Synchronized
    fun recordingStarted() {
        phase = ScanPhase.RECORDING
    }

    /**
     * The sensors are released and the data is in hand. Returns false when a Stop or a leave was confirmed before this
     * moment (it can land just as the recording ends): the screen said "Nothing will be saved", so the caller must drop
     * the recording instead of saving it. Either way the scan is now past the point where Cancel does anything.
     */
    @Synchronized
    fun recordingEnded(): Boolean {
        phase = ScanPhase.FINISHING
        return !cancelRequested
    }

    @Synchronized
    fun finish() {
        phase = ScanPhase.IDLE
    }

    /**
     * What Back or Cancel should do now. [nowMs] is the time on the clock given to [start]; with it, a tap that arrives
     * within [TAP_GUARD_MS] of the start is ignored during the countdown: Cancel sits where the start button was, so a
     * second tap of a double tap would otherwise cancel the check it just started. Without it there is no guard.
     */
    @Synchronized
    fun requestCancel(nowMs: Long = Long.MAX_VALUE): CancelAction = when (phase) {
        // A Stop that was already confirmed is being carried out: asking again would offer to keep a recording that is dropped.
        ScanPhase.RECORDING -> if (cancelRequested) CancelAction.IGNORE else CancelAction.ASK_FIRST
        ScanPhase.COUNTDOWN -> if (nowMs - startedAtMs < TAP_GUARD_MS) CancelAction.IGNORE else CancelAction.CANCEL_NOW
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

    companion object {
        /** A Cancel tapped sooner than this after the check was started is taken for the second tap of a double tap. */
        const val TAP_GUARD_MS = 700L
    }
}

/** Waits in short slices so a Cancel acts within a slice, not after the whole wait. */
object CancellableWait {
    /**
     * Sleeps up to [totalMs] in steps of at most [sliceMs]. Returns true as soon as [isCancelled] is seen true
     * (before sleeping or after a slice), false when the whole time passed without a cancel.
     */
    fun sleep(totalMs: Long, sliceMs: Long = 100L, isCancelled: () -> Boolean, sleeper: (Long) -> Unit = { Thread.sleep(it) }): Boolean {
        require(sliceMs > 0) { "sliceMs must be positive, or the wait would never end" }
        var left = totalMs
        while (left > 0) {
            if (isCancelled()) return true
            val step = minOf(left, sliceMs)
            sleeper(step)
            left -= step
        }
        return isCancelled()
    }
}
