package app.kaan.domain

import app.kaan.dsp.Synth
import java.time.ZoneId
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What a knock or a frozen sensor does to a whole check, as the app sees it. Synthetic recordings, not field data. */
class RobustCaptureEngineTest {
    private val nativeHz = 420.0
    private val hour = 60L * 60 * 1000

    private fun recording(seed: Long, knocksAtSeconds: List<Double> = emptyList(), freezeFrom: Int? = null, a1x: Double = 1.0): RecordingInput {
        val a = Synth.accel(seed = seed, nativeHz = nativeHz, a1x = a1x)
        val x = a.x.copyOf(); val y = a.y.copyOf(); val z = a.z.copyOf()
        val rnd = Random(seed + 1000)
        for (s in knocksAtSeconds) {
            val from = (s * nativeHz).toInt()
            for (i in from until from + 8) { x[i] += 6.0 * rnd.nextGaussian(); y[i] += 6.0 * rnd.nextGaussian(); z[i] += 6.0 * rnd.nextGaussian() }
        }
        if (freezeFrom != null) for (i in freezeFrom until freezeFrom + 840) { x[i] = x[freezeFrom]; y[i] = y[freezeFrom]; z[i] = z[freezeFrom] }
        return RecordingInput(a.t, x, y, z, Synth.audio(seed = seed), 48000.0)
    }

    private fun withBaseline(): Machine {
        var m = Machine(id = "m1", name = "Test fan", kind = MachineKind.FAN, createdAtEpochMs = 1_000L)
        for (seed in 1L..3L) m = (CheckEngine.run(m, recording(seed, a1x = 1.0 + 0.03 * seed), 10_000L + seed) as CheckOutcome.BaselineAdded).machine
        return m
    }

    @Test
    fun aHealthyMachineWithOneKnockStillReadsNormal() {
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(77, knocksAtSeconds = listOf(10.0)), 100 * hour))
        assertEquals(CheckStatus.NORMAL, out.record.status, "one knock must not look like a change in the machine")
    }

    @Test
    fun aKnockDuringABaselineCheckDoesNotSpoilTheMachinesNormal() {
        var m = Machine(id = "m1", name = "Test fan", kind = MachineKind.FAN, createdAtEpochMs = 1_000L)
        m = (CheckEngine.run(m, recording(1, knocksAtSeconds = listOf(10.0)), 10_001L) as CheckOutcome.BaselineAdded).machine
        for (seed in 2L..3L) m = (CheckEngine.run(m, recording(seed), 10_000L + seed) as CheckOutcome.BaselineAdded).machine
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(m, recording(77), 100 * hour))
        assertEquals(CheckStatus.NORMAL, out.record.status)
    }

    @Test
    fun aRecordingFullOfKnocksIsRefusedWithTheHoldSteadyAdvice() {
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(withBaseline(), recording(77, knocksAtSeconds = (2..19).map { 1.5 * it }), 100 * hour))
        val problem = out.problems.single { it.channel == Channel.VIBRATION }
        assertEquals(ProblemCode.UNSTEADY, problem.code)
        assertTrue(Explainer.problemText(problem.code, Language.EN, problem.channel).contains("steady"))
    }

    @Test
    fun aFrozenStretchIsRefusedAsUnusableData() {
        val out = assertIs<CheckOutcome.Rejected>(CheckEngine.run(withBaseline(), recording(77, freezeFrom = 6000), 100 * hour))
        val problem = out.problems.single { it.channel == Channel.VIBRATION }
        assertEquals(ProblemCode.INVALID_DATA, problem.code)
        assertTrue(Explainer.problemText(problem.code, Language.EN, problem.channel).contains("unusable data"))
    }

    // ---- the shared record ----

    private fun record(evidence: EvidenceLevel?, status: CheckStatus = CheckStatus.CHANGED) =
        CheckRecord(1_800_000_000_000L, status, 1.3, vibrationScore = 1.3, soundScore = 0.1, evidence = evidence,
            notes = listOf(ChangeNote(Channel.VIBRATION, 20.0, 28.0, 9.0)))

    private val machine = Machine(id = "m1", name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test
    fun theSharedRecordOfAFirstFlaggedCheckStatesLowEvidenceAndAsksForARepeat() {
        val r = record(EvidenceLevel.LOW, CheckStatus.WATCH)
        val lines = Explainer.reportLines(machine, r, Language.EN, zone)
        assertTrue(lines.any { it.startsWith("Evidence that it changed: low") }, lines.toString())
        assertTrue(lines.contains(Explainer.repeatAdvice(Language.EN)))
    }

    @Test
    fun theSharedRecordOfARepeatedChangeStatesTheEvidenceAndKeepsTheCaution() {
        // The caution stays on every flagged record, as on the screen (HealthRecordTextTest pins that parity).
        val lines = Explainer.reportLines(machine, record(EvidenceLevel.HIGH), Language.EN, zone)
        assertTrue(lines.any { it.startsWith("Evidence that it changed: strong") }, lines.toString())
        assertTrue(lines.contains(Explainer.repeatAdvice(Language.EN)))
    }

    @Test
    fun aRecordSavedBeforeEvidenceExistedStillCarriesTheRepeatCaution() {
        val lines = Explainer.reportLines(machine, record(null), Language.EN, zone)
        assertTrue(lines.contains(Explainer.repeatAdvice(Language.EN)))
        assertTrue(lines.none { it.startsWith("Evidence") })
    }
}
