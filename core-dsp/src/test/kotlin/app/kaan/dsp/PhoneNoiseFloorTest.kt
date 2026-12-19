package app.kaan.dsp

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Measured on a real phone (Realme 3 Pro, idle on a table): the accelerometer's own noise is about
 * 0.040 m/s^2 RMS per second at the gate, with the quietest seconds between 0.038 and 0.045. A
 * "steadiness" verdict on a signal that is only that noise blames the user's hand for the sensor.
 */
class PhoneNoiseFloorTest {

    /** The gate's RMS: the magnitude of the three high-passed axes, which is what was measured. */
    private val idleFloor = 0.040

    /** Independent noise on three axes adds up to sqrt(3) times one axis, so one axis carries this much. */
    private val perAxisNoise = idleFloor / sqrt(3.0)

    @Test
    fun sensorNoiseWithAFewBumpsIsNeverBlamedOnTheUsersHand() {
        // Mostly the idle floor, with two louder seconds (a table knock): the windows vary by more than 0.5.
        val windowRms = DoubleArray(30) { if (it == 5 || it == 20) 0.15 else idleFloor }
        val overall = SignalStats.rms(windowRms)
        val q = QualityGate.assess(30.0, overall, windowRms, clipFraction = 0.0, thresholds = VibrationPipeline.DEFAULT_THRESHOLDS)
        assertFalse(QualityIssue.UNSTEADY in q.issues, "steadiness is meaningless within 1.5x of the sensor's own noise (rms $overall)")
    }

    @Test
    fun aQuietButRunningMachineStillPasses() {
        // About 0.18 m/s^2 RMS: more than four times the idle floor, a small machine pressed lightly.
        val pipeline = VibrationPipeline.forNativeRate(400.0)
        val quiet = Synth.accel(seed = 12, nativeHz = 400.0, a1x = 0.25, noise = perAxisNoise)
        val q = pipeline.process(quiet.t, quiet.x, quiet.y, quiet.z).quality
        assertTrue(q.ok, "quality issues: ${q.issues}")
    }

    @Test
    fun aRealUnsteadyHandIsStillCaughtAboveTheNoise() {
        val windowRms = doubleArrayOf(0.1, 1.6, 0.1, 1.9, 0.1)
        val q = QualityGate.assess(30.0, SignalStats.rms(windowRms), windowRms, clipFraction = 0.0, thresholds = VibrationPipeline.DEFAULT_THRESHOLDS)
        assertTrue(QualityIssue.UNSTEADY in q.issues)
    }
}
