package app.kaan.dsp

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QualityGateTest {

    private val thresholds = QualityThresholds(minSeconds = 8.0, minRms = 0.003)

    @Test
    fun aNearSilentRecordingIsNotAlsoBlamedOnTheUsersHand() {
        // Window RMS values that vary wildly because they are all nearly zero.
        val windowRms = doubleArrayOf(1e-7, 4e-5, 2e-6, 9e-5, 1e-6)
        val q = QualityGate.assess(30.0, rms = 2e-5, windowRms = windowRms, clipFraction = 0.0, thresholds = thresholds)
        assertTrue(QualityIssue.TOO_QUIET in q.issues)
        assertFalse(QualityIssue.UNSTEADY in q.issues, "steadiness is meaningless without a signal")
    }

    @Test
    fun anUnsteadySignalIsStillFlaggedWhenThereIsEnoughSignal() {
        val windowRms = doubleArrayOf(0.01, 0.2, 0.02, 0.3, 0.01)
        val q = QualityGate.assess(30.0, rms = 0.15, windowRms = windowRms, clipFraction = 0.0, thresholds = thresholds)
        assertTrue(QualityIssue.UNSTEADY in q.issues)
        assertFalse(QualityIssue.TOO_QUIET in q.issues)
    }
}
