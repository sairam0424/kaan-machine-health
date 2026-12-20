package app.kaan.domain.narrator

import app.kaan.domain.Channel
import app.kaan.domain.ChangeNote
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceLevel
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuardedNarratorTest {
    private val flagged = CheckRecord(
        1L, CheckStatus.WATCH, 0.9, vibrationScore = 0.9, evidence = EvidenceLevel.LOW,
        notes = listOf(ChangeNote(Channel.VIBRATION, 19.6, 28.2, 9.4)),
    )
    private val normal = CheckRecord(1L, CheckStatus.NORMAL, 0.1)

    private val goodJson = """{"en":"Vibration at 20-28 Hz is 9 dB higher than this machine's normal. 1 check stands out.","hi":"कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। 1 जाँच अलग दिखी।"}"""

    private fun templateText(record: CheckRecord, lang: Language) = Explainer.explain(record, lang).lines.joinToString(" ")

    @Test
    fun theTemplateNarrationIsTheFixedExplanationInBothLanguages() {
        val n = TemplateNarrator.narrate(flagged)
        assertEquals(templateText(flagged, Language.EN), n.en)
        assertEquals(templateText(flagged, Language.HI), n.hi)
        assertEquals(NarrationSource.TEMPLATE, n.source)
        assertNull(n.fellBackBecause)
        assertEquals(n.hi, n.text(Language.HI))
        assertEquals(n.en, n.text(Language.EN))
    }

    @Test
    fun withoutAModelTheTemplateIsUsedAndTheReasonIsSaid() {
        val n = GuardedNarrator(null).narrate(flagged)
        assertEquals(NarrationSource.TEMPLATE, n.source)
        assertEquals("no-model", n.fellBackBecause)
        assertEquals(templateText(flagged, Language.EN), n.en)
    }

    @Test
    fun aNormalCheckNeverCallsTheModel() {
        var calls = 0
        val n = GuardedNarrator(TextModel { calls++; goodJson }).narrate(normal)
        assertEquals(0, calls)
        assertEquals(NarrationSource.TEMPLATE, n.source)
        assertNull(n.fellBackBecause)
    }

    @Test
    fun aFaithfulReplyIsShownAndTheModelWasGivenTheStudentPrompt() {
        var seen = ""
        val n = GuardedNarrator(TextModel { seen = it; goodJson }).narrate(flagged)
        assertEquals(NarrationSource.ON_DEVICE_MODEL, n.source)
        assertTrue(n.en.startsWith("Vibration at 20-28 Hz"))
        assertEquals(NarratorPrompt.student(NarratorInput.from(flagged)!!), seen)
    }

    @Test
    fun aReplyThatIsNotJsonFallsBack() {
        val n = GuardedNarrator(TextModel { "I think the machine is fine." }).narrate(flagged)
        assertEquals(NarrationSource.TEMPLATE, n.source)
        assertEquals("not-json", n.fellBackBecause)
    }

    @Test
    fun aReplyWithAChangedNumberFallsBackAndSaysWhich() {
        val bad = goodJson.replace("9 dB", "19 dB")
        val n = GuardedNarrator(TextModel { bad }).narrate(flagged)
        assertEquals(NarrationSource.TEMPLATE, n.source)
        assertTrue(n.fellBackBecause!!.startsWith("unfaithful:"), n.fellBackBecause)
        assertEquals(templateText(flagged, Language.HI), n.hi, "the user still gets the fixed Hindi text")
    }

    @Test
    fun aModelThatThrowsFallsBack() {
        val n = GuardedNarrator(TextModel { throw IllegalStateException("boom") }).narrate(flagged)
        assertEquals("model-error:IllegalStateException", n.fellBackBecause)
        assertEquals(NarrationSource.TEMPLATE, n.source)
    }

    @Test
    fun aNativeLibraryThatWillNotLoadOrAnOutOfMemoryAlsoFallsBack() {
        assertEquals("model-error:UnsatisfiedLinkError", GuardedNarrator(TextModel { throw UnsatisfiedLinkError("no lib") }).narrate(flagged).fellBackBecause)
        assertEquals("model-error:OutOfMemoryError", GuardedNarrator(TextModel { throw OutOfMemoryError() }).narrate(flagged).fellBackBecause)
    }

    @Test
    fun aVirtualMachineErrorThatIsNotMemoryIsNotSwallowed() {
        var thrown = false
        try {
            GuardedNarrator(TextModel { throw StackOverflowError() }).narrate(flagged)
        } catch (e: StackOverflowError) {
            thrown = true
        }
        assertTrue(thrown, "only the failures a missing or too-big model can cause are caught")
    }

    @Test
    fun theTemplateTextOfAFlaggedCheckPassesTheSameGateAModelHasToPass() {
        val input = NarratorInput.from(flagged)!!
        val report = Faithfulness.check(input, NarratorOutput(templateText(flagged, Language.EN), templateText(flagged, Language.HI)), Limits.NONE)
        assertTrue(report.ok, report.problems.toString())
        assertFalse(report.problems.any { it.startsWith("forbidden") })
    }
}
