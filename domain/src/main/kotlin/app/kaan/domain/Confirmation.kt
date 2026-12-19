package app.kaan.domain

/**
 * One odd check is not a trend. A check that looks CHANGED is shown as WATCH, and marked as awaiting a
 * repeat, unless the check before it was also flagged (WATCH or CHANGED) and was made against the machine's
 * current baseline, not an earlier one that has since been discarded.
 *
 * The window is an initial value, not calibrated. The rule is justified by a simulation of healthy machines, not by field
 * data: with three baseline checks, 1 dB of scatter per band and a flat 3 dB placement shift that differs on every check,
 * about 4.8% of single healthy checks would read CHANGED, and about 1.8% with this rule. A hold that is wrong the same
 * way every time defeats it. The figures and their assumptions are in the README.
 */
object Confirmation {
    /**
     * How old a flagged check may be and still back up a new one: two weeks, so a technician who visits weekly can
     * still confirm a persistent change. Only the check immediately before counts, so a normal check in between starts over.
     */
    const val WINDOW_MS = 14L * 24 * 60 * 60 * 1000

    class Result(val status: CheckStatus, val awaitingConfirmation: Boolean)

    fun apply(raw: CheckStatus, previous: CheckRecord?, nowEpochMs: Long, baselineSinceEpochMs: Long = 0L): Result {
        if (raw != CheckStatus.CHANGED) return Result(raw, awaitingConfirmation = false)
        return if (confirms(previous, nowEpochMs, baselineSinceEpochMs)) Result(CheckStatus.CHANGED, false) else Result(CheckStatus.WATCH, true)
    }

    /**
     * Whether [previous], by being flagged recently, backs up a flagged check made at [nowEpochMs]. A record made
     * before [baselineSinceEpochMs] was scored against an older baseline and cannot confirm a check against this one.
     */
    fun confirms(previous: CheckRecord?, nowEpochMs: Long, baselineSinceEpochMs: Long = 0L): Boolean {
        if (previous == null) return false
        val flagged = previous.status == CheckStatus.WATCH || previous.status == CheckStatus.CHANGED
        return flagged && previous.atEpochMs >= baselineSinceEpochMs && nowEpochMs - previous.atEpochMs in 0..WINDOW_MS
    }
}
