package app.kaan.domain

import app.kaan.dsp.Synth
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The rule "only a usable check is saved, and a failed save is a message, not a crash", on the real code path. */
class CheckPersistenceTest {

    /** Records every save and can be told to fail like a full disk. */
    private class SpyRepository(private val failWith: IOException? = null) : MachineRepository {
        val saved = ArrayList<Machine>()
        override fun loadAll() = LoadedMachines(emptyList(), emptyList())
        override fun get(id: String): Machine? = null
        override fun save(machine: Machine) {
            failWith?.let { throw it }
            saved += machine
        }
        override fun delete(id: String) = Unit
    }

    private fun newMachine() = Machine(id = "m1", name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun recording(seed: Long): RecordingInput {
        val a = Synth.accel(seed = seed)
        return RecordingInput(a.t, a.x, a.y, a.z, Synth.audio(seed), 48000.0)
    }

    private fun taughtMachine(): Machine {
        var m = newMachine()
        for (seed in 1L..3L) m = (CheckEngine.run(m, recording(seed), 10L + seed) as CheckOutcome.BaselineAdded).machine
        return m
    }

    @Test
    fun aRejectedCheckNeverTouchesStorage() {
        val repo = SpyRepository()
        val rejected = CheckOutcome.Rejected(listOf(Problem(ProblemCode.TOO_QUIET, Channel.SOUND, "quiet")))
        val result = assertIs<PersistResult.Rejected>(CheckPersistence.apply(repo, rejected))
        assertEquals(rejected.problems, result.problems)
        assertTrue(repo.saved.isEmpty(), "a rejected check must not be saved")
    }

    @Test
    fun aBaselineCheckIsSavedExactlyOnce() {
        val repo = SpyRepository()
        val outcome = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(newMachine(), recording(1), 1L))
        val result = assertIs<PersistResult.BaselineSaved>(CheckPersistence.apply(repo, outcome))
        assertEquals(listOf(outcome.machine), repo.saved)
        assertEquals(outcome.machine, result.machine)
        assertEquals(1, result.have)
        assertEquals(CheckEngine.BASELINE_CHECKS, result.need)
    }

    @Test
    fun aScoredCheckIsSavedWithItsNewRecord() {
        val repo = SpyRepository()
        val outcome = assertIs<CheckOutcome.Scored>(CheckEngine.run(taughtMachine(), recording(77), 20_000L))
        val result = assertIs<PersistResult.Scored>(CheckPersistence.apply(repo, outcome))
        assertEquals(1, repo.saved.size)
        assertEquals(outcome.record, repo.saved.single().checks.last())
        assertEquals(outcome.record, result.record)
    }

    @Test
    fun aFullDiskBecomesAMessageNotAnException() {
        val repo = SpyRepository(failWith = IOException("No space left on device"))
        val outcome = assertIs<CheckOutcome.Scored>(CheckEngine.run(taughtMachine(), recording(77), 20_000L))
        val result = assertIs<PersistResult.SaveFailed>(CheckPersistence.apply(repo, outcome))
        assertTrue(result.reason.contains("No space left"), result.reason)
    }
}
