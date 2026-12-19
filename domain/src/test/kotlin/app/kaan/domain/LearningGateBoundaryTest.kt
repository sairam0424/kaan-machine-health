package app.kaan.domain

import app.kaan.dsp.Synth
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Where the learning gate draws its line. Every other test uses an idle phone (about 0.04 m/s2) or a strong
 * machine (about 0.69), so the 0.06 line itself, and everything between, was never pinned: raising the
 * line to 0.16 would have refused a perfectly good quiet machine with every test still green.
 *
 * Synth.accel puts one tone on x, y and z with weights 0.3, 0.2 and 0.9, so the gate's magnitude has an
 * RMS of A * sqrt(0.3^2 + 0.2^2 + 0.9^2) / sqrt(2). The amplitude is chosen from the RMS wanted.
 */
class LearningGateBoundaryTest {

    private val gateRmsPerAmplitude = sqrt(0.3 * 0.3 + 0.2 * 0.2 + 0.9 * 0.9) / sqrt(2.0)

    private fun recordingAtGateRms(seed: Long, gateRms: Double): RecordingInput {
        // Almost no sensor noise, so the tone alone sets the number; the sound is a healthy hum so only vibration decides.
        val a = Synth.accel(seed = seed, a1x = gateRms / gateRmsPerAmplitude, noise = 1e-4)
        return RecordingInput(a.t, a.x, a.y, a.z, Synth.audio(seed, hum = 1.0, noise = 0.002), 48000.0)
    }

    private fun firstCheck(gateRms: Double) =
        CheckEngine.run(Machine("m-1", "Pump", MachineKind.PUMP, 1L), recordingAtGateRms(seed = 3, gateRms = gateRms), 10L)

    @Test
    fun justUnderTheLineIsRefusedAsNoMachineSignal() {
        for (rms in listOf(0.045, 0.055)) {
            val rejected = assertIs<CheckOutcome.Rejected>(firstCheck(rms), "gate RMS $rms must be refused while learning")
            assertEquals(ProblemCode.TOO_QUIET, rejected.problems.single { it.channel == Channel.VIBRATION }.code, "gate RMS $rms")
        }
    }

    @Test
    fun justOverTheLineIsAcceptedAsAHealthyCheck() {
        for (rms in listOf(0.07, 0.09)) assertIs<CheckOutcome.BaselineAdded>(firstCheck(rms), "gate RMS $rms must be accepted while learning")
    }

    @Test
    fun aQuietButRunningMachineWellOverTheLineIsAccepted() {
        for (rms in listOf(0.18, 0.4)) assertIs<CheckOutcome.BaselineAdded>(firstCheck(rms), "gate RMS $rms must be accepted while learning")
    }
}
