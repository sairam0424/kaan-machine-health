package app.kaan.domain

import app.kaan.dsp.Synth
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A phone lying still has accelerometer noise of about 0.040 m/s^2 (measured on a Realme 3 Pro).
 * While Kaan is learning a machine's normal, that must not be accepted as "the machine": a stopped
 * machine would become the baseline. Scoring a later check is different: a recording at the noise
 * floor is then a result (a machine that was switched off), not a rejected check.
 *
 * The gate that applies depends on whether the baseline is complete, so each step of that
 * transition is pinned: the first, second and third baseline checks, a complete baseline, and a
 * baseline that was reset for re-learning.
 */
class PhoneNoiseFloorEngineTest {

    private val perAxisNoise = 0.040 / sqrt(3.0)

    private fun idlePhone(seed: Long): RecordingInput {
        // No machine tone at all, only the sensor's own noise; the sound is a healthy hum so only vibration is at fault.
        val a = Synth.accel(seed = seed, a1x = 0.0, noise = perAxisNoise)
        val pcm = Synth.audio(seed, hum = 1.0, noise = 0.002)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    private fun runningMachine(seed: Long): RecordingInput {
        val a = Synth.accel(seed = seed)
        val pcm = Synth.audio(seed, hum = 1.0, noise = 0.002)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    private fun newMachine() = Machine("pump-1", "Borewell pump", MachineKind.PUMP, 1L)

    /** A machine that has `checks` accepted healthy baseline checks. */
    private fun machineWithBaseline(checks: Int): Machine {
        var machine = newMachine()
        for (seed in 1L..checks) {
            machine = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(machine, runningMachine(seed), 10L + seed)).machine
        }
        assertEquals(checks, machine.baselineChecks)
        return machine
    }

    private fun assertRefusedAsNoMachineSignal(out: CheckOutcome) {
        val rejected = assertIs<CheckOutcome.Rejected>(out)
        val problem = rejected.problems.single { it.channel == Channel.VIBRATION }
        assertEquals(ProblemCode.TOO_QUIET, problem.code)
    }

    @Test
    fun aStoppedMachineCannotBecomeTheNormalOfThatMachine() {
        assertRefusedAsNoMachineSignal(CheckEngine.run(newMachine(), idlePhone(21), 10L))
    }

    @Test
    fun theSecondBaselineCheckAlsoDemandsASignal() {
        assertRefusedAsNoMachineSignal(CheckEngine.run(machineWithBaseline(1), idlePhone(22), 20L))
    }

    @Test
    fun theThirdBaselineCheckAlsoDemandsASignal() {
        // Two checks are not yet a baseline, so the learning gate still applies to the third.
        assertRefusedAsNoMachineSignal(CheckEngine.run(machineWithBaseline(2), idlePhone(23), 30L))
    }

    @Test
    fun onceTheBaselineIsCompleteARecordingAtTheNoiseFloorIsScoredNotRefused() {
        val machine = machineWithBaseline(CheckEngine.BASELINE_CHECKS)
        assertTrue(machine.baselineComplete)
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(machine, idlePhone(24), 40L))
        assertEquals(machine.checks.size + 1, out.machine.checks.size, "a machine that was switched off is recorded in the history")
        assertEquals(machine.baselineChecks, out.machine.baselineChecks, "a scored check never changes the learned normal")
    }

    @Test
    fun resettingTheBaselineBringsTheLearningGateBack() {
        val relearning = machineWithBaseline(CheckEngine.BASELINE_CHECKS).withoutBaseline()
        assertRefusedAsNoMachineSignal(CheckEngine.run(relearning, idlePhone(25), 50L))
    }

    @Test
    fun aRunningMachineIsStillAcceptedAtEveryStepOfLearning() {
        var machine = newMachine()
        for (seed in 31L..33L) {
            machine = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(machine, runningMachine(seed), seed)).machine
        }
        assertTrue(machine.baselineComplete)
    }
}
