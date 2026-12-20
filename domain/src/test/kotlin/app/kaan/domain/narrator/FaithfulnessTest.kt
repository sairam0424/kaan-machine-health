package app.kaan.domain.narrator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FaithfulnessTest {
    private val input = NarratorInput(
        status = "WATCH", evidence = "low", checksInARow = 1, flatChange = false,
        changes = listOf(
            NarratorChange("vibration", 20, 28, "higher", 9),
            NarratorChange("sound", 1000, 2000, "higher", 4),
        ),
    )

    private val goodEn = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. 1 check stands out, so repeat it before acting."
    private val goodHi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। 1 जाँच अलग दिखी, इसलिए काम करने से पहले दोबारा जाँचें।"
    private val good = NarratorOutput(goodEn, goodHi)

    private fun problems(o: NarratorOutput, limits: Limits = Limits.DEFAULT) = Faithfulness.check(input, o, limits).problems

    // ---- reading numbers ----

    @Test
    fun numbersAreReadFromRangesDecimalsAndDevanagariDigits() {
        assertEquals(listOf("20", "28", "9"), Faithfulness.numbersIn("Vibration at 20-28 Hz is 9 dB higher"))
        assertEquals(listOf("20", "28", "9"), Faithfulness.numbersIn("कंपन २०-२८ Hz पर ९ dB ज़्यादा"))
        assertEquals(listOf("3.5"), Faithfulness.numbersIn("about 3.5 dB"))
        assertEquals(emptyList(), Faithfulness.numbersIn("no figures here"))
    }

    // ---- the happy path ----

    @Test
    fun aTextThatCopiesTheNumbersAndStaysInTheRulesPasses() {
        assertTrue(Faithfulness.check(input, good).ok, problems(good).toString())
    }

    @Test
    fun devanagariDigitsOfTheSameNumbersAreAccepted() {
        val hi = "कंपन २०-२८ Hz पर इस मशीन की सामान्य स्थिति से ९ dB ज़्यादा है। १ जाँच अलग दिखी।"
        assertTrue(Faithfulness.check(input, NarratorOutput(goodEn, hi)).ok, problems(NarratorOutput(goodEn, hi)).toString())
    }

    // ---- numbers ----

    @Test
    fun aNumberThatIsNotInTheFindingsFails() {
        val en = "Vibration at 20-28 Hz is 9 dB higher than normal. Check again in 5 minutes."
        assertTrue(problems(NarratorOutput(en, goodHi)).any { it.startsWith("extra-number:en:5") })
    }

    @Test
    fun anAlteredNumberFailsBothAsExtraAndAsMissing() {
        val en = "Vibration at 20-28 Hz is 10 dB higher than this machine's normal. 1 check stands out."
        val p = problems(NarratorOutput(en, goodHi))
        assertTrue(p.any { it.startsWith("extra-number:en:10") }, p.toString())
        assertTrue(p.any { it.startsWith("missing-number:en:9") }, p.toString())
    }

    @Test
    fun theStrongestChangeMustBeStatedInBothLanguages() {
        val hi = "कंपन में बदलाव दिखा। 1 जाँच अलग दिखी।"
        val p = problems(NarratorOutput(goodEn, hi))
        assertTrue(p.any { it.startsWith("missing-number:hi") }, p.toString())
    }

    @Test
    fun theWeakerChangesMayBeLeftOut() {
        // The sound change (1000-2000 Hz, 4 dB) is not mentioned and that is fine.
        assertTrue(Faithfulness.check(input, good).ok)
    }

    @Test
    fun aWeakerChangeMayBeMentionedWithItsOwnNumbers() {
        val en = "$goodEn Sound at 1000-2000 Hz is 4 dB higher."
        assertTrue(Faithfulness.check(input, NarratorOutput(en, goodHi)).ok, problems(NarratorOutput(en, goodHi)).toString())
    }

    // ---- claims the app must never make ----

    @Test
    fun englishTextThatNamesAFaultOrPromisesSafetyFails() {
        for (phrase in listOf("fault", "failure", "will fail", "broken", "damaged", "cause is", "defect", "malfunction", "no need to worry", "safe to run")) {
            val en = "$goodEn This shows a $phrase."
            assertTrue(problems(NarratorOutput(en, goodHi)).any { it.startsWith("forbidden:en") }, "'$phrase' must be refused")
        }
    }

    @Test
    fun englishTextThatSoundsLikeAProbabilityFails() {
        for (phrase in listOf("probably", "probability", "most likely", "a high chance", "95%", "percent")) {
            val en = "$goodEn It is $phrase."
            assertTrue(problems(NarratorOutput(en, goodHi)).any { it.startsWith("forbidden:en") }, "'$phrase' must be refused")
        }
    }

    @Test
    fun hindiTextThatNamesAFaultOrSoundsLikeAProbabilityFails() {
        for (word in listOf("खराब", "खराबी", "टूट", "दोष", "विफल", "फेल", "संभावना", "प्रतिशत", "%")) {
            val hi = "$goodHi $word"
            assertTrue(problems(NarratorOutput(goodEn, hi)).any { it.startsWith("forbidden:hi") }, "'$word' must be refused")
        }
    }

    // ---- shape ----

    @Test
    fun theEnglishMustBeEnglishAndTheHindiMustBeHindi() {
        assertTrue(problems(NarratorOutput("$goodEn कंपन", goodHi)).contains("language:en-has-devanagari"))
        assertTrue(problems(NarratorOutput(goodEn, goodEn)).contains("language:hi-has-no-devanagari"))
    }

    @Test
    fun blankOrTooLongTextFails() {
        assertTrue(problems(NarratorOutput("  ", goodHi)).contains("empty:en"))
        assertTrue(problems(NarratorOutput(goodEn, "")).contains("empty:hi"))
        assertTrue(problems(NarratorOutput(goodEn + " x".repeat(300), goodHi)).contains("length:en"))
        assertTrue(problems(NarratorOutput(goodEn, goodHi + "।".repeat(700))).contains("length:hi"))
        assertTrue(Faithfulness.check(input, NarratorOutput(goodEn + " x".repeat(300), goodHi), Limits.NONE).problems.none { it.startsWith("length") })
    }

    @Test
    fun theLengthLimitsAreInclusiveSoTextOfExactlyTheLimitPasses() {
        val limits = Limits.DEFAULT
        val en = goodEn + "x".repeat(limits.maxEnChars - goodEn.length)
        val hi = goodHi + "।".repeat(limits.maxHiChars - goodHi.length)
        assertEquals(limits.maxEnChars, en.length)
        assertEquals(limits.maxHiChars, hi.length)
        assertTrue(problems(NarratorOutput(en, goodHi)).none { it.startsWith("length") }, "exactly the English limit passes")
        assertTrue(problems(NarratorOutput(goodEn, hi)).none { it.startsWith("length") }, "exactly the Hindi limit passes")
        assertTrue(problems(NarratorOutput(en + "x", goodHi)).contains("length:en"), "one character over fails")
        assertTrue(problems(NarratorOutput(goodEn, hi + "।")).contains("length:hi"), "one character over fails")
    }

    @Test
    fun theDirectionOfTheChangesMayNotBeContradicted() {
        val allHigher = input.copy(changes = input.changes.map { it.copy(direction = "higher") })
        val lowerText = NarratorOutput("Vibration at 20-28 Hz is 9 dB lower than normal. 1 check stands out.", goodHi)
        assertTrue(Faithfulness.check(allHigher, lowerText).problems.contains("direction:en"))
        val mixed = input.copy(changes = listOf(input.changes[0], input.changes[1].copy(direction = "lower")))
        assertFalse(Faithfulness.check(mixed, lowerText).problems.contains("direction:en"), "mixed directions are not checked")
    }
}
