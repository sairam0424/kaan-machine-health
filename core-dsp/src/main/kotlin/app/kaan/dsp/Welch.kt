package app.kaan.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max

/** One-sided power spectral density. psd is in (signal units)^2 per Hz. */
class Spectrum(val freqHz: DoubleArray, val psd: DoubleArray) {
    init {
        require(freqHz.size == psd.size && freqHz.size >= 2) { "spectrum needs >= 2 bins" }
    }

    val binWidthHz: Double get() = freqHz[1] - freqHz[0]
}

/** How many Welch segments a signal has, and how many remain when some samples are excluded. */
data class SegmentCounts(val total: Int, val clean: Int)

/**
 * Welch's method: averaged, Hann-windowed, mean-removed periodograms of overlapping segments.
 *
 * A segment that overlaps any sample marked in `excluded` (a knock, a voice) is left out of the
 * average. Dropping whole segments keeps the estimate unbiased for tones and noise alike, which a
 * median across segments would not: the median of a steady tone's periodograms is the tone itself,
 * but the bias correction that makes the median match the mean for noise would inflate it by about 1.5 dB.
 */
object Welch {

    const val MIN_SEGMENT = 64

    fun psd(
        x: DoubleArray,
        fs: Double,
        segmentLength: Int,
        overlap: Double = 0.5,
        excluded: BooleanArray? = null,
    ): Spectrum {
        require(fs > 0.0) { "fs must be positive" }
        val layout = layout(x.size, segmentLength, overlap)
        val n = layout.n
        val hop = layout.hop
        val skipPrefix = excludedPrefix(excluded, x.size)

        val fft = Fft(n)
        val window = DoubleArray(n) { 0.5 - 0.5 * cos(2.0 * PI * it / n) }
        val windowPower = window.sumOf { it * it }
        val half = n / 2

        val acc = DoubleArray(half + 1)
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        var segments = 0
        var start = 0
        while (start + n <= x.size) {
            if (isClean(skipPrefix, start, n)) {
                var mean = 0.0
                for (i in 0 until n) mean += x[start + i]
                mean /= n
                for (i in 0 until n) {
                    re[i] = (x[start + i] - mean) * window[i]
                    im[i] = 0.0
                }
                fft.transform(re, im)
                for (k in 0..half) acc[k] += re[k] * re[k] + im[k] * im[k]
                segments++
            }
            start += hop
        }
        require(segments > 0) { "every segment overlaps an excluded stretch of the signal" }

        val scale = 1.0 / (fs * windowPower * segments)
        val psd = DoubleArray(half + 1) { k ->
            val s = acc[k] * scale
            if (k == 0 || k == half) s else 2.0 * s
        }
        val freq = DoubleArray(half + 1) { it * fs / n }
        return Spectrum(freq, psd)
    }

    /** How many segments [psd] would use for a signal of [size] samples, and how many of them avoid every excluded sample. */
    fun segmentCounts(size: Int, segmentLength: Int, overlap: Double = 0.5, excluded: BooleanArray? = null): SegmentCounts {
        val layout = layout(size, segmentLength, overlap)
        val prefix = excludedPrefix(excluded, size)
        var total = 0
        var clean = 0
        var start = 0
        while (start + layout.n <= size) {
            total++
            if (isClean(prefix, start, layout.n)) clean++
            start += layout.hop
        }
        return SegmentCounts(total, clean)
    }

    private class Layout(val n: Int, val hop: Int)

    private fun layout(size: Int, segmentLength: Int, overlap: Double): Layout {
        require(overlap in 0.0..0.9) { "overlap must be in [0, 0.9]" }
        require(Fft.isPowerOfTwo(segmentLength)) { "segmentLength must be a power of two" }
        var n = segmentLength
        if (size < n) n = Fft.floorPowerOfTwo(max(1, size))
        require(n >= MIN_SEGMENT) { "signal too short for a spectral estimate: $size samples" }
        return Layout(n, max(1, (n * (1.0 - overlap)).toInt()))
    }

    /** prefix[i] is the number of excluded samples before index i, so any range is checked in constant time. */
    private fun excludedPrefix(excluded: BooleanArray?, size: Int): IntArray? {
        if (excluded == null) return null
        require(excluded.size == size) { "the exclusion mask has ${excluded.size} entries for $size samples" }
        val prefix = IntArray(size + 1)
        for (i in 0 until size) prefix[i + 1] = prefix[i] + if (excluded[i]) 1 else 0
        return prefix
    }

    private fun isClean(prefix: IntArray?, start: Int, n: Int): Boolean =
        prefix == null || prefix[start + n] - prefix[start] == 0
}
