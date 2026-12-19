package app.kaan.dsp

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ChannelResult.rms must be the number the quality gate judged, not a number near it. The earlier test
 * only bracketed it loosely, so a constant, the band total or an uncentred RMS would all have passed.
 * Here a known tone has a known RMS, worked out on paper, and the result must match it.
 */
class GateRmsAccuracyTest {

    /** Synth.accel puts one tone on x, y and z with weights 0.3, 0.2 and 0.9; the magnitude's RMS is A times this. */
    private val gateRmsPerAmplitude = sqrt(0.3 * 0.3 + 0.2 * 0.2 + 0.9 * 0.9) / sqrt(2.0)

    @Test
    fun theVibrationRmsOfAKnownToneMatchesTheClosedForm() {
        for (amplitude in listOf(0.1, 0.5, 2.0)) {
            val a = Synth.accel(seed = 7, nativeHz = 400.0, a1x = amplitude, noise = 1e-6)
            val r = VibrationPipeline.forNativeRate(400.0).process(a.t, a.x, a.y, a.z)
            val expected = amplitude * gateRmsPerAmplitude
            assertEquals(expected, r.rms, expected * 0.03, "tone amplitude $amplitude")
        }
    }

    @Test
    fun theVibrationRmsIsTheGatesMeasureNotTheBandTotal() {
        // 170 Hz is inside what the gate sees (up to the 200 Hz Nyquist) but above the last band (0.4 * 400 = 160 Hz),
        // so the 3 to 160 Hz band total is far smaller than the gate's number.
        val a = Synth.accel(seed = 8, nativeHz = 400.0, f1x = 170.0, a1x = 1.0, noise = 1e-6)
        val r = VibrationPipeline.forNativeRate(400.0).process(a.t, a.x, a.y, a.z)
        assertTrue(r.rms > 0.2, "the gate measure of a strong 170 Hz tone, was ${r.rms}")
        assertTrue(r.rms > 3 * r.profile.totalRms, "gate ${r.rms} must not be the band total ${r.profile.totalRms}")
    }

    @Test
    fun theSoundRmsOfAKnownToneMatchesTheClosedFormAndIgnoresAnOffset() {
        val fs = 48_000.0
        val amplitude = 0.2
        // A steady 0.3 offset must not count: the gate judges the signal around its own mean.
        val pcm = DoubleArray((30 * fs).toInt()) { 0.3 + amplitude * sin(2.0 * PI * 1000.0 * it / fs) }
        val r = AudioPipeline.forSampleRate(fs).process(pcm)
        val expected = amplitude / sqrt(2.0)
        assertEquals(expected, r.rms, expected * 0.01)
    }
}
