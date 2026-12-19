package app.kaan.domain

/**
 * One odd check is not a trend. A check that looks CHANGED is shown as WATCH, and marked as awaiting a
 * repeat, unless the check before it was also flagged (WATCH or CHANGED) recently enough to be the same episode.
 *
 * The window is an initial value, not calibrated. The rule is justified by arithmetic on simulated healthy machines,
 * not by field data: with three baseline checks and a placement shift of 3 dB, a healthy machine showed
 * WATCH-or-worse on 23% of single checks but on 7% of two in a row (independent placements assumed).
 */
object Confirmation {
    /** A flagged check this recent still backs up a new one: long enough for a technician's second visit, short enough to be the same state. */
    const val WINDOW_MS = 2L * 24 * 60 * 60 * 1000

    class Result(val status: CheckStatus, val awaitingConfirmation: Boolean)

    fun apply(raw: CheckStatus, previous: CheckRecord?, nowEpochMs: Long): Result {
        if (raw != CheckStatus.CHANGED) return Result(raw, awaitingConfirmation = false)
        return if (confirms(previous, nowEpochMs)) Result(CheckStatus.CHANGED, false) else Result(CheckStatus.WATCH, true)
    }

    /** Whether [previous], by being flagged recently, backs up a flagged check made at [nowEpochMs]. */
    fun confirms(previous: CheckRecord?, nowEpochMs: Long): Boolean {
        if (previous == null) return false
        val flagged = previous.status == CheckStatus.WATCH || previous.status == CheckStatus.CHANGED
        return flagged && nowEpochMs - previous.atEpochMs in 0..WINDOW_MS
    }
}
