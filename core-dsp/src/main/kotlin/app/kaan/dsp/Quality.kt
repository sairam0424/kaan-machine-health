package app.kaan.dsp

import kotlin.math.abs
import kotlin.math.sqrt

enum class QualityIssue {
    TOO_SHORT, TOO_QUIET, UNSTEADY, CLIPPING,

    /** Every sample was exactly zero: the input is muted, taken by a call, or blocked. Reported next to TOO_QUIET. */
    SILENT_INPUT,

    /** Knocks, touches or voices disturbed too much of the recording to average them away. */
    DISTURBED,

    /** A stretch of the recording is stuck on one repeated value: a frozen sensor or dropped audio. */
    DROPOUT,
}

data class Quality(val issues: List<QualityIssue>) {
    val ok: Boolean get() = issues.isEmpty()
}

/**
 * Gate values. The defaults are starting points; they must be calibrated on real machines
 * (the minimum RMS in particular depends on the phone's sensor noise and microphone gain).
 */
data class QualityThresholds(
    val minSeconds: Double,
    val minRms: Double,
    val maxRmsVariation: Double = 0.5,
    val maxClipFraction: Double = 0.001,
    /**
     * Steadiness (see [maxRmsVariation]) is only judged at or above this RMS. By default it is [minRms].
     * Raise it where the sensor has its own noise: the variation of pure noise says nothing about the
     * user's hand.
     */
    val steadyAboveRms: Double = minRms,
    /**
     * The most that may be disturbed before the recording is refused: the share of 0.25 to 0.5 s windows whose
     * level jumps away from their neighbours (a knock, a touch, a voice). Initial value, not calibrated on running machines.
     */
    val maxDisturbedFraction: Double = 0.30,
    /** The most that may sit in stuck runs (a frozen sensor, dropped audio). Initial value, not calibrated. */
    val maxFlatFraction: Double = 0.02,
)

object SignalStats {
    fun rms(x: DoubleArray): Double {
        if (x.isEmpty()) return 0.0
        var sum = 0.0
        for (v in x) sum += v * v
        return sqrt(sum / x.size)
    }

    /** RMS of consecutive non-overlapping windows; a trailing partial window is ignored. */
    fun windowRms(x: DoubleArray, windowSamples: Int): DoubleArray {
        require(windowSamples >= 1) { "window must be at least one sample" }
        val windows = x.size / windowSamples
        return DoubleArray(windows) { w ->
            var sum = 0.0
            val start = w * windowSamples
            for (i in start until start + windowSamples) sum += x[i] * x[i]
            sqrt(sum / windowSamples)
        }
    }

    /** Standard deviation divided by mean; 0 when there are fewer than two values. */
    fun coefficientOfVariation(values: DoubleArray): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        if (mean <= 0.0) return Double.POSITIVE_INFINITY
        var sq = 0.0
        for (v in values) sq += (v - mean) * (v - mean)
        return sqrt(sq / (values.size - 1)) / mean
    }

    /** Fraction of samples whose magnitude reaches [limit] (for audio normalised to [-1, 1]). */
    fun clipFraction(x: DoubleArray, limit: Double = 0.99): Double {
        if (x.isEmpty()) return 0.0
        var clipped = 0
        for (v in x) if (abs(v) >= limit) clipped++
        return clipped.toDouble() / x.size
    }
}

object QualityGate {
    private const val WHOLLY_FLAT = 0.98

    fun assess(
        durationSeconds: Double,
        rms: Double,
        windowRms: DoubleArray,
        clipFraction: Double,
        thresholds: QualityThresholds,
        allSamplesZero: Boolean = false,
        disturbedFraction: Double = 0.0,
        flatFraction: Double = 0.0,
    ): Quality {
        val issues = ArrayList<QualityIssue>()
        if (durationSeconds < thresholds.minSeconds) issues.add(QualityIssue.TOO_SHORT)
        if (rms < thresholds.minRms) issues.add(QualityIssue.TOO_QUIET)
        if (allSamplesZero) issues.add(QualityIssue.SILENT_INPUT)
        // Steadiness only means something when there is a signal: the variation of a near-zero
        // signal is meaningless and would blame the user's hand for a machine that is simply off.
        if (rms >= thresholds.minRms && rms >= thresholds.steadyAboveRms &&
            SignalStats.coefficientOfVariation(windowRms) > thresholds.maxRmsVariation
        ) {
            issues.add(QualityIssue.UNSTEADY)
        }
        if (clipFraction > thresholds.maxClipFraction) issues.add(QualityIssue.CLIPPING)
        if (disturbedFraction > thresholds.maxDisturbedFraction) issues.add(QualityIssue.DISTURBED)
        // A recording that is stuck from start to end is "no signal" (TOO_QUIET, SILENT_INPUT), not a dropout; and where
        // there is no signal to speak of (a stopped machine, a still phone) repeated readings say nothing about the sensor.
        if (flatFraction > thresholds.maxFlatFraction && flatFraction < WHOLLY_FLAT && rms >= thresholds.steadyAboveRms) {
            issues.add(QualityIssue.DROPOUT)
        }
        return Quality(issues)
    }
}
