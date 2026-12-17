package app.kaan.domain

import app.kaan.dsp.DriftThresholds
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Guards the baseline. A new healthy check is compared with the earlier healthy checks using the same
 * z rule and CHANGED thresholds as scoring. If it would count as CHANGED, it is not accepted, because
 * a baseline that mixes different machine states is worse than no baseline.
 */
internal object BaselineConsistency {

    fun isInconsistent(
        existing: List<List<Double>>,
        candidate: DoubleArray,
        thresholds: DriftThresholds = DriftThresholds(),
    ): Boolean {
        if (existing.isEmpty()) return false
        val bands = candidate.size
        require(existing.all { it.size == bands }) { "baseline vectors must have $bands bands" }

        val n = existing.size
        val mean = DoubleArray(bands) { b -> existing.sumOf { it[b] } / n }
        val std = DoubleArray(bands) { b ->
            if (n < 2) 0.0 else sqrt(existing.sumOf { (it[b] - mean[b]) * (it[b] - mean[b]) } / (n - 1))
        }
        val deltas = DoubleArray(bands) { candidate[it] - mean[it] }
        val z = DoubleArray(bands) { deltas[it] / max(std[it], thresholds.priorSigmaDb) }

        val rmsZ = sqrt(z.sumOf { it * it } / bands)
        val changedByBand = (0 until bands).any {
            abs(z[it]) >= thresholds.changedZ && abs(deltas[it]) >= thresholds.changedMinDb
        }
        return changedByBand || rmsZ >= thresholds.changedRmsZ
    }
}
