package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Three rules about stopping a scan that the screen promises and the worker thread must keep:
 * a Stop or a leave that lands just as the recording ends must not be dropped (the screen said "Nothing will be saved"),
 * Cancel acts within a fraction of a second during the countdown instead of after up to a full second, and a second tap
 * that lands on Cancel right after the check was started (it sits where the start button was) is ignored.
 */
class ScanCancelRulesTest {

    @Test
    fun aRecordingThatEndsWithoutAnyCancelIsKept() {
        val scan = ScanLifecycle()
        scan.start()
        scan.recordingStarted()
        assertTrue(scan.recordingEnded(), "nothing was cancelled, so the recording goes on to be saved")
        assertEquals(ScanPhase.FINISHING, scan.phase)
    }

    @Test
    fun aStopConfirmedJustBeforeTheRecordingEndedIsNotDropped() {
        val scan = ScanLifecycle()
        scan.start()
        scan.recordingStarted()
        scan.confirmCancel()
        assertFalse(scan.recordingEnded(), "the user confirmed Stop: the finished recording must not be saved")
        // The worker is unwinding: a further tap on Cancel must not open the dialog again.
        assertEquals(CancelAction.IGNORE, scan.requestCancel())
    }

    @Test
    fun leavingTheAppJustBeforeTheRecordingEndedIsNotDroppedEither() {
        val scan = ScanLifecycle()
        scan.start()
        scan.recordingStarted()
        assertEquals(LeftScreenAction.STOP_AND_TELL, scan.onLeftScreen())
        assertFalse(scan.recordingEnded(), "the app told the user nothing was saved")
    }

    @Test
    fun aCancelTappedAtOnceAfterTheCheckWasStartedIsIgnored() {
        val scan = ScanLifecycle()
        scan.start(nowMs = 10_000L)
        assertEquals(CancelAction.IGNORE, scan.requestCancel(nowMs = 10_000L + ScanLifecycle.TAP_GUARD_MS - 1))
        assertFalse(scan.cancelRequested)
    }

    @Test
    fun aCancelAfterTheGuardHasPassedCancelsTheCountdownAtOnce() {
        val scan = ScanLifecycle()
        scan.start(nowMs = 10_000L)
        assertEquals(CancelAction.CANCEL_NOW, scan.requestCancel(nowMs = 10_000L + ScanLifecycle.TAP_GUARD_MS))
    }

    @Test
    fun theTapGuardNeverDelaysTheQuestionDuringARecording() {
        val scan = ScanLifecycle()
        scan.start(nowMs = 10_000L)
        scan.recordingStarted()
        assertEquals(CancelAction.ASK_FIRST, scan.requestCancel(nowMs = 10_001L))
    }

    @Test
    fun theWaitStopsWithinOneSliceOfACancel() {
        val slept = ArrayList<Long>()
        var cancelled = false
        val wasCancelled = CancellableWait.sleep(1_000L, sliceMs = 100L, isCancelled = { cancelled }) { ms ->
            slept += ms
            if (slept.size == 3) cancelled = true
        }
        assertTrue(wasCancelled)
        assertEquals(listOf(100L, 100L, 100L), slept, "no more than one slice after the cancel was asked for")
    }

    @Test
    fun theWaitSleepsTheWholeTimeWhenNothingIsCancelled() {
        val slept = ArrayList<Long>()
        val wasCancelled = CancellableWait.sleep(250L, sliceMs = 100L, isCancelled = { false }) { ms -> slept += ms }
        assertFalse(wasCancelled)
        assertEquals(listOf(100L, 100L, 50L), slept)
    }

    @Test
    fun aCancelAskedForBeforeTheWaitBeganSleepsNotAtAll() {
        val slept = ArrayList<Long>()
        assertTrue(CancellableWait.sleep(1_000L, sliceMs = 100L, isCancelled = { true }) { ms -> slept += ms })
        assertTrue(slept.isEmpty())
    }

    @Test
    fun aFurtherCancelAfterAStopWasConfirmedDoesNotReopenTheDialog() {
        // Between the confirmed Stop and the worker noticing (it polls every 200 ms) the phase is still RECORDING; a
        // dialog whose "Keep recording" could not keep anything must not come back.
        val scan = ScanLifecycle()
        scan.start()
        scan.recordingStarted()
        scan.confirmCancel()
        assertEquals(CancelAction.IGNORE, scan.requestCancel())
    }

    @Test
    fun aCancelIgnoredByTheGuardDoesNotStopAConfirmedCancelLater() {
        val scan = ScanLifecycle()
        scan.start(nowMs = 10_000L)
        assertEquals(CancelAction.IGNORE, scan.requestCancel(nowMs = 10_100L))
        assertEquals(CancelAction.CANCEL_NOW, scan.requestCancel(nowMs = 11_000L))
        scan.confirmCancel()
        assertTrue(scan.cancelRequested)
    }

    @Test
    fun theWaitReportsACancelThatLandsDuringTheLastSlice() {
        var cancelled = false
        val wasCancelled = CancellableWait.sleep(250L, sliceMs = 100L, isCancelled = { cancelled }) { ms ->
            if (ms == 50L) cancelled = true
        }
        assertTrue(wasCancelled, "a cancel asked for while the final slice slept is still a cancel")
    }

    @Test
    fun aSliceThatCouldNeverFinishTheWaitIsRefused() {
        val e = kotlin.runCatching { CancellableWait.sleep(100L, sliceMs = 0L, isCancelled = { false }) { } }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException, "a zero slice would spin forever: $e")
    }

    @Test
    fun aWaitOfZeroSleepsNotAtAll() {
        val slept = ArrayList<Long>()
        assertFalse(CancellableWait.sleep(0L, sliceMs = 100L, isCancelled = { false }) { ms -> slept += ms })
        assertTrue(slept.isEmpty())
    }
}
