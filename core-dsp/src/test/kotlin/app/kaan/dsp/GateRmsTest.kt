package app.kaan.dsp

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The number the quality gate compares with its minimum is the number tools and screens should show,
 * so a person calibrating on a laptop reads the same value the app judged.
 */
class GateRmsTest {

    @Test
    fun theVibrationResultCarriesTheRmsThatTheGateJudged() {
        val a = Synth.accel(seed = 41, nativeHz = 400.0, a1x = 0.0, noise = 0.04 / sqrt(3.0))
        val r = VibrationPipeline.forNativeRate(400.0).process(a.t, a.x, a.y, a.z)
        // About the idle floor (0.040); the 2 Hz high-pass and the edge trim take a little off.
        assertTrue(r.rms in 0.030..0.045, "gate rms was ${r.rms}")
        // It is the same number the gate used: just under the learning minimum means TOO_QUIET there, not here.
        assertTrue(r.rms < VibrationPipeline.BASELINE_THRESHOLDS.minRms)
        assertTrue(r.rms > VibrationPipeline.DEFAULT_THRESHOLDS.minRms)
        assertTrue(QualityIssue.TOO_QUIET !in r.quality.issues)
    }

    @Test
    fun theSoundResultCarriesItsRmsToo() {
        val r = AudioPipeline.forSampleRate(48000.0).process(Synth.audio(seed = 42, hum = 1.0, noise = 0.002))
        assertTrue(r.rms > 0.01, "a healthy hum is well above the gate, was ${r.rms}")
    }

    @Test
    fun aResultBuiltWithoutAGateRmsReadsZeroSoOldCallersStillCompile() {
        val good = AudioPipeline.forSampleRate(48000.0).process(Synth.audio(seed = 43, hum = 1.0, noise = 0.002))
        assertEquals(0.0, ChannelResult(good.profile, Quality(emptyList()), 30.0).rms)
    }
}
