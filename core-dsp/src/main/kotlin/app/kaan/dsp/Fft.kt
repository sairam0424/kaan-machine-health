package app.kaan.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Radix-2 complex FFT. One instance per transform size; twiddle factors and the bit-reversal
 * permutation are precomputed so repeated transforms (Welch segments) are cheap.
 */
class Fft(val size: Int) {
    private val cosTable: DoubleArray
    private val sinTable: DoubleArray
    private val reversed: IntArray

    init {
        require(size >= 2 && isPowerOfTwo(size)) { "FFT size must be a power of two >= 2, got $size" }
        cosTable = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
        sinTable = DoubleArray(size / 2) { -sin(2.0 * PI * it / size) }
        val bits = Integer.numberOfTrailingZeros(size)
        reversed = IntArray(size) { Integer.reverse(it) ushr (32 - bits) }
    }

    /** In-place forward transform: X[k] = sum_n x[n] * exp(-2*pi*i*k*n/size). */
    fun transform(re: DoubleArray, im: DoubleArray) {
        require(re.size == size && im.size == size) {
            "expected arrays of length $size, got ${re.size} and ${im.size}"
        }
        for (i in 0 until size) {
            val j = reversed[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                for (k in 0 until half) {
                    val wr = cosTable[k * step]
                    val wi = sinTable[k * step]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                start += half * 2
            }
            half *= 2
        }
    }

    companion object {
        fun isPowerOfTwo(n: Int): Boolean = n > 0 && (n and (n - 1)) == 0

        /** Largest power of two that is <= n (n must be >= 1). */
        fun floorPowerOfTwo(n: Int): Int {
            require(n >= 1) { "n must be >= 1" }
            return Integer.highestOneBit(n)
        }
    }
}
