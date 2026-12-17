package app.kaan.dsp

enum class InvalidReason {
    TOO_SHORT, NON_FINITE, BAD_TIMESTAMPS, RATE_MISMATCH,

    /** The phone's sensor or microphone is too slow for the analysis. Repeating the check cannot help. */
    UNSUPPORTED_RATE,
}

/**
 * Thrown when a recording cannot be analysed at all (as opposed to being analysable but poor,
 * which is reported through [Quality]). [app.kaan.domain.CheckEngine] turns it into a typed problem
 * for the UI.
 */
class InvalidRecordingException(val reason: InvalidReason, message: String) : IllegalArgumentException(message)

internal object Validate {
    const val MIN_SECONDS = 1.5
    const val MAX_SECONDS = 300.0
    private const val MAX_NON_ADVANCING_FRACTION = 0.05
    private const val MAX_DURATION_VS_EXPECTED = 1.5

    fun finite(name: String, values: DoubleArray) {
        for (v in values) {
            if (!v.isFinite()) {
                throw InvalidRecordingException(InvalidReason.NON_FINITE, "$name contains NaN or infinite values")
            }
        }
    }

    /** Checks sensor timestamps (seconds) and returns the recording duration in seconds. */
    fun timestamps(t: DoubleArray): Double {
        finite("timestamps", t)
        if (t.size < 100) {
            throw InvalidRecordingException(InvalidReason.TOO_SHORT, "only ${t.size} accelerometer samples")
        }
        var nonAdvancing = 0
        for (i in 1 until t.size) if (t[i] <= t[i - 1]) nonAdvancing++
        if (nonAdvancing > MAX_NON_ADVANCING_FRACTION * t.size) {
            throw InvalidRecordingException(
                InvalidReason.BAD_TIMESTAMPS, "$nonAdvancing of ${t.size} timestamps do not advance",
            )
        }
        val duration = t.last() - t.first()
        if (duration < MIN_SECONDS) {
            throw InvalidRecordingException(InvalidReason.TOO_SHORT, "recording is only $duration s")
        }
        if (duration > MAX_SECONDS) {
            throw InvalidRecordingException(InvalidReason.BAD_TIMESTAMPS, "recording claims $duration s")
        }
        val expected = (t.size - 1) / Resampler.medianRateHz(t)
        if (duration > MAX_DURATION_VS_EXPECTED * expected) {
            throw InvalidRecordingException(
                InvalidReason.BAD_TIMESTAMPS,
                "timestamps span $duration s but the sample count implies about $expected s (a gap or a jump)",
            )
        }
        return duration
    }
}
