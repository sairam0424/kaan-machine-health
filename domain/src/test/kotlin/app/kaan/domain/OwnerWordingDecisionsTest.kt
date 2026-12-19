package app.kaan.domain

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The owner's wording decisions of 20 Dec 2026, pinned so a later merge cannot undo them quietly:
 * - "normal", never "healthy": Kaan only knows a machine is in its usual state, not that it is fine;
 * - the lost-signal words are "No signal" and "No machine signal found" (Hindi: "संकेत नहीं", "मशीन का संकेत नहीं मिला");
 * - "clearly different" in Hindi is "साफ़ अलग" until a native speaker has read the alternative;
 * - the result card says each word once.
 */
class OwnerWordingDecisionsTest {

    private val zone = ZoneId.of("Asia/Kolkata")

    @Test
    fun theLostSignalWordsAreMainsNotFeltIsNotUsed() {
        assertEquals("No machine signal found", Explainer.statusLabel(CheckStatus.SIGNAL_LOST, Language.EN))
        assertEquals("No signal", Explainer.shortStatusLabel(CheckStatus.SIGNAL_LOST, Language.EN))
        assertEquals("मशीन का संकेत नहीं मिला", Explainer.statusLabel(CheckStatus.SIGNAL_LOST, Language.HI))
        assertEquals("संकेत नहीं", Explainer.shortStatusLabel(CheckStatus.SIGNAL_LOST, Language.HI))
    }

    @Test
    fun clearlyDifferentInHindiIsSaafAlag() {
        assertEquals("सामान्य से साफ़ अलग", Explainer.statusLabel(CheckStatus.CHANGED, Language.HI))
        assertEquals("साफ़ अलग", Explainer.shortStatusLabel(CheckStatus.CHANGED, Language.HI))
    }

    @Test
    fun noUserFacingExplainerTextCallsAMachineOrACheckHealthy() {
        val example = SampleMachine.create(1_800_000_000_000L)
        val texts = buildList {
            for (lang in Language.entries) {
                for (status in CheckStatus.entries) {
                    add(Explainer.statusLabel(status, lang))
                    add(Explainer.shortStatusLabel(status, lang))
                    add(Explainer.heroWord(status, lang))
                    Explainer.statusQualifier(status, lang)?.let { add(it) }
                    add(Explainer.explain(CheckRecord(1L, status, 1.4, notes = listOf(ChangeNote(Channel.VIBRATION, 20.0, 30.0, 9.0))), lang).lines.joinToString(" "))
                }
                for (code in ProblemCode.entries) for (channel in listOf(null, Channel.VIBRATION, Channel.SOUND)) add(Explainer.problemText(code, lang, channel))
                add(Explainer.repeatAdvice(lang))
                add(Explainer.footer(lang))
                add(Explainer.reportLines(example.copy(isSample = false), example.checks.last(), lang, zone).joinToString(" "))
            }
        }
        val banned = listOf("healthy", "Healthy", "health record", "ठीक-ठाक", "स्वास्थ्य")
        for (text in texts) for (word in banned) assertFalse(text.contains(word), "'$word' in: $text")
    }

    @Test
    fun theSharedRecordIsACheckRecordNotAHealthRecord() {
        val example = SampleMachine.create(1_800_000_000_000L).copy(isSample = false)
        assertTrue(Explainer.reportLines(example, example.checks.last(), Language.EN, zone).first().startsWith("Machine check record:"))
    }

    @Test
    fun aChangeIsOneBigWordPlusWhatItIsDifferentFromSoNoWordIsRepeated() {
        for (lang in Language.entries) {
            for (status in listOf(CheckStatus.WATCH, CheckStatus.CHANGED)) {
                val word = Explainer.heroWord(status, lang)
                val qualifier = assertNotNull(Explainer.statusQualifier(status, lang))
                assertFalse(qualifier.contains(word, ignoreCase = true), "'$word' is repeated in '$qualifier'")
                assertEquals(Explainer.shortStatusLabel(status, lang), word)
            }
        }
        assertEquals("Clearly different", Explainer.heroWord(CheckStatus.CHANGED, Language.EN))
        assertEquals("from this machine's normal", Explainer.statusQualifier(CheckStatus.CHANGED, Language.EN))
    }

    @Test
    fun aNormalResultKeepsForThisMachineInTheBigWordAndNeedsNoQualifier() {
        assertEquals("Normal for this machine", Explainer.heroWord(CheckStatus.NORMAL, Language.EN))
        assertEquals("इस मशीन के लिए सामान्य", Explainer.heroWord(CheckStatus.NORMAL, Language.HI))
        assertNull(Explainer.statusQualifier(CheckStatus.NORMAL, Language.EN))
        assertEquals("No machine signal found", Explainer.heroWord(CheckStatus.SIGNAL_LOST, Language.EN))
        assertNull(Explainer.statusQualifier(CheckStatus.SIGNAL_LOST, Language.HI))
    }
}
