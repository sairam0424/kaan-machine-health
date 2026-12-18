package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rules for starting, cancelling and leaving a scan, which the app's controller used to keep in its own flags. */
class ScanLifecycleTest {

    @Test
    fun onlyOneScanRunsAtATime() {
        val scan = ScanLifecycle()
        assertTrue(scan.start())
        assertFalse(scan.start(), "a second scan must not start over a running one")
        scan.finish()
        assertTrue(scan.start())
    }

    @Test
    fun backDuringTheCountdownCancelsAtOnceBecauseNothingIsLost() {
        val scan = ScanLifecycle().also { it.start() }
        assertEquals(CancelAction.CANCEL_NOW, scan.requestCancel())
        scan.confirmCancel()
        assertTrue(scan.cancelRequested)
    }

    @Test
    fun backDuringRecordingAsksFirstAndCancelsOnlyWhenConfirmed() {
        val scan = ScanLifecycle().also { it.start(); it.recordingStarted() }
        assertEquals(CancelAction.ASK_FIRST, scan.requestCancel())
        assertFalse(scan.cancelRequested, "asking is not cancelling")
        scan.confirmCancel()
        assertTrue(scan.cancelRequested)
    }

    @Test
    fun aStopTappedAfterTheRecordingEndedIsIgnoredSoTheDialogCannotPromiseWhatItCannotDo() {
        val scan = ScanLifecycle().also { it.start(); it.recordingStarted(); it.recordingEnded() }
        assertEquals(CancelAction.IGNORE, scan.requestCancel())
        scan.confirmCancel()
        assertFalse(scan.cancelRequested, "the recording is finished and is being saved")
    }

    @Test
    fun leavingTheScreenWhileRecordingStopsAndTellsTheUser() {
        val scan = ScanLifecycle().also { it.start(); it.recordingStarted() }
        assertEquals(LeftScreenAction.STOP_AND_TELL, scan.onLeftScreen())
        assertTrue(scan.cancelRequested)
    }

    @Test
    fun leavingTheScreenDuringTheCountdownStopsQuietlyBecauseNothingWasRecorded() {
        val scan = ScanLifecycle().also { it.start() }
        assertEquals(LeftScreenAction.STOP_QUIETLY, scan.onLeftScreen())
        assertTrue(scan.cancelRequested)
    }

    @Test
    fun leavingTheScreenWhileSavingOrWhenIdleChangesNothing() {
        val saving = ScanLifecycle().also { it.start(); it.recordingStarted(); it.recordingEnded() }
        assertEquals(LeftScreenAction.KEEP_GOING, saving.onLeftScreen())
        assertFalse(saving.cancelRequested, "a finished recording is saved, so it must not be marked cancelled")

        assertEquals(LeftScreenAction.KEEP_GOING, ScanLifecycle().onLeftScreen())
    }

    @Test
    fun aNewScanStartsWithoutTheLastOnesCancellation() {
        val scan = ScanLifecycle().also { it.start(); it.confirmCancel(); it.finish() }
        scan.start()
        assertFalse(scan.cancelRequested)
    }

    @Test
    fun theAudioSourceOfABaselineIsReadFromItsAnalysisKey() {
        fun baseline(key: String) = ChannelBaseline(key, 48_000.0, 8192, listOf(60.0, 120.0), emptyList())
        assertEquals("UNPROCESSED", baseline("aud-fs48000-seg8192-trim0.5-UNPROCESSED").audioSource)
        assertEquals("MIC", baseline("aud-fs48000-seg8192-trim0.5-MIC").audioSource)
        assertNull(baseline("aud-fs48000-seg8192-trim0.5-unknown").audioSource, "unknown means no requirement")
        assertNull(baseline("aud-fs48000-seg8192").audioSource, "an older key names no source")
        assertNull(baseline("vib-fs400-seg1024-hp2.0").audioSource, "a vibration key has no microphone")
    }
}
