package app.kaan.domain

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The shared health record leaves the app: it is pasted into a message and read without the screen around it.
 * So it must be in the app's language all the way (dates too) and carry the same "one odd check is not a
 * trend" caution as the result screen.
 */
class HealthRecordTextTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val example = SampleMachine.create(1_800_000_000_000L).copy(isSample = false)

    private fun lines(record: CheckRecord, lang: Language) = Explainer.reportLines(example, record, lang, zone)

    @Test
    fun aHindiRecordHasNoEnglishMonthNames() {
        val text = lines(example.checks.last(), Language.HI).joinToString("\n")
        val englishMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        assertTrue(englishMonths.none { text.contains(it) }, text)
        assertTrue(text.any { it in 'ऀ'..'ॿ' })
    }

    @Test
    fun anEnglishRecordKeepsEnglishMonthNames() {
        val text = lines(example.checks.last(), Language.EN).joinToString("\n")
        assertTrue(Regex("\\d{1,2} (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) \\d{4}").containsMatchIn(text), text)
    }

    @Test
    fun aRecordOfAChangeCarriesTheRepeatTheCheckCaution() {
        for (status in listOf(CheckStatus.WATCH, CheckStatus.CHANGED)) {
            for (lang in Language.entries) {
                val record = example.checks.last().copy(status = status)
                assertTrue(lines(record, lang).contains(Explainer.repeatAdvice(lang)), "$status $lang")
            }
        }
    }

    @Test
    fun aNormalRecordDoesNotCarryTheCaution() {
        val normal = example.checks.last().copy(status = CheckStatus.NORMAL, notes = emptyList())
        assertFalse(lines(normal, Language.EN).contains(Explainer.repeatAdvice(Language.EN)))
    }

    @Test
    fun theFooterStaysTheLastLineOfTheRecord() {
        for (lang in Language.entries) assertTrue(lines(example.checks.last(), lang).last() == Explainer.footer(lang))
    }
}
