package app.kaan.domain

import app.kaan.dsp.Synth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** End-to-end behaviour on synthetic machines: baseline checks, scoring, rejection. Not field evidence. */
class CheckEngineTest {

    private fun newMachine() = Machine(id = "m1", name = "Test fan", kind = MachineKind.FAN, createdAtEpochMs = 1_000L)

    private fun recording(
        seed: Long,
        a1x: Double = 1.0,
        gain: Double = 1.0,
        nativeHz: Double = 420.0,
        humGain: Double = 1.0,
        audioNoise: Double = 0.002,
        seconds: Double = 30.0,
        extraTones: List<Pair<Double, Double>> = emptyList(),
    ): RecordingInput {
        val a = Synth.accel(seed = seed, seconds = seconds, nativeHz = nativeHz, a1x = a1x, gain = gain, extraTones = extraTones)
        val pcm = Synth.audio(seed = seed, seconds = seconds, hum = humGain, noise = audioNoise)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    private fun withBaseline(): Machine {
        var m = newMachine()
        for (seed in 1L..3L) {
            val out = CheckEngine.run(m, recording(seed, a1x = 1.0 + 0.03 * seed), nowEpochMs = 10_000L + seed)
            m = (out as CheckOutcome.BaselineAdded).machine
        }
        return m
    }

    @Test
    fun threeHealthyChecksBuildTheBaselineAndTheFourthIsScored() {
        var m = newMachine()
        for (i in 1..3) {
            val out = CheckEngine.run(m, recording(i.toLong()), 10_000L)
            val added = assertIs<CheckOutcome.BaselineAdded>(out)
            assertEquals(i, added.have)
            assertEquals(CheckEngine.BASELINE_CHECKS, added.need)
            m = added.machine
        }
        assertTrue(m.baselineComplete)
        assertTrue(m.checks.isEmpty(), "baseline checks are not scored checks")

        val scored = assertIs<CheckOutcome.Scored>(CheckEngine.run(m, recording(77), 20_000L))
        assertEquals(CheckStatus.NORMAL, scored.record.status)
        assertEquals(1, scored.machine.checks.size)
        assertEquals(3, scored.record.baselineChecks)
    }

    @Test
    fun theOriginalMachineIsNeverModified() {
        val before = newMachine()
        CheckEngine.run(before, recording(1), 1L)
        assertEquals(newMachine(), before)
    }

    @Test
    fun aLargeVibrationChangeIsReportedWithItsFrequencyRange() {
        val m = withBaseline()
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(m, recording(90, a1x = 3.5), 30_000L))
        // One strong check is shown as WATCH until a second one agrees (see Confirmation); the score and notes still say how far it is.
        assertEquals(CheckStatus.WATCH, out.record.status)
        assertTrue(out.record.awaitingConfirmation)
        val top = out.record.notes.first { it.channel == Channel.VIBRATION }
        assertTrue(24.0 >= top.lowHz && 24.0 < top.highHz, "band ${top.lowHz}-${top.highHz}")
        assertTrue(top.deltaDb > 6.0)
        assertTrue(out.record.score >= 1.0)
    }

    @Test
    fun aWornSoundIsReportedOnTheSoundChannel() {
        val m = withBaseline()
        val a = Synth.accel(seed = 91)
        val worn = Synth.audio(91, highTones = listOf(3000.0 to 0.01, 4200.0 to 0.01, 5500.0 to 0.01))
        val out = assertIs<CheckOutcome.Scored>(
            CheckEngine.run(m, RecordingInput(a.t, a.x, a.y, a.z, worn, 48000.0), 31_000L),
        )
        assertTrue(out.record.status != CheckStatus.NORMAL)
        assertTrue(out.record.notes.any { it.channel == Channel.SOUND && it.lowHz >= 1500.0 && it.deltaDb > 0.0 })
    }

    @Test
    fun aQuietRecordingIsRejectedAndTheMachineIsUnchanged() {
        val m = withBaseline()
        val a = Synth.accel(seed = 5, a1x = 0.0, noise = 1e-5)
        val pcm = Synth.audio(5, seconds = 30.0, hum = 0.0, noise = 1e-6)
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(m, RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0), 1L))
        assertTrue(out.problems.any { it.code == ProblemCode.TOO_QUIET })
    }

    @Test
    fun aVeryShortRecordingIsRejectedWithATypedProblem() {
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(newMachine(), recording(1, seconds = 1.0), 1L))
        assertEquals(ProblemCode.TOO_SHORT, out.problems.single().code)
    }

    @Test
    fun aDifferentSensorSpeedFromTheBaselineIsRejected() {
        val m = withBaseline()
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(m, recording(6, nativeHz = 150.0), 1L))
        assertEquals(ProblemCode.RATE_MISMATCH, out.problems.single().code)
    }

    @Test
    fun aMachineThatHasGoneSilentIsReportedAsSignalLost() {
        val m = withBaseline()
        // Every band about 26 dB down, but still above the quality gate: the machine is off, the phone is on it.
        val a = Synth.accel(seed = 7, gain = 0.05)
        val pcm = Synth.audio(7, hum = 0.05, noise = 0.0001)
        val out = assertIs<CheckOutcome.Scored>(
            CheckEngine.run(m, RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0), 40_000L),
        )
        assertEquals(CheckStatus.SIGNAL_LOST, out.record.status)
    }

    @Test
    fun aBaselineCheckWithAPoorRecordingIsNotAccepted() {
        val a = Synth.accel(seed = 8, a1x = 0.0, noise = 1e-5)
        val pcm = Synth.audio(8, hum = 0.0, noise = 1e-6)
        val out = CheckEngine.run(newMachine(), RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0), 1L)
        assertIs<CheckOutcome.Rejected>(out)
    }
}
