package app.kaan.domain.narrator

import kotlin.test.Test
import kotlin.test.assertTrue

/** Third independent review of the gate: the informal Hindi negation, the open list of spelled numbers, the microphone word, supplementary characters and oversize text. */
class FaithfulnessRoundThreeTest {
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

    @Test
    fun theInformalHindiNegationWithoutTheAnusvaraIsRefusedToo() {
        refused("negation:hi", hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा नही है। 1 जाँच अलग दिखी।")
        refused("negation:hi", hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा नहि है। 1 जाँच अलग दिखी।")
        refused("negation:hi", hi = "कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा मत है। 1 जाँच अलग दिखी।")
        refused("forbidden:hi", hi = "$goodHi मशीन ठीक नही है।")
        // "same" and "machine" contain the letters न and ना inside words: they are not negations.
        accepted()
    }

    @Test
    fun everyNumberWordTheFindingsDoNotContainIsRefused() {
        for (w in listOf("zero", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "seventy", "eighty", "ninety")) {
            refused("spelled-number:en:$w", en = "$goodEn It is about $w dB off.")
        }
        refused("spelled-number:en:one", en = "Vibration at 20-28 Hz is one dB higher than this machine's normal. 1 check stands out.")
    }

    @Test
    fun theMicrophoneWordIsASoundWordInHindiToo() {
        val soundOnly = input.copy(changes = listOf(NarratorChange("sound", 1000, 2000, "higher", 4)))
        accepted(
            en = "Microphone sound at 1000-2000 Hz is 4 dB higher than this machine's normal. 1 check stands out.",
            hi = "माइक्रोफ़ोन की आवाज़ 1000-2000 Hz पर इस मशीन की सामान्य स्थिति से 4 dB ज़्यादा है। 1 जाँच अलग दिखी।",
            on = soundOnly,
        )
        // The microphone belongs to sound: naming it in a vibration sentence is the other channel's word.
        refused("channel:hi", hi = "माइक्रोफ़ोन में कंपन 20-28 Hz पर इस मशीन की सामान्य स्थिति से 9 dB ज़्यादा है। 1 जाँच अलग दिखी।")
    }

    @Test
    fun invisibleCharactersOutsideTheBasicPlaneDoNotHideAWord() {
        val tag = String(Character.toChars(0xE0041)) // a Unicode tag character, category Cf
        refused("forbidden:en:broken", en = "$goodEn The machine is bro${tag}ken.")
        val supplementaryDigit = String(Character.toChars(0x1D7D9)) // MATHEMATICAL BOLD DIGIT ONE, NFKC gives 1
        refused("extra-number:en:1", en = goodEn.replace("1 check stands out", "Look at $supplementaryDigit band"))
    }

    @Test
    fun aHugeReplyIsRefusedBySizeBeforeAnythingElseIsComputed() {
        val huge = "9" + " ".repeat(40_000) + "dB"
        val p = problems(en = huge)
        assertTrue(p == listOf("length:en"), "only the size is reported: $p")
        assertTrue(problems(hi = "क".repeat(40_000)) == listOf("length:hi"))
        // Just under the cap is still read normally.
        accepted(en = goodEn + " ".repeat(300))
    }
}
