package app.kaan.domain

import app.kaan.dsp.Synth
import java.nio.file.Files
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A machine's whole life on disk, with the app "restarted" between steps: nothing is kept in
 * memory between a check and the next one except what the repository saved. Synthetic signals.
 */
class LifecycleEndToEndTest {

    private fun recording(
        seed: Long,
        a1x: Double = 1.0,
        gain: Double = 1.0,
        humGain: Double = 1.0,
        audioNoise: Double = 0.002,
        quiet: Boolean = false,
    ): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = if (quiet) 0.0 else a1x, gain = gain, noise = if (quiet) 1e-5 else 0.05)
        val pcm = Synth.audio(seed, hum = if (quiet) 0.0 else humGain, noise = if (quiet) 1e-6 else audioNoise)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    @Test
    fun aMachineKeepsItsBaselineAndHistoryAcrossRestarts() {
        val dir = Files.createTempDirectory("kaan-life").toFile()
        JsonFileMachineRepository(dir).save(Machine("pump-1", "Borewell pump", MachineKind.PUMP, 1L))

        // Three healthy baseline checks, with a fresh repository (an app restart) before each one.
        for (seed in 1L..3L) {
            val repo = JsonFileMachineRepository(dir)
            val machine = repo.get("pump-1")!!
            val out = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(machine, recording(seed, a1x = 1.0 + 0.03 * seed), 100L + seed))
            assertEquals(seed.toInt(), out.have)
            repo.save(out.machine)
        }
        assertTrue(JsonFileMachineRepository(dir).get("pump-1")!!.baselineComplete)

        // Then a mixed run of checks, again with a restart before each.
        fun check(input: RecordingInput, at: Long): CheckOutcome {
            val repo = JsonFileMachineRepository(dir)
            val outcome = CheckEngine.run(repo.get("pump-1")!!, input, at)
            if (outcome is CheckOutcome.Scored) repo.save(outcome.machine)
            return outcome
        }
        assertIs<CheckOutcome.Scored>(check(recording(50), 200L))
        assertIs<CheckOutcome.Scored>(check(recording(51, a1x = 3.5), 300L))
        assertIs<CheckOutcome.Scored>(check(recording(52, gain = 0.05, humGain = 0.05, audioNoise = 0.0001), 400L))
        assertIs<CheckOutcome.Rejected>(check(recording(53, quiet = true), 500L))
        assertIs<CheckOutcome.Scored>(check(recording(54), 600L))

        val reloaded = JsonFileMachineRepository(dir).loadAll()
        assertTrue(reloaded.unreadableFiles.isEmpty())
        val machine = reloaded.machines.single()
        assertEquals(
            // The second check is a strong change after a normal one: shown as WATCH until a repeat agrees (see Confirmation).
            listOf(CheckStatus.NORMAL, CheckStatus.WATCH, CheckStatus.SIGNAL_LOST, CheckStatus.NORMAL),
            machine.checks.map { it.status },
        )
        assertEquals(listOf(200L, 300L, 400L, 600L), machine.checks.map { it.atEpochMs })
        assertEquals(3, machine.baselineChecks, "scored checks must not change the baseline")

        val zone = ZoneId.of("Asia/Kolkata")
        val english = Explainer.reportLines(machine, machine.checks.last(), Language.EN, zone)
        assertTrue(english.first().contains("Borewell pump"))
        assertTrue(english.contains("Recent checks"))
        assertTrue(english.any { it.contains("Clearly different from normal") || it.contains("No machine signal found") })

        val hindi = Explainer.reportLines(machine, machine.checks.last(), Language.HI, zone)
        assertTrue(hindi.joinToString("\n").any { it in 'ऀ'..'ॿ' })
        assertTrue(hindi.last().contains("Kaan"))
    }

    @Test
    fun aRejectedCheckLeavesTheSavedMachineUntouched() {
        val dir = Files.createTempDirectory("kaan-life2").toFile()
        val repo = JsonFileMachineRepository(dir)
        repo.save(Machine("fan-1", "Fan", MachineKind.FAN, 1L))
        val before = repo.get("fan-1")
        val out = CheckEngine.run(repo.get("fan-1")!!, recording(9, quiet = true), 10L)
        assertIs<CheckOutcome.Rejected>(out)
        assertEquals(before, JsonFileMachineRepository(dir).get("fan-1"))
    }
}
