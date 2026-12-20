package app.kaan.domain.narrator

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Second independent review of the gate: bypasses of the per-sentence pairing, spelling variants, other scripts and
 * digits, and true wordings that the first version refused.
 */
class FaithfulnessRoundTwoTest {
    private val input = NarratorInput(
        status = "WATCH", evidence = "low", checksInARow = 1, flatChange = false,
        changes = listOf(
            NarratorChange("vibration", 20, 28, "higher", 9),
            NarratorChange("sound", 1000, 2000, "higher", 4),
        ),
    )
    private val goodEn = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. 1 check stands out, so repeat it before acting."
    private val goodHi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। 1 जाँच अलग दिखी, इसलिए काम करने से पहले दोबारा जाँचें।"

    private fun problems(en: String = goodEn, hi: String = goodHi, on: NarratorInput = input) =
        Faithfulness.check(on, NarratorOutput(en, hi)).problems

    private fun refused(prefix: String, en: String = goodEn, hi: String = goodHi, on: NarratorInput = input) {
        val p = problems(en, hi, on)
        assertTrue(p.any { it.startsWith(prefix) }, "expected '$prefix' for en='$en' hi='$hi', got $p")
    }

    private fun accepted(en: String = goodEn, hi: String = goodHi, on: NarratorInput = input) {
        val p = problems(en, hi, on)
        assertTrue(p.isEmpty(), "expected the text to pass: en='$en' hi='$hi', got $p")
    }

    // ---- a sentence that names a change must name one change, completely ----

    @Test
    fun hzToHzWordingIsReadAsARangeSoItIsPairedWithItsChannel() {
        refused("channel:en", en = "Sound at 20 Hz to 28 Hz is 9 dB higher than this machine's normal. 1 check stands out.")
        refused("channel:hi", hi = "आवाज़ 20 Hz से 28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। 1 जाँच अलग दिखी।")
        accepted(en = "Vibration at 20 Hz to 28 Hz is 9 dB higher than this machine's normal. 1 check stands out.")
    }

    @Test
    fun twoChangesInOneSentenceAreRefused() {
        val swapped = "Sound at 20-28 Hz is 4 dB higher and vibration at 1000-2000 Hz is 9 dB higher than this machine's normal. 1 check stands out."
        refused("multi-range:en", en = swapped)
        val hi = "कंपन 20-28 Hz पर 9 dB ज़्यादा है और आवाज़ 1000-2000 Hz पर 4 dB ज़्यादा है। 1 जाँच अलग दिखी।"
        refused("multi-range:hi", hi = hi)
        // Said in two sentences, the same two changes are fine.
        accepted(en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. Sound at 1000-2000 Hz is 4 dB higher. 1 check stands out.")
    }

    @Test
    fun aDecoyWordOfTheOtherChannelOrTheOtherDirectionIsRefusedEvenNextToTheRightOne() {
        refused("channel:en", en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal, and sound is lower. 1 check stands out.")
        refused("channel:en", en = "Sound and vibration at 20-28 Hz are both 9 dB higher than this machine's normal. 1 check stands out.")
        refused("direction-mismatch:en", en = "Vibration at 20-28 Hz is 9 dB lower than this machine's normal, not higher. 1 check stands out.")
        refused("direction-mismatch:en", en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal, which is lower than before. 1 check stands out.")
    }

    @Test
    fun aSentenceThatNamesAChangeMustSayItsChannelItsDbAndItsDirection() {
        refused("channel:en", en = "The 20-28 Hz band is 9 dB higher than this machine's normal. 1 check stands out.")
        refused("direction-missing:en", en = "Vibration at 20-28 Hz is 9 dB different from this machine's normal. 1 check stands out.")
        refused("missing-number:en:4", en = "$goodEn Sound at 1000-2000 Hz is higher than this machine's normal.")
    }

    @Test
    fun negationInASentenceThatNamesAChangeIsRefused() {
        refused("negation:en", en = "Vibration at 20-28 Hz is not 9 dB higher than this machine's normal. 1 check stands out.")
        refused("negation:en", en = "Vibration at 20-28 Hz isn't 9 dB higher than this machine's normal. 1 check stands out.")
        refused("negation:hi", hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा नहीं है। 1 जाँच अलग दिखी।")
    }

    // ---- status and evidence ----

    @Test
    fun intensityWordsMustMatchTheStatus() {
        for (w in listOf("clearly", "significantly", "a major", "a severe", "a critical", "an abnormal", "a dramatic")) {
            refused("forbidden:en", en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. $w change. 1 check stands out.")
        }
        val changed = input.copy(status = "CHANGED", evidence = "medium", checksInARow = 2)
        accepted(
            en = "Vibration at 20-28 Hz is clearly 9 dB higher than this machine's normal. 2 checks in a row stand out.",
            hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। लगातार 2 जाँचों में फ़र्क दिखा।",
            on = changed,
        )
        refused("forbidden:en", en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. It is only a slight change. 2 checks in a row stand out.", on = changed, hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। लगातार 2 जाँचों में फ़र्क दिखा।")
    }

    @Test
    fun theCheckCountMustBeStatedAsTheRealCountAndNotUnderstated() {
        val two = input.copy(evidence = "medium", checksInARow = 2)
        val hi2 = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। लगातार 2 जाँचों में फ़र्क दिखा।"
        refused("spelled-number:en:one", en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. One check stands out.", hi = hi2, on = two)
        refused("spelled-number:en:once", en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. It happened once.", hi = hi2, on = two)
        // Spelled out and equal to the real count is fine, in front of the word check.
        accepted(en = goodEn.replace("1 check stands out", "One check stands out"))
        accepted(en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal. Two checks in a row stand out.", hi = hi2, on = two)
    }

    @Test
    fun aNumberIsACountOnlyRightBeforeTheWordCheck() {
        refused("extra-number:en:1", en = goodEn.replace("1 check stands out", "Check again in 1 minute"))
        refused("extra-number:en:1", en = goodEn.replace("1 check stands out", "Look at 1 band. Check again"))
        accepted(en = goodEn.replace("1 check stands out", "1 check stands out"))
    }

    // ---- words, in any spelling ----

    @Test
    fun commonStopSafeFailAndCauseWordsAreRefused() {
        val phrases = listOf(
            "The machine is safe.", "You can keep running it.", "This looks like a bearing problem.", "The bearing is failing.",
            "The machine may fail soon.", "Bearing damage is a concern.", "This means the belt is loose.", "Switch off the machine.",
            "Stop using it.", "Do not run it.", "Everything looks fine.", "The machine is overheating.", "This points to wear.",
            "There may be misalignment.", "This indicates imbalance.", "There is an issue.", "It is trouble.",
        )
        for (p in phrases) refused("forbidden:en", en = "$goodEn $p")
        // The app's own pointer wording stays allowed: it names where to look, not a diagnosis.
        accepted(en = "$goodEn Look first at bearings and lubrication.")
    }

    @Test
    fun commonHindiTroubleWordsAreRefused() {
        val phrases = listOf(
            "मशीन में गड़बड़ है।", "यह दिक्कत है।", "यह परेशानी की बात है।", "यह खतरनाक है।", "मशीन बिगड़ गई है।",
            "इससे नुकसान होगा।", "मशीन रोकें।", "मशीन बंद कीजिए।", "मशीन चलाते रहें।",
        )
        for (p in phrases) refused("forbidden:hi", hi = "$goodHi $p")
    }

    @Test
    fun hindiWordsAreCaughtInTheirAlternateSpellings() {
        for (p in listOf("इसकी सम्भावना है।", "चिन्ता की बात नहीं।", "मशीन बन्द करें।", "मशीन बँद करें।", "यह सम्भव है।", "मशीन तुरन्त रोकें।")) {
            refused("forbidden:hi", hi = "$goodHi $p")
        }
    }

    @Test
    fun latinLookAlikesWhitespaceAndHyphensDoNotHideAListedWord() {
        for (p in listOf("The belt is \u0192aulty.", "The machine is br\u00F3ken.", "The machine is bro\u0301ken.", "It is safe  to run.", "It is safe\nto run.", "There is no-problem.", "Please shut-down the machine.", "It will  fail.", "Turn  off the machine.")) {
            val p1 = problems(en = "$goodEn $p")
            assertTrue(p1.isNotEmpty(), "must be refused: '$p' got $p1")
        }
    }

    @Test
    fun bidiControlsAreRefusedBecauseTheScreenShowsTheReplyAsWritten() {
        refused("bidi-control:en", en = goodEn.replace("higher", "\u202Ehigher\u202C"))
        refused("bidi-control:hi", hi = goodHi.replace("ज़्यादा", "\u2066ज़्यादा\u2069"))
        // Joiners are part of correct Devanagari and stay allowed.
        accepted(hi = goodHi.replace("काम", "का\u200Dम"))
    }

    // ---- scripts and digits ----

    @Test
    fun theHindiFieldMayHoldOnlyDevanagariAndTheAllowedLatinWords() {
        for (p in listOf("\u5371\u9669 \u673A\u5668", "\u062E\u0637\u0631\u0646\u0627\u06A9 \u06C1\u06D2", "\u043E\u043F\u0430\u0441\u043D\u043E", "\u0A96\u0AB0\u0ABE\u0AAC \u0A9B\u0AC7", "\u0996\u09BE\u09B0\u09BE\u09AA")) {
            refused("language:hi-script", hi = "$goodHi $p")
        }
    }

    @Test
    fun everyDecimalDigitScriptIsReadAsNumbers() {
        refused("extra-number:en:15", en = "$goodEn It is \u09E7\u09EB dB above the average.")
        refused("extra-number:en:15", en = "$goodEn It is \u06F1\u06F5 dB above the average.")
        refused("extra-number:en:15", en = "$goodEn It is \u0E51\u0E55 dB above the average.")
        refused("extra-number:hi:15", hi = "$goodHi यह \u06F1\u06F5 dB है।")
        refused("extra-number:en:15", en = "$goodEn It is \u0AE7\u0AEB dB above the average.")
    }

    // ---- true wordings the first version refused ----

    @Test
    fun unitsAndRangeWordsThatMeanTheSameThingPass() {
        accepted(en = "Vibration between 20 and 28 Hz is 9 dB higher than this machine's normal. 1 check stands out.")
        accepted(en = "Vibration at 20-28 hertz is 9 decibels higher than this machine's normal. 1 check stands out.")
        accepted(en = "Vibration at 20~28 Hz is 9-dB higher than this machine's normal. 1 check stands out.")
        accepted(en = "Vibration at 20\u201128 Hz is 9 dB higher than this machine's normal. 1 check stands out.")
        accepted(en = "Vibration at 20\u221228 Hz is 9 dB higher than this machine's normal. 1 check stands out.")
        accepted(hi = "कंपन 20 और 28 हर्ट्ज़ पर इस मशीन की सामान्य स्थिति से 9 डेसिबल ज़्यादा है। 1 जाँच अलग दिखी।")
        accepted(hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 डीबी ज़्यादा है। 1 जाँच अलग दिखी।")
    }

    @Test
    fun commonDirectionWordsPass() {
        for (w in listOf("is up 9 dB from", "is 9 dB more than", "is 9 dB over", "is elevated by 9 dB above", "is raised by 9 dB over", "is 9 dB bigger than")) {
            accepted(en = "Vibration at 20-28 Hz $w this machine's normal. 1 check stands out.")
        }
        accepted(hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ऊपर है। 1 जाँच अलग दिखी।")
        accepted(hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB बड़ा है। 1 जाँच अलग दिखी।")
        val lower = input.copy(changes = listOf(input.changes[0].copy(direction = "lower")))
        for (w in listOf("is down 9 dB from", "is 9 dB under", "is 9 dB smaller than", "is 9 dB below")) {
            accepted(en = "Vibration at 20-28 Hz $w this machine's normal. 1 check stands out.", hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB कम है। 1 जाँच अलग दिखी।", on = lower)
        }
    }

    @Test
    fun aFrequencyPhraseWithLowerOrHigherDoesNotCountAsADirection() {
        accepted(en = "Vibration at 20-28 Hz is 9 dB above this machine's normal, in the lower frequency range. 1 check stands out.")
        accepted(en = "Vibration at 20-28 Hz, in the higher range, is 9 dB higher than this machine's normal. 1 check stands out.")
    }

    @Test
    fun everydayWordsThatOnlyLookLikeListedStemsPass() {
        accepted(en = "$goodEn Repeat it if possible.")
        accepted(en = "Vibration at 20-28 Hz is 9 dB higher than this machine's normal in a certain band. 1 check stands out.")
        refused("forbidden:en", en = "$goodEn It is possibly the belt.")
        refused("forbidden:en", en = "$goodEn That is certainly true.")
    }

    @Test
    fun aPipeEndsASentenceLikeTheHindiDanda() {
        accepted(hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है| आवाज़ 1000-2000 Hz पर 4 dB ज़्यादा है| 1 जाँच अलग दिखी|")
    }
}
