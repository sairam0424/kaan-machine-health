package app.kaan.dsp

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * Detectors for recording artefacts: a knock, a touch or a voice (a window whose level jumps away
 * from its neighbours) and stuck or dropped samples (long runs of one repeated value).
 *
 * The Hampel rule is the generic outlier test from robust statistics (a local median and a
 * MAD-based spread); its defaults here are initial values, not calibrated on running machines.
 */
object Artefacts {
    /** Makes the median absolute deviation estimate the standard deviation of Gaussian noise. */
    private const val MAD_TO_SIGMA = 1.4826
    private const val MIN_SERIES = 7

    /**
     * Flags the values that sit far from the median of their neighbourhood ([halfWindow] values on each side). A value
     * is flagged when it differs from that median by more than [nSigma] robust standard deviations AND by more than
     * [relativeFloor] of the median itself. The floor matters twice: on a very steady series the MAD is close to zero,
     * and without it a harmless wobble would be flagged; and a window only matters to a spectrum average when its level
     * is far from the others (a window 1.5 times its neighbours' level adds about 1% to a 58-window average).
     *
     * The neighbourhood is wide so that a disturbance of up to [halfWindow] windows in a row (a spoken phrase, a re-grip)
     * cannot become the median itself, and the ends of the series are reflected so the first and last windows see a full
     * neighbourhood too. A series shorter than [MIN_SERIES] flags nothing.
     */
    fun hampelFlags(
        series: DoubleArray,
        halfWindow: Int = 10,
        nSigma: Double = 3.0,
        relativeFloor: Double = 0.5,
    ): BooleanArray {
        require(halfWindow >= 1) { "halfWindow must be at least 1" }
        if (series.size < MIN_SERIES) return BooleanArray(series.size)
        val neighbourhood = DoubleArray(2 * halfWindow + 1)
        return BooleanArray(series.size) { i ->
            for (k in neighbourhood.indices) neighbourhood[k] = series[reflect(i - halfWindow + k, series.size)]
            val median = median(neighbourhood)
            val mad = median(DoubleArray(neighbourhood.size) { abs(neighbourhood[it] - median) })
            val limit = max(nSigma * MAD_TO_SIGMA * mad, relativeFloor * abs(median))
            abs(series[i] - median) > limit
        }
    }

    /**
     * The fraction of samples that belong to a run of at least [minRun] identical consecutive values:
     * a stuck sensor or a dropped stretch of audio. Ordinary noisy signals have none.
     */
    fun flatRunFraction(x: DoubleArray, minRun: Int): Double {
        require(minRun >= 2) { "minRun must be at least 2" }
        if (x.isEmpty()) return 0.0
        var flat = 0
        var runStart = 0
        for (i in 1..x.size) {
            if (i == x.size || x[i] != x[runStart]) {
                val length = i - runStart
                if (length >= minRun) flat += length
                runStart = i
            }
        }
        return flat.toDouble() / x.size
    }

    /**
     * The fraction of samples inside a run of at least [minRun] consecutive samples on which ALL THREE axes repeat their
     * reading at once: a frozen sensor. Each axis alone repeats readings often on a coarse (10-bit class) accelerometer
     * that sits still, so one axis repeating means little; all three together almost never happens by chance.
     */
    fun jointFlatRunFraction(minRun: Int, x: DoubleArray, y: DoubleArray, z: DoubleArray): Double {
        require(minRun >= 2) { "minRun must be at least 2" }
        require(x.size == y.size && y.size == z.size) { "the three axes must have the same length" }
        if (x.isEmpty()) return 0.0
        var flat = 0
        var runStart = 0
        for (i in 1..x.size) {
            val ended = i == x.size || x[i] != x[runStart] || y[i] != y[runStart] || z[i] != z[runStart]
            if (ended) {
                val length = i - runStart
                if (length >= minRun) flat += length
                runStart = i
            }
        }
        return flat.toDouble() / x.size
    }

    /**
     * Expands one flag per window of [windowSamples] samples to one flag per sample, over a signal of
     * [size] samples. A trailing partial window has no flag and stays included.
     */
    fun excludedSamples(flaggedWindows: BooleanArray, windowSamples: Int, size: Int): BooleanArray {
        require(windowSamples >= 1) { "window must be at least one sample" }
        val mask = BooleanArray(size)
        for (w in flaggedWindows.indices) {
            if (!flaggedWindows[w]) continue
            val from = w * windowSamples
            val to = minOf(size, from + windowSamples)
            for (i in from until to) mask[i] = true
        }
        return mask
    }

    /**
     * What to do about knocks and voices in [signal]: [excluded] marks the samples whose Welch segments should be left
     * out of the average (null when there is nothing to leave out, or when too little would remain), and [fraction] is
     * the share of windows that were disturbed, or 1.0 when too few clean segments remain to trust an average.
     * A window is one [windowSamples] stretch; it is disturbed when its RMS jumps away from its neighbours' (see [hampelFlags]).
     */
    fun disturbance(signal: DoubleArray, windowSamples: Int, segmentLength: Int, overlap: Double = 0.5): Disturbance {
        val flags = hampelFlags(SignalStats.windowRms(signal, windowSamples))
        val flagged = flags.count { it }
        if (flagged == 0) return Disturbance(null, 0.0)
        val mask = excludedSamples(flags, windowSamples, signal.size)
        val counts = Welch.segmentCounts(signal.size, segmentLength, overlap, mask)
        val enough = counts.clean >= max(MIN_CLEAN_SEGMENTS, ceil(MIN_CLEAN_SEGMENT_SHARE * counts.total).toInt())
        return if (enough) Disturbance(mask, flagged.toDouble() / flags.size) else Disturbance(null, 1.0)
    }

    /** At least this many Welch segments, and this share of all of them, must stay clean for the average to be trusted. */
    private const val MIN_CLEAN_SEGMENTS = 3
    private const val MIN_CLEAN_SEGMENT_SHARE = 0.5

    /** Mirrors an index that falls outside 0 until [size] back inside, repeating the edge value first (a, a, b, c ...). */
    private fun reflect(index: Int, size: Int): Int {
        var i = index
        while (i < 0 || i >= size) {
            if (i < 0) i = -i - 1
            if (i >= size) i = 2 * size - 1 - i
        }
        return i
    }

    private fun median(values: DoubleArray): Double {
        val sorted = values.sortedArray()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else 0.5 * (sorted[mid - 1] + sorted[mid])
    }
}

/** The result of [Artefacts.disturbance]: which samples to leave out of the average, and how disturbed the recording was. */
class Disturbance(val excluded: BooleanArray?, val fraction: Double)
