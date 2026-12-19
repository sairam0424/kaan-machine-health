package app.kaan.domain

/** One reading of the live vibration meter during a recording: when it was taken and how high the bar stood (0 to 1). */
data class LevelReading(val atMs: Long, val level: Float)

/**
 * Decides when the recording screen says "very little vibration so far".
 *
 * It looks only at the last [WINDOW_MS], never at the whole recording. A latched "highest so far" would be
 * defeated by one early bump (the phone's own start buzz, a hand settling the phone on the machine), and
 * then a stopped machine would show no hint for the full 30 seconds and be refused at the end. The quality
 * gate itself trims the first and last half second for the same reason.
 */
object QuietHint {
    /** How long the bar must have stayed under the line before the hint appears. */
    const val WINDOW_MS = 3_000L

    /** [readings] plus [reading], without anything older than the window: the list never grows during a recording. */
    fun withReading(readings: List<LevelReading>, reading: LevelReading): List<LevelReading> =
        readings.filter { it.atMs > reading.atMs - WINDOW_MS } + reading

    /**
     * True when there are readings in the last [WINDOW_MS] and every one stayed under [line]
     * (the learning gate's line by default). No readings is not quiet: nothing is known yet.
     */
    fun isQuiet(readings: List<LevelReading>, nowMs: Long, line: Float = LiveLevel.CLEAR_VIBRATION): Boolean {
        val recent = readings.filter { it.atMs > nowMs - WINDOW_MS && it.atMs <= nowMs }
        return recent.isNotEmpty() && recent.all { it.level < line }
    }
}
