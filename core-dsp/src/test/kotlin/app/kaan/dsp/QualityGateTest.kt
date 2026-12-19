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
    fun aRecordingStuckFromStartToEndIsNoSignalNotADropout() {
        val whole = QualityGate.assess(30.0, rms = 0.1, windowRms = DoubleArray(5) { 0.1 }, clipFraction = 0.0, thresholds = thresholds, flatFraction = 1.0)
        assertFalse(QualityIssue.DROPOUT in whole.issues, "a recording that never moved is not a dropout")

        val part = QualityGate.assess(30.0, rms = 0.1, windowRms = DoubleArray(5) { 0.1 }, clipFraction = 0.0, thresholds = thresholds, flatFraction = 0.5)
        assertTrue(QualityIssue.DROPOUT in part.issues, "half of it stuck is a dropout")
    }

    @Test
    fun aStuckStretchOnARecordingWithNoSignalIsNotBlamedOnTheSensor() {
        // A stopped machine reads as no signal; a still, coarse sensor repeats readings, and that is not a broken sensor.
        val q = QualityGate.assess(30.0, rms = 0.0005, windowRms = DoubleArray(5), clipFraction = 0.0, thresholds = thresholds, flatFraction = 0.2)
        assertTrue(QualityIssue.TOO_QUIET in q.issues)
        assertFalse(QualityIssue.DROPOUT in q.issues)
    }

    @Test
    fun anUnsteadySignalIsStillFlaggedWhenThereIsEnoughSignal() {
        val windowRms = doubleArrayOf(0.01, 0.2, 0.02, 0.3, 0.01)
        val q = QualityGate.assess(30.0, rms = 0.15, windowRms = windowRms, clipFraction = 0.0, thresholds = thresholds)
        assertTrue(QualityIssue.UNSTEADY in q.issues)
        assertFalse(QualityIssue.TOO_QUIET in q.issues)
    }

    @Test
    fun aRecordingWithMoreThanTheAllowedShareOfDisturbedStretchesIsFlaggedAndOneWithLessIsNot() {
        val limit = thresholds.maxDisturbedFraction
        fun issues(disturbedFraction: Double) = QualityGate.assess(
            30.0, rms = 0.1, windowRms = DoubleArray(5) { 0.1 }, clipFraction = 0.0, thresholds = thresholds,
            disturbedFraction = disturbedFraction,
        ).issues
        assertTrue(QualityIssue.DISTURBED in issues(limit + 0.01), "just over the limit is refused")
        assertFalse(QualityIssue.DISTURBED in issues(limit), "exactly at the limit still counts")
        assertFalse(QualityIssue.DISTURBED in issues(0.0), "a clean recording is not blamed")
    }
}
