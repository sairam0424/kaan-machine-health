package app.kaan.domain

import app.kaan.dsp.Synth
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Regression tests for problems found by the second independent review and the emulator run. */
class BaselineGuardsTest {

    private fun newMachine() = Machine(id = "m1", name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun recording(seed: Long, a1x: Double = 1.0, humGain: Double = 1.0): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = a1x)
        val pcm = Synth.audio(seed, hum = humGain)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    private val changedRecord = CheckRecord(1L, CheckStatus.CHANGED, 1.4)

    @Test
    fun aBaselineCheckThatDisagreesWithTheEarlierOnesIsRejected() {
        val first = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(newMachine(), recording(1), 1L)).machine
        // The same pump but 5x the vibration: a different state, not a repeat of the first check.
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(first, recording(2, a1x = 5.0), 2L))
        assertTrue(out.problems.any { it.code == ProblemCode.INCONSISTENT_BASELINE && it.channel == Channel.VIBRATION })
        // A genuine repeat is accepted.
        assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(first, recording(3, a1x = 1.04), 3L))
    }

    @Test
    fun aMachineCanBeTaughtAgainWithoutLosingItsHistory() {
        var m = newMachine().copy(checks = listOf(changedRecord))
        for (seed in 1L..3L) m = (CheckEngine.run(m, recording(seed), 10L + seed) as CheckOutcome.BaselineAdded).machine
        assertTrue(m.baselineComplete)

        val reset = m.withoutBaseline()
        assertEquals(0, reset.baselineChecks)
        assertTrue(!reset.baselineComplete)
        assertEquals(listOf(changedRecord), reset.checks)
        // The cleared machine learns a new normal, even one that differs from the old normal.
        val again = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(reset, recording(9, a1x = 4.0), 20L))
        assertEquals(1, again.have)
    }

    @Test
    fun whereToLookFirstFollowsTheStrongestChangeOnly() {
        val record = changedRecord.copy(
            notes = listOf(
                ChangeNote(Channel.SOUND, 2900.0, 4100.0, 11.0),
                ChangeNote(Channel.VIBRATION, 21.9, 30.5, 6.0),
            ),
        )
        val lines = Explainer.explain(record, Language.EN).lines
        assertTrue(lines.any { it.contains("bearings, lubrication and air leaks") }, lines.toString())
        assertTrue(lines.none { it.contains("mounting bolts") }, "the weaker vibration change must not set the pointer")
    }

    @Test
    fun aSoundOnlyChangeWarnsThatTheMicrophoneHearsTheWholeRoom() {
        val soundOnly = changedRecord.copy(notes = listOf(ChangeNote(Channel.SOUND, 2900.0, 4100.0, 8.0)))
        assertTrue(Explainer.explain(soundOnly, Language.EN).lines.any { it.contains("hears the whole room") })
        val both = changedRecord.copy(notes = listOf(
            ChangeNote(Channel.SOUND, 2900.0, 4100.0, 8.0), ChangeNote(Channel.VIBRATION, 21.9, 30.5, 7.0)))
        assertTrue(Explainer.explain(both, Language.EN).lines.none { it.contains("hears the whole room") })
    }

    @Test
    fun theInconsistentBaselineMessageExistsInBothLanguages() {
        assertTrue(Explainer.problemText(ProblemCode.INCONSISTENT_BASELINE, Language.EN).contains("Learn normal again"))
        assertTrue(Explainer.problemText(ProblemCode.INCONSISTENT_BASELINE, Language.HI).contains("सिखाएँ"))
    }

    @Test
    fun filesSavedByAnOlderVersionStillLoad() {
        val old = """
            {"id":"old-1","name":"Old pump","kind":"PUMP","createdAtEpochMs":5,
             "checks":[{"atEpochMs":9,"status":"NORMAL","score":0.2}]}
        """.trimIndent()
        val m = Json { ignoreUnknownKeys = true }.decodeFromString(Machine.serializer(), old)
        assertEquals(Machine.SCHEMA_VERSION, m.schemaVersion)
        assertEquals(CheckStatus.NORMAL, m.checks.single().status)
        assertTrue(m.checks.single().notes.isEmpty())
    }
}
