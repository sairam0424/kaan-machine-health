package app.kaan.domain

/**
 * The spoken progress of a recording, for a screen reader only.
 *
 * The ring on screen changes every second and is deliberately never announced (it would be read out dozens of
 * times). This line changes only a few times: at the start, every [STEP_SECONDS], and once for the last
 * [LAST_STRETCH_SECONDS]. The screen puts it in a polite live region, so it is said without interrupting.
 *
 * The last-stretch sentence says "Last 5 seconds" rather than "5 seconds to go" because it stays on screen until
 * the end: at second 29 it is still true, and a count that had stopped at 5 would not be.
 */
object RecordingMilestone {
    /** How often the "done and to go" sentence changes. */
    const val STEP_SECONDS = 10

    /** The final stretch that gets its own sentence. */
    const val LAST_STRETCH_SECONDS = 5

    fun text(secondsDone: Int, totalSeconds: Int, lang: Language): String {
        val total = totalSeconds.coerceAtLeast(0)
        val done = secondsDone.coerceIn(0, total)
        // A recording that is itself no longer than the last stretch is never "the last 5 seconds": say its length.
        if (total > LAST_STRETCH_SECONDS && total - done <= LAST_STRETCH_SECONDS) {
            return if (lang == Language.EN) "Last $LAST_STRETCH_SECONDS seconds" else "आख़िरी $LAST_STRETCH_SECONDS सेकंड"
        }
        val doneInSteps = (done / STEP_SECONDS) * STEP_SECONDS
        val left = total - doneInSteps
        return if (doneInSteps == 0) {
            if (lang == Language.EN) "$left seconds to go" else "$left सेकंड बाकी"
        } else {
            if (lang == Language.EN) "$doneInSteps seconds done, $left to go" else "$doneInSteps सेकंड पूरे, $left बाकी"
        }
    }
}
