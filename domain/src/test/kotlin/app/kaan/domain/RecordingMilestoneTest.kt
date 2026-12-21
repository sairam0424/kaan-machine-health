package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What a screen reader says while a recording runs. It must stay sparse: the ring changes every second and is
 * never announced, so these milestones are the only spoken progress. The first three sentences are the ones
 * shipped in 0.5.1 and are pinned here so adding the last-seconds line does not change them.
 */
class RecordingMilestoneTest {

    private fun en(done: Int, total: Int = 30) = RecordingMilestone.text(done, total, Language.EN)
    private fun hi(done: Int, total: Int = 30) = RecordingMilestone.text(done, total, Language.HI)

    @Test
    fun theStartAndTheTenSecondMilestonesAreExactlyWhatShippedIn051() {
        for (s in 0..9) assertEquals("30 seconds to go", en(s), "second $s")
        for (s in 10..19) assertEquals("10 seconds done, 20 to go", en(s), "second $s")
        for (s in 20..24) assertEquals("20 seconds done, 10 to go", en(s), "second $s")
        for (s in 0..9) assertEquals("30 सेकंड बाकी", hi(s), "second $s")
        for (s in 10..19) assertEquals("10 सेकंड पूरे, 20 बाकी", hi(s), "second $s")
        for (s in 20..24) assertEquals("20 सेकंड पूरे, 10 बाकी", hi(s), "second $s")
    }

    @Test
    fun theLastFiveSecondsHaveTheirOwnLineThatStaysTrueUntilTheEnd() {
        // "Last 5 seconds" is true at second 25 and still true at second 29, so it never has to be said again.
        for (s in 25..30) assertEquals("Last 5 seconds", en(s), "second $s")
        for (s in 25..30) assertEquals("आख़िरी 5 सेकंड", hi(s), "second $s")
    }

    @Test
    fun noLineEverSaysZeroToGo() {
        // The 0.5.1 line at the very end read "30 seconds done, 0 to go". A bare 0 (not the end of 10 or 20) must not return.
        val bareZeroToGo = Regex("(^|[^0-9])0 (to go|बाकी)")
        for (s in 0..30) for (lang in Language.entries) {
            val line = RecordingMilestone.text(s, 30, lang)
            assertFalse(bareZeroToGo.containsMatchIn(line), "second $s, $lang: $line")
        }
    }

    @Test
    fun theLineChangesOnlyThreeTimesInThirtySeconds() {
        // Sparse on purpose: more changes would be read out as noise. 0-9, 10-19, 20-24, 25-30 is four lines, three changes.
        for (lang in Language.entries) {
            val lines = (0..30).map { RecordingMilestone.text(it, 30, lang) }
            val changes = lines.zipWithNext().count { (a, b) -> a != b }
            assertEquals(3, changes, "$lang: $lines")
        }
    }

    @Test
    fun aSecondOutsideTheRecordingIsClampedNotInvented() {
        // Inputs where leaving the clamp out would change the words, compared with literals (not with en(0)).
        assertEquals("30 seconds to go", en(-15))
        assertEquals("30 सेकंड बाकी", hi(-15))
        assertEquals("5 seconds to go", en(45, total = 5))
        assertEquals("5 सेकंड बाकी", hi(45, total = 5))
    }

    @Test
    fun aLengthOfZeroOrLessNeverGoesNegative() {
        assertEquals("0 seconds to go", en(0, total = 0))
        assertEquals("0 seconds to go", en(7, total = -1))
        assertEquals("0 सेकंड बाकी", hi(7, total = -1))
    }

    @Test
    fun aSixSecondRecordingFlipsToTheLastStretchAtSecondOne() {
        // 6 seconds in total: second 0 has 6 to go, from second 1 five remain.
        assertEquals("6 seconds to go", en(0, total = 6))
        assertEquals("Last 5 seconds", en(1, total = 6))
        assertEquals("आख़िरी 5 सेकंड", hi(1, total = 6))
    }

    @Test
    fun aRecordingShorterThanTheLastStretchStartsWithItsLengthAndAnnouncesNothingElse() {
        // 5 seconds in total: the whole recording is the "last 5 seconds", so say how long it is instead.
        for (s in 0..5) assertEquals("5 seconds to go", en(s, total = 5), "second $s")
    }

    @Test
    fun aLengthThatIsNotAMultipleOfTenStillGetsAnAccurateLastStretch() {
        assertEquals("33 seconds to go", en(0, total = 33))
        assertEquals("20 seconds done, 13 to go", en(27, total = 33))
        // At second 28 of 33 five seconds remain, so the last-stretch line takes over from the ten-second line,
        // and it stays true through second 30 (where the ten-second rule alone would have said "3 to go").
        assertEquals("Last 5 seconds", en(28, total = 33))
        assertEquals("Last 5 seconds", en(30, total = 33))
    }

    @Test
    fun noHindiLineUsesTheWordsTheHindiReviewRuledOut() {
        val text = (0..30).joinToString("\n") { hi(it) }
        // The same four words the repository's other Hindi wording tests rule out.
        for (word in listOf("सिग्नल", "पंखुड", "ठीक", "स्वास्थ्य")) assertFalse(text.contains(word), "'$word' in: $text")
        assertTrue(text.contains("सेकंड"))
    }
}
