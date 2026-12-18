package app.kaan.domain

import app.kaan.dsp.DriftThresholds
import app.kaan.dsp.Synth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** How the engine treats the two channels (vibration and sound) and the thresholds it is given. */
class CheckEngineChannelsTest {

    private fun newMachine() = Machine(id = "m1", name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun recording(seed: Long, a1x: Double = 1.0, humGain: Double = 1.0): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = a1x)
        val pcm = Synth.audio(seed, hum = humGain)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    private fun withBaseline(): Machine {
        var m = newMachine()
        for (seed in 1L..3L) {
            m = (CheckEngine.run(m, recording(seed, a1x = 1.0 + 0.03 * seed), 10L + seed) as CheckOutcome.BaselineAdded).machine
        }
        return m
    }

    @Test
    fun aSoundOnlyChangeDoesNotListTheUnchangedVibrationChannelAsWhatChanged() {
        // Ordinary repeat scatter: one vibration band about 3 dB above the baseline mean, well inside normal.
        val a = Synth.accel(seed = 91, a1x = 1.5)
        val worn = Synth.audio(91, highTones = listOf(3000.0 to 0.01, 4200.0 to 0.01, 5500.0 to 0.01))
        val out = assertIs<CheckOutcome.Scored>(
            CheckEngine.run(withBaseline(), RecordingInput(a.t, a.x, a.y, a.z, worn, 48000.0), 31_000L),
        )
        assertTrue(out.record.notes.isNotEmpty(), "the sound change must be reported")
        assertTrue(
            out.record.notes.all { it.channel == Channel.SOUND },
            "only the channel that changed may be listed: ${out.record.notes}",
        )
    }

    @Test
    fun aPhoneWhoseSensorsAreTooSlowIsToldItCannotBeUsed() {
        val slowSensor = Synth.accel(seed = 5, nativeHz = 50.0)
        val out = assertIs<CheckOutcome.Rejected>(
            CheckEngine.run(newMachine(), RecordingInput(slowSensor.t, slowSensor.x, slowSensor.y, slowSensor.z, Synth.audio(5), 48000.0), 1L),
        )
        assertEquals(ProblemCode.UNSUPPORTED_DEVICE, out.problems.single().code)

        val a = Synth.accel(seed = 6)
        val slowMicrophone = assertIs<CheckOutcome.Rejected>(
            CheckEngine.run(newMachine(), RecordingInput(a.t, a.x, a.y, a.z, Synth.audio(6), 22_050.0), 1L),
        )
        assertEquals(ProblemCode.UNSUPPORTED_DEVICE, slowMicrophone.problems.single().code)
    }

    @Test
    fun aDifferentMicrophoneRateFromTheBaselineIsRefusedWithAClearReason() {
        val a = Synth.accel(seed = 7)
        val out = assertIs<CheckOutcome.Rejected>(
            CheckEngine.run(withBaseline(), RecordingInput(a.t, a.x, a.y, a.z, Synth.audio(7), 44_100.0), 1L),
        )
        val problem = out.problems.single()
        assertEquals(ProblemCode.BASELINE_SETTINGS_CHANGED, problem.code)
        assertEquals(Channel.SOUND, problem.channel)
    }

    @Test
    fun aDifferentMicrophoneSourceFromTheBaselineIsRefused() {
        fun input(seed: Long, source: String): RecordingInput {
            val a = Synth.accel(seed = seed, a1x = 1.0 + 0.03 * seed)
            return RecordingInput(a.t, a.x, a.y, a.z, Synth.audio(seed), 48000.0, audioSource = source)
        }
        var m = newMachine()
        for (seed in 1L..3L) m = (CheckEngine.run(m, input(seed, "UNPROCESSED"), seed) as CheckOutcome.BaselineAdded).machine

        // The same phone falling back to the processed microphone is a different instrument.
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(m, input(4, "MIC"), 4L))
        assertEquals(ProblemCode.BASELINE_SETTINGS_CHANGED, out.problems.single().code)
        assertEquals(Channel.SOUND, out.problems.single().channel)

        assertIs<CheckOutcome.Scored>(CheckEngine.run(m, input(5, "UNPROCESSED"), 5L))
    }

    @Test
    fun aMutedMicrophoneIsNotReportedAsAQuietMachine() {
        val a = Synth.accel(seed = 6)
        val muted = RecordingInput(a.t, a.x, a.y, a.z, DoubleArray(48_000 * 30), 48000.0)
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(newMachine(), muted, 1L))
        val sound = out.problems.filter { it.channel == Channel.SOUND }.map { it.code }
        assertTrue(ProblemCode.MICROPHONE_BLOCKED in sound && ProblemCode.TOO_QUIET in sound, sound.toString())

        // The user is told about the microphone, not also that "no machine signal" was found.
        val shown = Explainer.visibleProblems(out.problems).filter { it.channel == Channel.SOUND }
        assertEquals(listOf(ProblemCode.MICROPHONE_BLOCKED), shown.map { it.code })
    }

    @Test
    fun theThresholdsGivenToTheEngineAlsoGovernBaselineAcceptance() {
        val first = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(newMachine(), recording(1), 1L)).machine
        val different = recording(2, a1x = 5.0)

        // With the default thresholds a 5x vibration is a different machine state and is refused.
        assertIs<CheckOutcome.Rejected>(CheckEngine.run(first, different, 2L))

        // A caller that deliberately raises every threshold gets the same rules at acceptance time.
        val lenient = DriftThresholds(changedZ = 1_000.0, changedRmsZ = 1_000.0)
        val accepted = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(first, different, 2L, lenient))
        assertEquals(2, accepted.have)
    }
}
