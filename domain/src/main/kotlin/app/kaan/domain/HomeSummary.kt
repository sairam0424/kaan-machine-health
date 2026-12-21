package app.kaan.domain

/**
 * The one line above the machine list: how many machines, and how many need a look.
 *
 * "Nothing flagged" is only said about machines that have actually been compared with their normal.
 * A machine that is still learning, or has no check yet, has not been judged, so counting it as
 * "fine" would read as an all-clear that Kaan never gave.
 */
object HomeSummary {

    /** What the line is built from. Machines still learning or never checked are in [total] but not in [compared]. */
    data class Counts(val total: Int, val flagged: Int, val compared: Int)

    /** The built-in example machine is not counted: it is not the user's. */
    fun counts(machines: List<Machine>): Counts {
        val real = machines.filterNot { it.isSample }
        val compared = real.filter { it.baselineComplete && it.currentCheck != null }
        val flagged = compared.count { it.currentCheck?.status != CheckStatus.NORMAL }
        return Counts(real.size, flagged, compared.size)
    }

    /** Worst first: a machine that changed outranks one to watch, which outranks one whose signal was lost. */
    private val FLAG_SEVERITY_ORDER = listOf(CheckStatus.CHANGED, CheckStatus.WATCH, CheckStatus.SIGNAL_LOST)

    /**
     * The latest status of the worst flagged real machine (changed, then to watch, then signal lost), or null when none is
     * flagged. Only a check against a machine's current normal counts, and a machine still learning is never flagged.
     */
    fun worstFlagged(machines: List<Machine>): CheckStatus? {
        val flagged = machines
            .filter { !it.isSample && it.baselineComplete }
            .mapNotNull { it.currentCheck?.status }
            .filter { it != CheckStatus.NORMAL }
            .toSet()
        return FLAG_SEVERITY_ORDER.firstOrNull { it in flagged }
    }

    fun line(machines: List<Machine>, lang: Language): String = line(counts(machines), lang)

    fun line(c: Counts, lang: Language): String {
        val n = c.total
        return when {
            n == 0 -> t(lang, "Example machine", "उदाहरण मशीन")
            c.flagged > 0 -> t(lang, "$n ${machinesEn(n)}, ${c.flagged} to look at", "$n ${machinesHi(n)}, ${c.flagged} को देखना है")
            c.compared == 0 -> t(lang, "$n ${machinesEn(n)}, none checked yet", "$n ${machinesHi(n)}, अभी किसी की जाँच नहीं हुई")
            c.compared == n -> t(lang, "$n ${machinesEn(n)}, nothing flagged", "$n ${machinesHi(n)}, कोई चिह्नित नहीं")
            else -> t(lang, "${c.compared} of $n machines checked, nothing flagged", "$n में से ${c.compared} की जाँच हुई, कोई चिह्नित नहीं")
        }
    }

    private fun machinesEn(count: Int) = if (count == 1) "machine" else "machines"

    /** Hindi: "मशीन" for one, "मशीनें" for more. */
    private fun machinesHi(count: Int) = if (count == 1) "मशीन" else "मशीनें"

    private fun t(lang: Language, en: String, hi: String) = if (lang == Language.EN) en else hi
}
