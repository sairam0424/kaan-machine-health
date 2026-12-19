package app.kaan.domain

import kotlinx.serialization.json.Json
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The words and numbers the screens show: when a check was made, how loud the live signal is, and the sample machine. */
class PresentationTest {

    private val now = 1_800_000_000_000L
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun ago(ms: Long, lang: Language) = Explainer.relativeTime(now - ms, now, lang, zone)

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun aRecentCheckIsDescribedInPlainWordsInBothLanguages() {
        assertEquals("just now", ago(20_000, Language.EN))
        assertEquals("5 min ago", ago(5 * minute, Language.EN))
        assertEquals("1 hour ago", ago(hour + 5 * minute, Language.EN))
        assertEquals("3 hours ago", ago(3 * hour, Language.EN))
        assertEquals("yesterday", ago(30 * hour, Language.EN))
        assertEquals("4 days ago", ago(4 * day, Language.EN))
        assertEquals("अभी", ago(20_000, Language.HI))
        assertEquals("3 घंटे पहले", ago(3 * hour, Language.HI))
        assertEquals("कल", ago(30 * hour, Language.HI))
        assertEquals("4 दिन पहले", ago(4 * day, Language.HI))
    }

    @Test
    fun anOldCheckShowsItsDateAndAClockThatRanBackwardsNeverShowsNegativeTime() {
        val old = ago(40 * day, Language.EN)
        assertTrue(old.matches(Regex("\\d{1,2} [A-Z][a-z]{2}( \\d{4})?")), old)
        assertEquals("just now", Explainer.relativeTime(now + 10 * minute, now, Language.EN, zone))
    }

    @Test
    fun liveLevelsAreZeroAtTheFloorOneAtTheCeilingAndNeverLeaveTheRange() {
        assertEquals(0f, LiveLevel.of(0.001, floor = 0.02, ceiling = 5.0))
        assertEquals(0f, LiveLevel.of(0.02, floor = 0.02, ceiling = 5.0))
        assertEquals(1f, LiveLevel.of(50.0, floor = 0.02, ceiling = 5.0))
        val mid = LiveLevel.of(0.316, floor = 0.02, ceiling = 5.0)
        assertTrue(mid > 0.4f && mid < 0.6f, "a level halfway on a log scale is about half: $mid")
        assertEquals(0f, LiveLevel.of(Double.NaN, floor = 0.02, ceiling = 5.0))
    }

    @Test
    fun theSampleMachineIsLabelledCompleteAndConsistent() {
        val m = SampleMachine.create(now)
        assertTrue(m.isSample, "it must be marked so the app can say it is example data")
        assertTrue(m.baselineComplete)
        assertTrue(m.checks.size >= 10)
        assertEquals(m.checks.sortedBy { it.atEpochMs }, m.checks, "history is oldest first")
        assertTrue(m.checks.all { it.atEpochMs <= now })
        for (c in m.checks) {
            val expected = when {
                c.score >= 1.0 -> CheckStatus.CHANGED
                c.score >= 0.65 -> CheckStatus.WATCH
                else -> CheckStatus.NORMAL
            }
            assertEquals(expected, c.status, "status must match the score: $c")
        }
        assertTrue(m.checks.any { it.status == CheckStatus.CHANGED && it.notes.isNotEmpty() })
    }

    @Test
    fun theSampleMachineSurvivesStorageAndAnOrdinaryMachineIsNotASample() {
        val json = Json { encodeDefaults = true }
        val m = SampleMachine.create(now)
        assertEquals(m, json.decodeFromString(Machine.serializer(), json.encodeToString(Machine.serializer(), m)))
        assertFalse(Machine(id = "m1", name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L).isSample)
    }

    @Test
    fun anExplanationSeparatesWhatChangedFromWhatToDo() {
        val record = CheckRecord(
            atEpochMs = now,
            status = CheckStatus.CHANGED,
            score = 1.4,
            notes = listOf(ChangeNote(Channel.VIBRATION, 21.9, 30.5, 8.0)),
            flatChange = true,
        )
        val e = Explainer.explain(record, Language.EN)
        assertEquals(1, e.changeLines.size)
        assertTrue(e.changeLines.single().contains("Vibration at 22-31 Hz"), e.changeLines.toString())
        assertTrue(e.adviceLines.isNotEmpty(), "there is something to check first")
        assertEquals(e.changeLines + e.adviceLines, e.lines, "the combined list the report uses is unchanged")
    }

    @Test
    fun everyShortStatusLabelExistsInBothLanguages() {
        for (s in CheckStatus.entries) for (l in Language.entries) {
            assertTrue(Explainer.shortStatusLabel(s, l).isNotBlank())
        }
    }
}
