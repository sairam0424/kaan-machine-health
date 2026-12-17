package app.kaan.dsp

import kotlin.math.floor

/**
 * Android sensor events arrive with irregular timestamps. The spectrum code needs uniform
 * sampling, so we linearly interpolate onto a fixed-rate grid.
 *
 * Linear interpolation has no anti-alias filtering and slightly attenuates the upper bands
 * (about 1.7 to 3.5 dB near 0.25 to 0.4 of the sampling rate). The attenuation is the same for
 * every check made at the same delivered rate, so it cancels when a check is compared with
 * the same machine's baseline. Callers must low-pass first when the native rate is much
 * higher than the target (see [VibrationPipeline]).
 */
object Resampler {

    /** Median sampling rate in Hz from timestamps in seconds. Ignores non-increasing steps. */
    fun medianRateHz(tSeconds: DoubleArray): Double {
        val steps = ArrayList<Double>(tSeconds.size)
        for (i in 1 until tSeconds.size) {
            val dt = tSeconds[i] - tSeconds[i - 1]
            if (dt > 0.0) steps.add(dt)
        }
        require(steps.isNotEmpty()) { "need at least two increasing timestamps" }
        steps.sort()
        val median = if (steps.size % 2 == 1) steps[steps.size / 2]
        else (steps[steps.size / 2 - 1] + steps[steps.size / 2]) / 2.0
        return 1.0 / median
    }

    /**
     * Linear interpolation of (t, v) onto a uniform grid at [fs] Hz starting at t[0].
     * Samples whose timestamp does not advance are dropped first.
     */
    fun toUniform(tSeconds: DoubleArray, values: DoubleArray, fs: Double): DoubleArray {
        require(tSeconds.size == values.size) { "t and values must have the same length" }
        require(fs > 0.0) { "fs must be positive" }

        val t = ArrayList<Double>(tSeconds.size)
        val v = ArrayList<Double>(tSeconds.size)
        for (i in tSeconds.indices) {
            if (t.isEmpty() || tSeconds[i] > t.last()) {
                t.add(tSeconds[i])
                v.add(values[i])
            }
        }
        require(t.size >= 2) { "need at least two increasing timestamps" }

        val duration = t.last() - t.first()
        if (duration > Validate.MAX_SECONDS) {
            throw InvalidRecordingException(InvalidReason.BAD_TIMESTAMPS, "recording claims $duration s")
        }
        val n = floor(duration * fs).toInt() + 1
        val out = DoubleArray(n)
        var j = 0
        for (i in 0 until n) {
            val tt = t.first() + i / fs
            while (j < t.size - 2 && t[j + 1] < tt) j++
            val t0 = t[j]
            val t1 = t[j + 1]
            val frac = ((tt - t0) / (t1 - t0)).coerceIn(0.0, 1.0)
            out[i] = v[j] + (v[j + 1] - v[j]) * frac
        }
        return out
    }

    /** Linear resampling of an already uniform signal from [fsIn] to [fsOut]. */
    fun resampleUniform(x: DoubleArray, fsIn: Double, fsOut: Double): DoubleArray {
        require(x.size >= 2) { "need at least two samples" }
        require(fsIn > 0.0 && fsOut > 0.0) { "rates must be positive" }
        val n = floor((x.size - 1) / fsIn * fsOut).toInt() + 1
        val out = DoubleArray(n)
        for (i in 0 until n) {
            val pos = i * fsIn / fsOut
            val j = pos.toInt().coerceAtMost(x.size - 2)
            val frac = (pos - j).coerceIn(0.0, 1.0)
            out[i] = x[j] + (x[j + 1] - x[j]) * frac
        }
        return out
    }
}
