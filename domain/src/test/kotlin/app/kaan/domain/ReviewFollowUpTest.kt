package app.kaan.domain

import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.VibrationPipeline
import java.time.ZoneId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Follow-ups from three independent reviews of the redesign: the example machine must agree with the
 * real scorer, the Hindi layer must not overstate or mislead, and the live hint must use the same line
 * as the quality gate.
 */
class ReviewFollowUpTest {

    private val now = 1_800_000_000_000L
    private val zone = ZoneId.of("Asia/Kolkata")
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private fun hasDevanagari(s: String) = s.any { it in 'ऀ'..'ॿ' }

    // ---- the example machine ----

    @Test
    fun everyNoteOfTheSampleNamesARealBandOfTheRealPlan() {
        val m = SampleMachine.create(now)
        val vib = VibrationPipeline.forNativeRate(400.0).plan
        val snd = AudioPipeline.forSampleRate(48_000.0, "UNPROCESSED").plan
        fun near(a: Double, b: Double) = abs(a - b) < 0.5
        for (note in m.checks.flatMap { it.notes }) {
            val plan = if (note.channel == Channel.VIBRATION) vib else snd
            val real = (0 until plan.count).any { near(plan.lowHz(it), note.lowHz) && near(plan.highHz(it), note.highHz) }
            assertTrue(real, "a note must name a band that exists: $note")
        }
    }

    @Test
    fun theSampleTellsTheStoryOfADriftThatCrossesBothLines() {
        val s = SampleMachine.create(now).checks.map { it.status }
        assertEquals(CheckStatus.NORMAL, s.first())
        assertEquals(CheckStatus.CHANGED, s.last())
        assertTrue(CheckStatus.WATCH in s, "the middle of the history shows 'a little different': $s")
        // Once it drifts past the first line it never goes back to normal in the example.
        val firstWatch = s.indexOfFirst { it != CheckStatus.NORMAL }
        assertTrue(s.drop(firstWatch).none { it == CheckStatus.NORMAL }, s.toString())
    }

    @Test
    fun theNewestSampleCheckIsAlwaysAFewHoursOldBecauseItIsRebuiltEachTimeItIsOpened() {
        val first = SampleMachine.create(now)
        val later = SampleMachine.create(now + 20 * day)
        for ((machine, at) in listOf(first to now, later to now + 20 * day)) {
            val age = at - machine.checks.last().atEpochMs
            assertTrue(age in 2 * hour..4 * hour, "newest check was $age ms old")
        }
    }

    @Test
    fun theSampleHasANameInBothLanguages() {
        assertEquals(SampleMachine.NAME, SampleMachine.displayName(Language.EN))
        val hi = SampleMachine.displayName(Language.HI)
        assertTrue(hasDevanagari(hi), hi)
        assertNotEquals(SampleMachine.NAME, hi)
    }

    // ---- dates and the live hint ----

    @Test
    fun anOldCheckInHindiShowsItsDateInHindiNotEnglishMonthNames() {
        val text = Explainer.relativeTime(now - 40 * day, now, Language.HI, zone)
        assertTrue(hasDevanagari(text), text)
        assertFalse(text.any { it in 'A'..'Z' || it in 'a'..'z' }, "no Latin letters: $text")
    }

    @Test
    fun theLiveHintLineIsTheQualityGateLineSoThereIsNoSilentGap() {
        val line = LiveLevel.CLEAR_VIBRATION
        assertEquals(LiveLevel.vibration(VibrationPipeline.BASELINE_THRESHOLDS.minRms), line)
        assertTrue(LiveLevel.vibration(VibrationPipeline.PHONE_NOISE_FLOOR) < line, "an idle phone is below the line")
        assertTrue(LiveLevel.vibration(0.5) > line, "a running machine is above it")
    }

    // ---- what the words claim ----

    @Test
    fun theTextForAQuietRecordingAdmitsThatAVeryQuietMachineCanBeTooFaint() {
        val vibration = Explainer.problemText(ProblemCode.TOO_QUIET, Language.EN, Channel.VIBRATION)
        assertTrue(vibration.contains("faint"), vibration)
        assertTrue(vibration.contains("running"), "it must still ask whether the machine is running: $vibration")
        assertNotEquals(vibration, Explainer.problemText(ProblemCode.TOO_QUIET, Language.EN, Channel.SOUND))
        for (channel in listOf(Channel.VIBRATION, Channel.SOUND)) {
            assertTrue(hasDevanagari(Explainer.problemText(ProblemCode.TOO_QUIET, Language.HI, channel)))
        }
    }

    @Test
    fun theUnsteadyTextAsksForASteadyHoldWithoutClaimingToKnowTheCause() {
        val text = Explainer.problemText(ProblemCode.UNSTEADY, Language.EN, Channel.VIBRATION)
        assertTrue(text.contains("hold it steady"), text)
        assertFalse(text.contains("moved"), "the detector sees varying vibration, not the user's hand: $text")
    }

    @Test
    fun theHindiTextAvoidsWordsThatReadAsSomethingElse() {
        val all = buildList {
            for (s in CheckStatus.entries) {
                add(Explainer.statusLabel(s, Language.HI))
                add(Explainer.shortStatusLabel(s, Language.HI))
            }
            for (c in ProblemCode.entries) for (ch in listOf(null, Channel.VIBRATION, Channel.SOUND)) add(Explainer.problemText(c, Language.HI, ch))
            val record = CheckRecord(1L, CheckStatus.CHANGED, 1.4, notes = listOf(ChangeNote(Channel.VIBRATION, 40.0, 60.0, 9.0)))
            addAll(Explainer.explain(record, Language.HI).lines)
        }.joinToString("\n")
        // The stem, not the singular: the wrong word that was removed is the plural, which does not contain the singular. HindiCoverageTest walks every branch.
        assertFalse(all.contains("पंखुड"), "petals, not fan blades")
        assertFalse(all.contains("सिग्नल"), "reads as mobile-network signal in an offline app")
    }
}
