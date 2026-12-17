package app.kaan.dsp

import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Frequency bands between consecutive edges, in Hz. Band i is centred on sqrt(edge[i] * edge[i+1]). */
class BandPlan(edges: DoubleArray) {
    val edgesHz: DoubleArray = edges.copyOf()

    init {
        require(edgesHz.size >= 2) { "a band plan needs at least two edges" }
        require(edgesHz[0] > 0.0) { "edges must be positive" }
        for (i in 1 until edgesHz.size) {
            require(edgesHz[i] > edgesHz[i - 1]) { "edges must be strictly increasing" }
        }
    }

    val count: Int get() = edgesHz.size - 1

    fun lowHz(i: Int): Double = edgesHz[i]
    fun highHz(i: Int): Double = edgesHz[i + 1]
    fun centreHz(i: Int): Double = sqrt(edgesHz[i] * edgesHz[i + 1])

    fun sameAs(other: BandPlan, tolerance: Double = 1e-6): Boolean =
        edgesHz.size == other.edgesHz.size &&
            edgesHz.indices.all { kotlin.math.abs(edgesHz[it] - other.edgesHz[it]) <= tolerance }

    companion object {
        fun logSpaced(loHz: Double, hiHz: Double, bands: Int): BandPlan {
            require(loHz > 0.0 && hiHz > loHz && bands >= 1) { "invalid log-spaced plan" }
            val ratio = (hiHz / loHz).pow(1.0 / bands)
            return BandPlan(DoubleArray(bands + 1) { loHz * ratio.pow(it) })
        }
    }
}

object Db {
    private const val FLOOR = 1e-20

    /** 10 * log10(power), with a floor so silence does not produce -infinity. */
    fun ofPower(power: Double): Double = 10.0 * log10(max(power, FLOOR))
}

/**
 * Band power (signal units squared) with overlapping triangular weights.
 *
 * Each spectral bin inside the plan's range is shared between the two nearest band centres, linearly
 * in log frequency. The weights of a bin sum to one, so total power is conserved. Sharing (instead
 * of hard edges) means a tone that drifts across a band edge, for example when a machine's speed
 * changes by a percent, moves smoothly from one band to the next and does not flip a band by many dB.
 *
 * Fails if a band has no spectral bin inside its edges.
 */
fun Spectrum.bandPowers(plan: BandPlan): DoubleArray {
    val df = binWidthHz
    val n = plan.count
    val powers = DoubleArray(n)
    val binsInside = IntArray(n)
    val lnCentres = DoubleArray(n) { ln(plan.centreHz(it)) }
    val lo = plan.lowHz(0)
    val hi = plan.highHz(n - 1)

    for (k in freqHz.indices) {
        val f = freqHz[k]
        if (f < lo || f >= hi) continue
        for (i in 0 until n) {
            if (f >= plan.lowHz(i) && f < plan.highHz(i)) {
                binsInside[i]++
                break
            }
        }
        val p = psd[k] * df
        val u = ln(f)
        when {
            n == 1 || u <= lnCentres[0] -> powers[0] += p
            u >= lnCentres[n - 1] -> powers[n - 1] += p
            else -> {
                var i = 0
                while (i < n - 2 && u >= lnCentres[i + 1]) i++
                val w = (u - lnCentres[i]) / (lnCentres[i + 1] - lnCentres[i])
                powers[i] += p * (1.0 - w)
                powers[i + 1] += p * w
            }
        }
    }
    for (i in 0 until n) {
        check(binsInside[i] > 0) {
            "band ${plan.lowHz(i)}-${plan.highHz(i)} Hz has no spectral bins; " +
                "use a longer segment or fewer bands"
        }
    }
    return powers
}

/**
 * A channel's spectral fingerprint: band powers in dB, overall RMS and the strongest frequency.
 * Two profiles are only comparable when they share the same [BandPlan] and [analysisKey]
 * (sampling rate, segment length and filter settings).
 */
class SpectralProfile(
    val plan: BandPlan,
    bandDb: DoubleArray,
    val totalRms: Double,
    val peakHz: Double,
    val analysisKey: String = "",
) {
    val bandDb: DoubleArray = bandDb.copyOf()

    init {
        require(this.bandDb.size == plan.count) { "bandDb must have one value per band" }
        require(this.bandDb.all { it.isFinite() } && totalRms.isFinite() && peakHz.isFinite()) {
            "profile contains non-finite values"
        }
    }

    companion object {
        fun from(spectrum: Spectrum, plan: BandPlan, analysisKey: String = ""): SpectralProfile {
            val powers = spectrum.bandPowers(plan)
            val lo = plan.lowHz(0)
            val hi = plan.highHz(plan.count - 1)
            var peakHz = lo
            var peakPsd = -1.0
            for (k in spectrum.freqHz.indices) {
                val f = spectrum.freqHz[k]
                if (f >= lo && f < hi && spectrum.psd[k] > peakPsd) {
                    peakPsd = spectrum.psd[k]
                    peakHz = f
                }
            }
            return SpectralProfile(
                plan = plan,
                bandDb = DoubleArray(plan.count) { Db.ofPower(powers[it]) },
                totalRms = sqrt(powers.sum()),
                peakHz = peakHz,
                analysisKey = analysisKey,
            )
        }
    }
}
