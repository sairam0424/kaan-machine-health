package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * "Learn normal again" forgets the learned normal but keeps the history. A result that was scored against the old,
 * discarded normal must not be shown as the machine's current answer once a new normal has been learned: the home
 * line, the list card, the machine screen and the shared record all read [Machine.currentCheck].
 */
class CurrentCheckTest {

    private val now = 1_800_000_000_000L
    private val example = SampleMachine.create(now)

    private fun flagged(at: Long, status: CheckStatus = CheckStatus.CHANGED) =
        example.checks.first().copy(atEpochMs = at, status = status)

    /** A real machine with a complete baseline, the given history, and the time its current baseline was completed. */
    private fun machine(checks: List<CheckRecord>, baselineSince: Long): Machine {
        val m = example.copy(id = "m", name = "m", isSample = false, checks = checks, baselineSinceEpochMs = baselineSince)
        assertTrue(m.baselineComplete, "the fixture must have a complete baseline")
        return m
    }

    @Test
    fun aMachineSavedBeforeTheBaselineTimeWasKeptStillShowsItsLastCheck() {
        val m = machine(listOf(flagged(100L), flagged(200L, CheckStatus.NORMAL)), baselineSince = 0L)
        assertEquals(200L, m.currentCheck?.atEpochMs)
    }

    @Test
    fun aCheckMadeAtOrAfterTheCurrentBaselineIsCurrent() {
        val m = machine(listOf(flagged(100L), flagged(500L, CheckStatus.NORMAL)), baselineSince = 500L)
        assertEquals(500L, m.currentCheck?.atEpochMs)
        assertEquals(CheckStatus.NORMAL, m.currentCheck?.status)
    }

    @Test
    fun aResultFromTheDiscardedBaselineIsNotTheCurrentAnswer() {
        val m = machine(listOf(flagged(100L)), baselineSince = 500L)
        assertNull(m.currentCheck)
        // The history itself is kept: only the "current answer" is gone.
        assertEquals(1, m.checks.size)
    }

    @Test
    fun aMachineWithNoChecksHasNoCurrentCheck() {
        assertNull(machine(emptyList(), baselineSince = 500L).currentCheck)
    }

    @Test
    fun theHomeLineDoesNotFlagAMachineForAResultFromItsOldBaseline() {
        val relearned = machine(listOf(flagged(100L)), baselineSince = 500L)
        val counts = HomeSummary.counts(listOf(relearned))
        assertEquals(HomeSummary.Counts(total = 1, flagged = 0, compared = 0), counts)
        assertEquals("1 machine, none checked yet", HomeSummary.line(listOf(relearned), Language.EN))
        assertEquals("1 मशीन, अभी किसी की जाँच नहीं हुई", HomeSummary.line(listOf(relearned), Language.HI))
    }

    @Test
    fun theHomeLineStillFlagsAMachineWhoseLatestCheckIsAfterItsBaseline() {
        val m = machine(listOf(flagged(100L, CheckStatus.NORMAL), flagged(600L)), baselineSince = 500L)
        assertEquals(HomeSummary.Counts(total = 1, flagged = 1, compared = 1), HomeSummary.counts(listOf(m)))
        assertEquals("1 machine, 1 to look at", HomeSummary.line(listOf(m), Language.EN))
    }

    @Test
    fun theExampleMachineIsUnchangedByThis() {
        assertEquals(example.checks.last(), example.currentCheck)
    }

    @Test
    fun theWorstFlaggedMachineIsFoundOnlyFromChecksAgainstTheCurrentNormal() {
        val relearned = machine(listOf(flagged(100L)), baselineSince = 500L)
        val stillFlagged = machine(listOf(flagged(600L, CheckStatus.WATCH)), baselineSince = 500L).copy(id = "f")
        assertNull(HomeSummary.worstFlagged(listOf(relearned)))
        assertEquals(CheckStatus.WATCH, HomeSummary.worstFlagged(listOf(relearned, stillFlagged)))
        val changed = machine(listOf(flagged(700L)), baselineSince = 500L).copy(id = "c")
        assertEquals(CheckStatus.CHANGED, HomeSummary.worstFlagged(listOf(stillFlagged, changed)), "changed outranks to watch")
        assertNull(HomeSummary.worstFlagged(listOf(example)), "the example machine is never counted")
    }
}
