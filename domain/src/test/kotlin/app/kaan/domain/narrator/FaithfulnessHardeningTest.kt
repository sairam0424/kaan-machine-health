package app.kaan.domain.narrator

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Each test is a way a small model could slip past a weaker gate, found by an independent review of the first version:
 * numbers read as an unlabelled bag, Hindi spelled with a nukta, English words hidden in the Hindi field, directions and
 * channels swapped between changes, causes and reassurance outside the first word lists.
 */
class FaithfulnessHardeningTest {
    private val input = NarratorInput(
        status = "WATCH", evidence = "low", checksInARow = 1, flatChange = false,
        changes = listOf(
            NarratorChange("vibration", 20, 28, "higher", 9),
            NarratorChange("sound", 1000, 2000, "higher", 4),
        ),
    )
    private val goodEn = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. 1 check stands out, so repeat it before acting."
    private val goodHi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। 1 जाँच अलग दिखी, इसलिए काम करने से पहले दोबारा जाँचें।"

    private fun problems(en: String = goodEn, hi: String = goodHi, on: NarratorInput = input): List<String> =
        Faithfulness.check(on, NarratorOutput(en, hi)).problems

    private fun assertRefused(prefix: String, en: String = goodEn, hi: String = goodHi, on: NarratorInput = input) {
        val p = problems(en, hi, on)
        assertTrue(p.any { it.startsWith(prefix) }, "expected a problem starting with '$prefix', got $p")
    }

    private fun assertAccepted(en: String = goodEn, hi: String = goodHi, on: NarratorInput = input) {
        val p = problems(en, hi, on)
        assertTrue(p.isEmpty(), "expected the text to pass, got $p")
    }

    // ---- numbers must be tied to their units and to the change they belong to ----

    @Test
    fun aRangeAndDbThatAreAllowedNumbersButNotTogetherAreRefused() {
        val en = "Vibration at 9-28 Hz is 20 dB higher than this machine's normal. 1 check stands out."
        val hi = "कंपन 9-28 Hz पर इस मशीन की सामान्य स्थिति से 20 dB ज़्यादा है। 1 जाँच अलग दिखी।"
        assertRefused("extra-number:en:9-28", en = en)
        assertRefused("extra-number:hi:9-28", hi = hi)
        assertRefused("extra-number:en:20", en = en)
    }

    @Test
    fun theDbOfOneChangeAndTheChannelOfAnotherAreRefused() {
        val en = "Sound at 20-28 Hz is 4 dB higher than this machine's normal. Vibration at 1000-2000 Hz is 9 dB higher. 1 check stands out."
        assertRefused("number-mismatch:en:4", en = en)
        assertRefused("channel:en", en = en)
        val hi = "आवाज़ 20-28 Hz पर इस मशीन की सामान्य स्थिति से 4 dB ज़्यादा है। कंपन 1000-2000 Hz पर 9 dB ज़्यादा है। 1 जाँच अलग दिखी।"
        assertRefused("channel:hi", hi = hi)
    }

    @Test
    fun theStrongestChangesDbMustBeStatedEvenWhenItEqualsAnotherAllowedNumber() {
        val twoDb = NarratorInput("WATCH", "medium", 2, false, listOf(NarratorChange("vibration", 20, 28, "higher", 2)))
        val en = "Vibration at 20-28 Hz is higher than this machine's normal. 2 checks in a row stand out."
        val hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से ज़्यादा है। लगातार 2 जाँचों में फ़र्क दिखा।"
        assertRefused("missing-number:en:2", en = en, hi = hi, on = twoDb)
        assertRefused("missing-number:hi:2", en = en, hi = hi, on = twoDb)
    }

    @Test
    fun aBareNumberIsAllowedOnlyAsTheCheckCountNextToTheWordCheck() {
        assertRefused("extra-number:en:2", en = goodEn.replace("1 check stands out", "2 checks in a row stand out"))
        assertRefused("extra-number:en:1", en = goodEn.replace("1 check stands out", "Look at 1 band"))
        assertAccepted(en = goodEn.replace("1 check stands out", "1 check stands out"))
        assertAccepted(hi = goodHi.replace("1 जाँच अलग दिखी", "लगातार 1 जाँचों में फ़र्क दिखा"))
    }

    @Test
    fun spelledOutAndLookAlikeNumbersAreRefused() {
        assertRefused("spelled-number:en:two", en = goodEn.replace("1 check stands out", "Two checks stand out"))
        assertRefused("spelled-number:en:twice", en = "$goodEn It is twice as loud.")
        assertRefused("extra-number:en:2", en = "$goodEn Note \u00B2")
        // Full-width digits are folded to ordinary digits first, so a correct number written that way still passes.
        assertAccepted(en = goodEn.replace("9 dB", "\uFF19 dB"))
    }

    // ---- sensible rewordings of the right numbers still pass ----

    @Test
    fun rewordingsThatKeepTheSameNumbersPass() {
        assertAccepted(en = goodEn.replace("20-28 Hz", "20 to 28 Hz"))
        assertAccepted(en = goodEn.replace("20-28 Hz", "20\u201328 Hz"))
        assertAccepted(en = goodEn.replace("20-28 Hz", "20-28Hz"))
        assertAccepted(en = goodEn.replace("9 dB", "9.0 dB").replace("20-28 Hz", "20.0-28.0 Hz"))
        assertAccepted(hi = goodHi.replace("20-28 Hz", "20 से 28 Hz"))
        assertAccepted(en = "$goodEn Sound at 1,000-2,000 Hz is 4 dB higher.")
        assertAccepted(en = "$goodEn Sound at 1-2 kHz is 4 dB higher.")
        assertAccepted(en = "Vibration at 20-28 Hz, a lower frequency range, is 9 dB higher than this machine's normal. 1 check stands out.")
    }

    // ---- direction and channel are tied to the change in the same sentence ----

    @Test
    fun theDirectionWordInTheSentenceMustMatchTheChangeInBothLanguages() {
        assertRefused("direction-mismatch:en", en = goodEn.replace("higher", "below"))
        assertRefused("direction-mismatch:en", en = goodEn.replace("higher", "quieter"))
        assertRefused("direction-mismatch:hi", hi = goodHi.replace("ज़्यादा", "कम"))
        assertRefused("direction-mismatch:hi", hi = goodHi.replace("ज़्यादा", "घट गया"))
    }

    @Test
    fun aMixedDirectionTextIsCheckedChangeByChange() {
        val mixed = input.copy(changes = listOf(input.changes[0], input.changes[1].copy(direction = "lower")))
        val wrong = "Vibration at 20-28 Hz is 9 dB lower than normal. Sound at 1000-2000 Hz is 4 dB higher. 1 check stands out."
        assertRefused("direction-mismatch:en", en = wrong, on = mixed)
        val right = "Vibration at 20-28 Hz is 9 dB higher than normal. Sound at 1000-2000 Hz is 4 dB lower. 1 check stands out."
        assertAccepted(en = right, on = mixed)
    }

    @Test
    fun theStrongestChangeNeedsItsRangeItsDbAndItsDirectionInOneSentence() {
        assertRefused("strongest-unstated:en", en = "Vibration at 20-28 Hz changed. It is 9 dB higher than this machine's normal. 1 check stands out.")
        assertRefused("strongest-unstated:en", en = "Vibration at 20-28 Hz is 9 dB different from this machine's normal. 1 check stands out.")
        assertRefused("strongest-unstated:hi", hi = "कंपन 20-28 Hz पर बदलाव दिखा। यह 9 dB ज़्यादा है। 1 जाँच अलग दिखी।")
    }

    // ---- words the model must not use, in any spelling ----

    @Test
    fun hindiFaultWordsAreCaughtInEveryUnicodeSpellingOfTheNukta() {
        val spellings = listOf(
            "\u0916\u093C\u0930\u093E\u092C", // ख + nukta + राब
            "\u0959\u0930\u093E\u092C", // precomposed ख़
            "\u0916\u093C\u0930\u093E\u092C\u0940",
            "\u092B\u093C\u0947\u0932", // फ़ेल
            "\u0935\u093F\u092B\u093C\u0932", // विफ़ल
        )
        for (word in spellings) assertRefused("forbidden:hi", hi = "$goodHi मशीन $word है।")
    }

    @Test
    fun invisibleCharactersAndLookAlikeLettersDoNotHideAForbiddenWord() {
        assertRefused("forbidden:en:broken", en = "$goodEn The machine is bro\u200Bken.")
        assertRefused("forbidden:en:broken", en = "$goodEn The machine is bro\u00ADken.")
        assertRefused("language:en-script", en = "$goodEn The machine is br\u043Eken.")
    }

    @Test
    fun englishWordsInsideTheHindiFieldAreRefused() {
        val hi = "Vibration at 20-28 Hz is 9 dB higher. The machine is broken and will fail soon, so stop it now। 1 check stands out।"
        assertRefused("language:hi-latin", hi = hi)
        assertRefused("forbidden:hi:broken", hi = hi)
        assertAccepted(hi = "$goodHi Kaan ने यह लिखा।")
    }

    @Test
    fun causesStopAdviceAndReassuranceAreRefusedInEnglish() {
        val phrases = listOf(
            "This is caused by a loose belt.", "The reason is the load.", "It is due to the belt.", "The bearing is worn.",
            "Stop the machine now.", "Shut down the machine.", "The machine is healthy.", "There is no problem.",
            "Nothing is wrong.", "Nothing to worry about.", "This is urgent.", "It is dangerous.", "It is unsafe.",
            "There is a leak.", "Replace the belt.", "Repair it soon.", "This may be a serious issue.",
            "Maybe the load changed.", "Perhaps the belt slipped.", "It is possibly the belt.", "The risk is low.",
            "The likelihood is small.", "It is definitely a change.", "This is certain.", "That is confirmed.",
        )
        for (p in phrases) assertRefused("forbidden:en", en = "$goodEn $p")
    }

    @Test
    fun causesStopAdviceAndReassuranceAreRefusedInHindi() {
        val phrases = listOf(
            "यह ढीली बेल्ट की वजह से है।", "इसका कारण बेयरिंग है।", "मशीन तुरंत बंद करें।", "कोई समस्या नहीं है।",
            "चिंता की कोई बात नहीं।", "शायद लोड बदला है।", "यह खतरा है।", "मशीन सुरक्षित है।", "इसकी पुष्टि हो चुकी है।",
            "मरम्मत करें।", "यह संभव है कि बेल्ट फिसली।", "इसकी गारंटी है।", "यह निश्चित है।",
        )
        for (p in phrases) assertRefused("forbidden:hi", hi = "$goodHi $p")
    }

    @Test
    fun strengthWordsMustMatchTheEvidenceLevel() {
        assertRefused("strength:en", en = "$goodEn The evidence is strong.")
        assertRefused("strength:hi", hi = "$goodHi प्रमाण मज़बूत है।")
        val strong = input.copy(evidence = "strong", checksInARow = 2)
        val en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. 2 checks in a row stand out. The evidence is strong."
        val hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। लगातार 2 जाँचों में फ़र्क दिखा। प्रमाण मज़बूत है।"
        assertAccepted(en = en, hi = hi, on = strong)
    }
    @Test
    fun aLoneFrequencyMustBeAnEndOfAListedRange() {
        assertRefused("extra-number:en:24", en = "$goodEn Look near 24 Hz.")
        assertRefused("extra-number:hi:24", hi = "$goodHi 24 Hz के पास देखें।")
        assertAccepted(en = "$goodEn Look near 28 Hz.")
    }

    @Test
    fun aForbiddenWordIsMatchedAtTheStartOfAWordNotInsideAnother() {
        // "default" contains "fault" and "because" contains "caus": neither is a claim about the machine.
        assertAccepted(en = "$goodEn The phone was reset to default settings because it was held differently.")
        assertRefused("forbidden:en:fault", en = "$goodEn There is a fault.")
        assertRefused("forbidden:en:caus", en = "$goodEn That caused it.")
    }
}
