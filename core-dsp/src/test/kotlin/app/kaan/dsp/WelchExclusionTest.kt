package app.kaan.dsp

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WelchExclusionTest {
    private val fs = 400.0
    private val segment = 1024
    private val size = 12_000 // 30 s

    private fun toneInNoise(seed: Long): DoubleArray {
        val rnd = Random(seed)
        return DoubleArray(size) { sin(2.0 * PI * 24.0 * it / fs) + 0.05 * rnd.nextGaussian() }
    }

    /** One 20 ms knock of 8 samples, inside the 0.5 s window that starts at sample 6000. */
    private fun withKnock(x: DoubleArray): DoubleArray {
        val rnd = Random(99)
        val y = x.copyOf()
        for (i in 6000 until 6008) y[i] += 20.0 * rnd.nextGaussian()
        return y
    }

    private fun knockMask(): BooleanArray {
        val flags = BooleanArray(size / 200).also { it[30] = true }
        return Artefacts.excludedSamples(flags, windowSamples = 200, size = size)
    }

    /** Mean PSD (dB) over a frequency range, which averages many bins so the estimate is steady. */
    private fun meanDb(s: Spectrum, lowHz: Double, highHz: Double): Double {
        val v = s.freqHz.indices.filter { s.freqHz[it] in lowHz..highHz }.map { s.psd[it] }
        return 10.0 * log10(v.average())
    }

    @Test
    fun aKnockMovesThePlainAverageButNotTheOneThatSkipsItsSegments() {
        val clean = toneInNoise(1)
        val knocked = withKnock(clean)
        val reference = meanDb(Welch.psd(clean, fs, segment), 80.0, 120.0)

        val plain = meanDb(Welch.psd(knocked, fs, segment), 80.0, 120.0)
        val skipped = meanDb(Welch.psd(knocked, fs, segment, excluded = knockMask()), 80.0, 120.0)

        assertTrue(plain - reference > 10.0, "the test knock must actually matter: plain average moved ${plain - reference} dB")
        assertTrue(abs(skipped - reference) < 1.0, "skipping the knock's segments left ${skipped - reference} dB of error")
    }

    @Test
    fun skippingSegmentsDoesNotBiasASteadyTone() {
        val x = toneInNoise(2)
        val flags = BooleanArray(size / 200).also { it[5] = true; it[20] = true; it[40] = true; it[55] = true }
        val mask = Artefacts.excludedSamples(flags, windowSamples = 200, size = size)

        val full = meanDb(Welch.psd(x, fs, segment), 20.0, 28.0)
        val skipped = meanDb(Welch.psd(x, fs, segment, excluded = mask), 20.0, 28.0)

        assertEquals(full, skipped, 0.3)
    }

    @Test
    fun excludingEverySegmentIsAnErrorNotAnInfinitePsd() {
        val x = toneInNoise(3)
        assertFailsWith<IllegalArgumentException> { Welch.psd(x, fs, segment, excluded = BooleanArray(size) { true }) }
    }

    @Test
    fun segmentCountsSayHowManySegmentsTheKnockCosts() {
        val counts = Welch.segmentCounts(size, segment, excluded = knockMask())
        assertEquals(22, counts.total)
        assertEquals(19, counts.clean)
    }

    @Test
    fun withoutAMaskEverySegmentIsClean() {
        val counts = Welch.segmentCounts(size, segment)
        assertEquals(22, counts.total)
        assertEquals(counts.total, counts.clean)
    }
}
