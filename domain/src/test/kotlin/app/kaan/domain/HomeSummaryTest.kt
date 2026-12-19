package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "Nothing flagged" may only be said about machines that were actually compared with their normal.
 * A machine still learning has not been judged: counting it as fine reads as an all-clear nobody gave.
 */
class HomeSummaryTest {

    private val now = 1_800_000_000_000L
    private val example = SampleMachine.create(now)

    private fun learning(id: String) = Machine(id, id, MachineKind.PUMP, 1L)

    /** A machine with a complete baseline and one scored check of the given status. */
    private fun checked(id: String, status: CheckStatus): Machine {
        val m = example.copy(id = id, name = id, isSample = false, checks = listOf(example.checks.first().copy(status = status)))
        assertTrue(m.baselineComplete, "the fixture must have a complete baseline")
        return m
    }

    private fun both(machines: List<Machine>) = HomeSummary.line(machines, Language.EN) to HomeSummary.line(machines, Language.HI)

    @Test
    fun noMachinesOfTheUsersOwnIsTheExampleLine() {
        assertEquals("Example machine" to "उदाहरण मशीन", both(emptyList()))
        assertEquals("Example machine" to "उदाहरण मशीन", both(listOf(example)))
    }

    @Test
    fun aMachineStillLearningIsNotCalledUnflagged() {
        assertEquals("1 machine, none checked yet" to "1 मशीन, अभी किसी की जाँच नहीं हुई", both(listOf(learning("a"))))
        assertEquals("2 machines, none checked yet", HomeSummary.line(listOf(learning("a"), learning("b")), Language.EN))
    }

    @Test
    fun aCompleteBaselineWithNoScoredCheckIsNotCalledUnflaggedEither() {
        val ready = example.copy(id = "ready", name = "ready", isSample = false, checks = emptyList())
        assertEquals("1 machine, none checked yet", HomeSummary.line(listOf(ready), Language.EN))
    }

    @Test
    fun whenEveryMachineWasComparedAndIsNormalNothingIsFlagged() {
        assertEquals("1 machine, nothing flagged" to "1 मशीन, कोई चिह्नित नहीं", both(listOf(checked("a", CheckStatus.NORMAL))))
        assertEquals(
            "2 machines, nothing flagged" to "2 मशीनें, कोई चिह्नित नहीं",
            both(listOf(checked("a", CheckStatus.NORMAL), checked("b", CheckStatus.NORMAL))),
        )
    }

    @Test
    fun aMixOfCheckedAndLearningMachinesSaysHowManyWereChecked() {
        assertEquals(
            "1 of 2 machines checked, nothing flagged" to "2 में से 1 की जाँच हुई, कोई चिह्नित नहीं",
            both(listOf(checked("a", CheckStatus.NORMAL), learning("b"))),
        )
    }

    @Test
    fun aFlaggedMachineIsCountedWhateverTheOthersAreDoing() {
        val all = listOf(checked("a", CheckStatus.CHANGED), checked("b", CheckStatus.NORMAL), learning("c"))
        assertEquals("3 machines, 1 to look at" to "3 मशीनें, 1 को देखना है", both(all))
        assertEquals(HomeSummary.Counts(total = 3, flagged = 1, compared = 2), HomeSummary.counts(all))
    }

    @Test
    fun theExampleMachineIsNeverCounted() {
        assertEquals(HomeSummary.Counts(1, 0, 0), HomeSummary.counts(listOf(example, learning("a"))))
    }
}
