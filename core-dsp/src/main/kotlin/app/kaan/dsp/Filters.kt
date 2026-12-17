package app.kaan.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Filters {

    private val SECOND_ORDER = doubleArrayOf(1.0 / sqrt(2.0))

    /** Quality factors of the two cascaded sections of a fourth-order Butterworth filter. */
    private val FOURTH_ORDER = doubleArrayOf(0.5411961, 1.3065630)

    /**
     * Zero-phase second-order Butterworth high-pass (forward then backward pass, so the effective
     * response is fourth order with no phase shift). Used to remove gravity and hand tilt from
     * accelerometer data. Remove the mean before calling: a large DC offset causes a start-up
     * transient, and callers should trim a short edge region afterwards.
     */
    fun highPassZeroPhase(x: DoubleArray, fs: Double, cutoffHz: Double): DoubleArray =
        zeroPhase(x, fs, cutoffHz, highPass = true, qs = SECOND_ORDER)

    /**
     * Zero-phase fourth-order Butterworth low-pass, used as the anti-alias filter before decimation.
     * Remove the mean first. The effective amplitude response is 1 / (1 + (f / cutoff)^8).
     */
    fun lowPassZeroPhase(x: DoubleArray, fs: Double, cutoffHz: Double): DoubleArray =
        zeroPhase(x, fs, cutoffHz, highPass = false, qs = FOURTH_ORDER)

    private fun zeroPhase(
        x: DoubleArray, fs: Double, cutoffHz: Double, highPass: Boolean, qs: DoubleArray,
    ): DoubleArray {
        require(fs > 0.0) { "fs must be positive" }
        require(cutoffHz > 0.0 && cutoffHz < fs / 2.0) { "cutoff must be in (0, fs/2)" }

        val sections = qs.map { q -> coefficients(fs, cutoffHz, q, highPass) }
        var y = x
        for (pass in 0 until 2) {
            for (s in sections) y = biquad(y, s)
            y = y.reversedArray()
        }
        return y
    }

    private class Coefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private fun coefficients(fs: Double, cutoffHz: Double, q: Double, highPass: Boolean): Coefficients {
        val w0 = 2.0 * PI * cutoffHz / fs
        val cosW = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        val b0: Double
        val b1: Double
        if (highPass) {
            b0 = (1.0 + cosW) / 2.0 / a0
            b1 = -(1.0 + cosW) / a0
        } else {
            b0 = (1.0 - cosW) / 2.0 / a0
            b1 = (1.0 - cosW) / a0
        }
        return Coefficients(b0, b1, b0, -2.0 * cosW / a0, (1.0 - alpha) / a0)
    }

    private fun biquad(x: DoubleArray, c: Coefficients): DoubleArray {
        val y = DoubleArray(x.size)
        var z1 = 0.0
        var z2 = 0.0
        for (i in x.indices) {
            val out = c.b0 * x[i] + z1
            z1 = c.b1 * x[i] - c.a1 * out + z2
            z2 = c.b2 * x[i] - c.a2 * out
            y[i] = out
        }
        return y
    }
}
