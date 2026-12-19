package app.kaan.domain

import app.kaan.dsp.Synth
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * A phone lying still has accelerometer noise of about 0.040 m/s^2 (measured on a Realme 3 Pro).
 * While Kaan is learning a machine's normal, that must not be accepted as "the machine": a stopped
 * machine would become the baseline. Scoring a later check is different: a stopped machine is then
 * a result (SIGNAL_LOST, see CheckEngineTest), not a rejected check.
 */
class PhoneNoiseFloorEngineTest {

    private val perAxisNoise = 0.040 / sqrt(3.0)

    private fun idlePhone(seed: Long): RecordingInput {
        // No machine tone at all, only the sensor's own noise; the sound is a healthy hum so only vibration is at fault.
        val a = Synth.accel(seed = seed, a1x = 0.0, noise = perAxisNoise)
        val pcm = Synth.audio(seed, hum = 1.0, noise = 0.002)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    @Test
    fun aStoppedMachineCannotBecomeTheNormalOfThatMachine() {
        val machine = Machine("pump-1", "Borewell pump", MachineKind.PUMP, 1L)
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(machine, idlePhone(21), 10L))
        val problem = out.problems.single { it.channel == Channel.VIBRATION }
        assertEquals(ProblemCode.TOO_QUIET, problem.code)
    }
}
