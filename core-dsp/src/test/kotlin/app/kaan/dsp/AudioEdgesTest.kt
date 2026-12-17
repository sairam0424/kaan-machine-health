package app.kaan.dsp

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** The microphone channel must ignore the first and last half second, like the vibration channel does. */
class AudioEdgesTest {

    @Test
    fun aBuzzAtTheStartAndAThumpAtTheEndDoNotReachTheProfile() {
        val clean = Synth.audio(seed = 3)
        val disturbed = clean.copyOf()
        val noise = java.util.Random(9)
        // 0.2 s of loud noise at the start (the phone's own haptic buzz) and 0.1 s at the end.
        for (i in 0 until 9_600) disturbed[i] += 0.5 * (noise.nextDouble() * 2 - 1)
        for (i in disturbed.size - 4_800 until disturbed.size) disturbed[i] += 0.5 * (noise.nextDouble() * 2 - 1)

        val pipeline = AudioPipeline.forSampleRate(48_000.0)
        val a = pipeline.process(clean).profile.bandDb
        val b = pipeline.process(disturbed).profile.bandDb

        val worst = a.indices.maxOf { abs(a[it] - b[it]) }
        assertTrue(worst < 0.5, "the edges changed a band by $worst dB")
    }

    @Test
    fun theAnalysedTimeExcludesTheTrimmedEdges() {
        val result = AudioPipeline.forSampleRate(48_000.0).process(Synth.audio(seed = 4, seconds = 30.0))
        assertTrue(abs(result.analysedSeconds - 29.0) < 0.01, "analysed ${result.analysedSeconds} s")
    }
}
