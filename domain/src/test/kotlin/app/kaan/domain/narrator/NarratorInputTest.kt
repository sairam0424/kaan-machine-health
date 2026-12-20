package app.kaan.domain.narrator

import app.kaan.domain.Channel
import app.kaan.domain.ChangeNote
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NarratorInputTest {
    private fun record(
        status: CheckStatus = CheckStatus.WATCH,
        evidence: EvidenceLevel? = EvidenceLevel.LOW,
        flat: Boolean = false,
        notes: List<ChangeNote> = listOf(ChangeNote(Channel.VIBRATION, 19.6, 28.2, 9.4)),
    ) = CheckRecord(1L, status, 1.1, flatChange = flat, notes = notes, evidence = evidence)

    @Test
    fun aFlaggedCheckBecomesTheFindingsASummarisingModelMayUse() {
        val input = assertNotNull(NarratorInput.from(record()))
        assertEquals("WATCH", input.status)
        assertEquals("low", input.evidence)
        assertEquals(1, input.checksInARow)
        assertEquals(listOf(NarratorChange("vibration", 20, 28, "higher", 9)), input.changes)
    }

    @Test
    fun numbersAreRoundedExactlyAsTheFixedTextRoundsThem() {
        // The fixed text prints the range with roundToInt and the amount with %.0f of the absolute value.
        val input = assertNotNull(NarratorInput.from(record(notes = listOf(ChangeNote(Channel.SOUND, 59.5, 99.5, -2.5)))))
        assertEquals(NarratorChange("sound", 60, 100, "lower", 3), input.changes.single())
    }

    @Test
    fun aRepeatedChangeSaysTwoChecksInARow() {
        assertEquals(2, NarratorInput.from(record(evidence = EvidenceLevel.MEDIUM))!!.checksInARow)
        assertEquals(2, NarratorInput.from(record(evidence = EvidenceLevel.HIGH))!!.checksInARow)
        assertEquals("strong", NarratorInput.from(record(evidence = EvidenceLevel.HIGH))!!.evidence)
    }

    @Test
    fun onlyTheThreeStrongestChangesAreKept() {
        val notes = (1..5).map { ChangeNote(Channel.VIBRATION, it * 10.0, it * 10.0 + 8, 10.0 - it) }
        val input = NarratorInput.from(record(notes = notes))!!
        assertEquals(listOf(10, 20, 30), input.changes.map { it.lowHz })
    }

    @Test
    fun aRecordSavedWithoutEvidenceCountsAsALowOneCheckFinding() {
        val input = assertNotNull(NarratorInput.from(record(evidence = null)))
        assertEquals("low", input.evidence)
        assertEquals(1, input.checksInARow)
    }

    @Test
    fun theFlatShiftFlagIsCarried() {
        assertEquals(true, NarratorInput.from(record(flat = true))!!.flatChange)
    }

    @Test
    fun aNormalCheckOrALostSignalHasNothingToNarrate() {
        assertNull(NarratorInput.from(record(status = CheckStatus.NORMAL, evidence = null)))
        assertNull(NarratorInput.from(record(status = CheckStatus.SIGNAL_LOST, evidence = null)))
    }
}
