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

/** Welch's method: averaged, Hann-windowed, mean-removed periodograms of overlapping segments. */
object Welch {

    const val MIN_SEGMENT = 64

    fun psd(x: DoubleArray, fs: Double, segmentLength: Int, overlap: Double = 0.5): Spectrum {
        require(fs > 0.0) { "fs must be positive" }
        require(overlap in 0.0..0.9) { "overlap must be in [0, 0.9]" }
        require(Fft.isPowerOfTwo(segmentLength)) { "segmentLength must be a power of two" }

        var n = segmentLength
        if (x.size < n) n = Fft.floorPowerOfTwo(max(1, x.size))
        require(n >= MIN_SEGMENT) { "signal too short for a spectral estimate: ${x.size} samples" }

        val fft = Fft(n)
        val window = DoubleArray(n) { 0.5 - 0.5 * cos(2.0 * PI * it / n) }
        val windowPower = window.sumOf { it * it }
        val hop = max(1, (n * (1.0 - overlap)).toInt())
        val half = n / 2

        val acc = DoubleArray(half + 1)
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        var segments = 0
        var start = 0
        while (start + n <= x.size) {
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
            start += hop
        }

        val scale = 1.0 / (fs * windowPower * segments)
        val psd = DoubleArray(half + 1) { k ->
            val s = acc[k] * scale
            if (k == 0 || k == half) s else 2.0 * s
        }
        val freq = DoubleArray(half + 1) { it * fs / n }
        return Spectrum(freq, psd)
    }
}
