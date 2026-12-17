package app.kaan.dsp

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Synthetic machine signals for tests. These are NOT field data; they only exercise the maths. */
object Synth {

    class Accel(val t: DoubleArray, val x: DoubleArray, val y: DoubleArray, val z: DoubleArray)

    /** A rotating machine: a 1x tone plus optional extra tones, white noise, gravity on z. */
    fun accel(
        seed: Long,
        seconds: Double = 30.0,
        nativeHz: Double = 420.0,
        f1x: Double = 24.0,
        a1x: Double = 1.0,
        noise: Double = 0.05,
        extraTones: List<Pair<Double, Double>> = emptyList(),
        gain: Double = 1.0,
    ): Accel {
        val rnd = Random(seed)
        val n = (seconds * nativeHz).toInt()
        val phase = rnd.nextDouble() * 2.0 * PI
        val t = DoubleArray(n) { (it + (rnd.nextDouble() - 0.5) * 0.2) / nativeHz }
        fun tone(tt: Double): Double {
            var s = a1x * sin(2.0 * PI * f1x * tt + phase)
            for ((f, a) in extraTones) s += a * sin(2.0 * PI * f * tt + phase * 1.3)
            return s
        }
        val x = DoubleArray(n)
        val y = DoubleArray(n)
        val z = DoubleArray(n)
        for (i in 0 until n) {
            val s = tone(t[i])
            x[i] = gain * (0.3 * s + noise * rnd.nextGaussian())
            y[i] = gain * (0.2 * s + noise * rnd.nextGaussian())
            z[i] = 9.81 + gain * (0.9 * s + noise * rnd.nextGaussian())
        }
        return Accel(t, x, y, z)
    }

    /** Rotate the sensor frame about the z axis (the phone laid at a different angle). */
    fun rotated(a: Accel, degrees: Double): Accel {
        val c = cos(Math.toRadians(degrees))
        val s = sin(Math.toRadians(degrees))
        return Accel(
            a.t,
            DoubleArray(a.x.size) { c * a.x[it] - s * a.y[it] },
            DoubleArray(a.x.size) { s * a.x[it] + c * a.y[it] },
            a.z,
        )
    }

    /** Machine hum at 100/200/400 Hz plus noise; optional high-frequency tones for a "worn" sound. */
    fun audio(
        seed: Long,
        seconds: Double = 30.0,
        fs: Double = 48000.0,
        hum: Double = 1.0,
        highTones: List<Pair<Double, Double>> = emptyList(),
        noise: Double = 0.002,
    ): DoubleArray {
        val rnd = Random(seed)
        val n = (seconds * fs).toInt()
        val phase = rnd.nextDouble() * 2.0 * PI
        return DoubleArray(n) { i ->
            val tt = i / fs
            var v = hum * (0.05 * sin(2.0 * PI * 100.0 * tt + phase) +
                0.03 * sin(2.0 * PI * 200.0 * tt + phase) +
                0.02 * sin(2.0 * PI * 400.0 * tt + phase))
            for ((f, a) in highTones) v += a * sin(2.0 * PI * f * tt + phase)
            v + noise * rnd.nextGaussian()
        }
    }
}
