package app.kaan.domain

import app.kaan.dsp.Synth
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * "Learn normal again" through the real engine and the real storage, not hand-built machines: after the old normal is
 * forgotten, results scored against it are history, not the machine's answer, however the phone's clock behaves, and
 * from the very first moment (before any new baseline check). A machine file written before this was tracked still loads.
 */
class RelearnEndToEndTest {

    private fun recording(seed: Long, a1x: Double = 1.0): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = a1x, gain = 1.0, noise = 0.05)
        val pcm = Synth.audio(seed, hum = 1.0, noise = 0.002)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    /** Three baseline checks at [t], [t]+1, [t]+2. */
    private fun learned(machine: Machine, t: Long): Machine {
        var m = machine
        for (i in 0L..2L) m = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(m, recording(1 + i, a1x = 1.0 + 0.03 * i), t + i)).machine
        assertTrue(m.baselineComplete)
        return m
    }

    private fun scored(machine: Machine, seed: Long, at: Long, a1x: Double = 3.5): Machine =
        assertIs<CheckOutcome.Scored>(CheckEngine.run(machine, recording(seed, a1x), at)).machine

    private val fresh = Machine("m1", "Pump", MachineKind.PUMP, 1L)

    @Test
    fun theOldResultStopsBeingCurrentTheMomentTheNormalIsForgotten() {
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        assertNotNull(flagged.currentCheck, "before: the flagged check is the machine's answer")

        val forgotten = flagged.withoutBaseline()
        assertNull(forgotten.currentCheck, "nothing is current before any new baseline check")
        assertTrue(forgotten.currentChecks.isEmpty())
        assertEquals(1, forgotten.checks.size, "the history is kept")
    }

    @Test
    fun itStaysHistoryAfterTheNewNormalIsLearnedAndUntilANewCheckIsScored() {
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        val relearned = learned(flagged.withoutBaseline(), 3_000L)
        assertNull(relearned.currentCheck)
        assertEquals(1, relearned.checks.size)

        val after = scored(relearned, seed = 30, at = 4_000L, a1x = 1.0)
        assertEquals(4_000L, after.currentCheck?.atEpochMs)
        assertEquals(1, after.currentChecks.size)
        assertEquals(2, after.checks.size, "the old check is still in the history")
    }

    @Test
    fun aPhoneClockSetBackDoesNotHideANewCheck() {
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        val relearned = learned(flagged.withoutBaseline(), 10_000L)
        // The clock was moved back: this check is stamped EARLIER than the normal that was just learned.
        val after = scored(relearned, seed = 30, at = 5_000L, a1x = 1.0)
        assertEquals(5_000L, after.currentCheck?.atEpochMs, "a time comparison would have hidden this check")
    }

    @Test
    fun anOldResultStampedLaterBecauseTheClockMovedBackIsStillNotCurrent() {
        // The old check carries a time later than the new normal (the clock went back while relearning).
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 50_000L)
        val relearned = learned(flagged.withoutBaseline(), 10_000L)
        assertNull(relearned.currentCheck, "a time comparison would have shown the old check as current again")
    }

    @Test
    fun theMarkerSurvivesStorage() {
        val dir = Files.createTempDirectory("kaan-relearn").toFile().also { it.deleteOnExit() }
        val repo = JsonFileMachineRepository(dir)
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        repo.save(flagged.withoutBaseline())
        assertNull(repo.get("m1")!!.currentCheck)
        repo.save(scored(learned(repo.get("m1")!!, 3_000L), seed = 30, at = 4_000L, a1x = 1.0))
        assertEquals(4_000L, repo.get("m1")!!.currentCheck?.atEpochMs)
    }

    @Test
    fun aMachineFileWrittenBeforeTheMarkerExistedStillLoadsAndKeepsItsLastCheck() {
        val m = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        // What an older app wrote: no marker in the file.
        val oldFile = Json { encodeDefaults = false }.encodeToString(Machine.serializer(), m.copy(historyBeforeBaseline = -1))
        assertTrue(!oldFile.contains("historyBeforeBaseline"), oldFile)
        val dir = Files.createTempDirectory("kaan-oldfile").toFile().also { it.deleteOnExit() }
        dir.resolve("m1.json").writeText(oldFile)
        val loaded = JsonFileMachineRepository(dir).get("m1")!!
        assertEquals(-1, loaded.historyBeforeBaseline)
        assertEquals(2_000L, loaded.currentCheck?.atEpochMs, "compared by time, as before")
    }

    @Test
    fun theSharedRecordListsOnlyChecksScoredAgainstTheCurrentNormal() {
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        val relearned = learned(flagged.withoutBaseline(), 3_000L)
        val none = Explainer.reportLines(relearned, relearned.currentCheck, Language.EN, java.time.ZoneId.of("UTC"))
        assertTrue(none.none { it == "Recent checks" }, "no check has been scored against the new normal yet: $none")
        val after = scored(relearned, seed = 30, at = 4_000L, a1x = 1.0)
        val some = Explainer.reportLines(after, after.currentCheck, Language.EN, java.time.ZoneId.of("UTC"))
        val recent = some.dropWhile { it != "Recent checks" }.drop(1).takeWhile { !it.startsWith("Kaan shows") }
        assertEquals(1, recent.size, "only the new check, not the old one: $some")
    }

    @Test
    fun aMachineThatTheOlderAppResetIsFixedUpByItsFirstNewBaselineCheck() {
        val flagged = scored(learned(fresh, 1_000L), seed = 20, at = 2_000L)
        // What the published 0.5.1 saved after "Learn normal again": the baselines gone, no marker.
        val resetByOlderApp = flagged.copy(vibration = null, sound = null, historyBeforeBaseline = -1)
        val relearned = learned(resetByOlderApp, 10_000L)
        assertNull(relearned.currentCheck, "the old check is history")
        assertEquals(1, relearned.checks.size)
        // From now on a clock set back cannot hide a new check, because the first new baseline check set the marker.
        val after = scored(relearned, seed = 30, at = 5_000L, a1x = 1.0)
        assertEquals(5_000L, after.currentCheck?.atEpochMs)
    }
}
