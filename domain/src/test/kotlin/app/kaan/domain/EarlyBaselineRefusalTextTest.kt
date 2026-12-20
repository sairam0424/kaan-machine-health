package app.kaan.domain

import app.kaan.dsp.Synth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * ENG-1 of the v0.5.0 review: one odd first baseline check made every later normal check be refused, and the message told
 * the user to press in the same spot, blaming the new check. While the baseline holds only one or two checks the text now
 * also says an earlier check may be the odd one and that "Learn normal again" (in the machine's menu) starts over. The
 * detection is unchanged.
 */
class EarlyBaselineRefusalTextTest {

    private val code = ProblemCode.INCONSISTENT_BASELINE

    /** Splits like the result card does: at a full stop, question mark, exclamation mark or Hindi danda followed by a space. */
    private fun sentences(text: String): List<String> = text.split(Regex("(?<=[.?!।])\\s+")).filter { it.isNotBlank() }

    private fun words(text: String): Int = text.split(' ').count { it.isNotBlank() }

    private fun newMachine() = Machine(id = "m1", name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun recording(seed: Long, a1x: Double = 1.0): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = a1x)
        val pcm = Synth.audio(seed, hum = 1.0)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    @Test
    fun withoutACountOrWithACountOutsideOneAndTwoTheOldMessageIsUnchanged() {
        for (lang in Language.entries) {
            val old = Explainer.problemText(code, lang)
            assertEquals(old, Explainer.problemText(code, lang, Channel.VIBRATION, earlierChecks = null))
            for (count in listOf(-1, 0, 3, 4, 100)) assertEquals(old, Explainer.problemText(code, lang, earlierChecks = count), "count $count")
        }
        val oldEnglish = Explainer.problemText(code, Language.EN)
        assertTrue(oldEnglish.contains("If the machine really changed"), oldEnglish)
        assertFalse(oldEnglish.contains("odd one"), oldEnglish)
    }

    @Test
    fun withOneOrTwoEarlierChecksTheTextSaysAnEarlierCheckMayBeTheOddOneAndOffersToStartOver() {
        for (count in 1..2) {
            val en = Explainer.problemText(code, Language.EN, earlierChecks = count)
            assertNotEquals(Explainer.problemText(code, Language.EN), en)
            assertTrue(en.contains("An earlier check may be the odd one"), en)
            assertTrue(en.contains("choose \"Learn normal again\""), en)
            assertTrue(en.contains("same spot"), "the old advice to press in the same spot stays: $en")

            val hi = Explainer.problemText(code, Language.HI, earlierChecks = count)
            assertNotEquals(Explainer.problemText(code, Language.HI), hi)
            assertTrue(hi.contains("पहले की कोई जाँच अलग रही हो"), hi)
            assertTrue(hi.contains("\"सामान्य स्थिति फिर से सिखाएँ\" चुनें"), hi)
            assertTrue(hi.contains("उसी जगह"), "the old advice to press in the same spot stays: $hi")
        }
    }

    @Test
    fun theWayOutIsTheSecondSentenceSoTheResultCardShowsItUnderTheHeadlineWithinItsWordLimits() {
        for (lang in Language.entries) {
            val parts = sentences(Explainer.problemText(code, lang, earlierChecks = 1))
            assertEquals(3, parts.size, "headline, way out and the old advice: $parts")
            assertTrue(words(parts[0]) <= 25, "headline too long: ${parts[0]}")
            assertTrue(words(parts[1]) <= 20, "instruction too long: ${parts[1]}")
            val startOver = if (lang == Language.EN) "Learn normal again" else "सिखाएँ"
            assertTrue(parts[1].contains(startOver), "the way out must be the instruction: ${parts[1]}")
        }
    }

    @Test
    fun theWayOutSaysWhereItIsBecauseTheResultScreenHasNoSuchButton() {
        // "Learn normal again" is in the machine's menu, not among the result card's buttons.
        val en = sentences(Explainer.problemText(code, Language.EN, earlierChecks = 1))[1]
        assertTrue(en.contains("in the machine's menu"), en)
        val hi = sentences(Explainer.problemText(code, Language.HI, earlierChecks = 1))[1]
        assertTrue(hi.contains("मशीन के मेनू में"), hi)
    }

    @Test
    fun theThirdSentenceStandsAloneBecauseTheCardMovesItUnderMoreDetails() {
        val en = sentences(Explainer.problemText(code, Language.EN, earlierChecks = 1))[2]
        assertFalse(en.startsWith("Or "), en)
        assertTrue(en.startsWith("You can also press the phone in the same spot"), en)
        val hi = sentences(Explainer.problemText(code, Language.HI, earlierChecks = 1))[2]
        assertFalse(hi.startsWith("या "), hi)
        assertTrue(hi.contains("उसी जगह"), hi)
    }

    @Test
    fun everyOtherProblemIgnoresTheCount() {
        for (other in ProblemCode.entries.filter { it != code }) {
            for (lang in Language.entries) for (channel in listOf(null, Channel.VIBRATION, Channel.SOUND)) {
                assertEquals(
                    Explainer.problemText(other, lang, channel),
                    Explainer.problemText(other, lang, channel, earlierChecks = 1),
                    "$other $lang $channel",
                )
            }
        }
    }

    @Test
    fun theNewTextKeepsTheOwnerWordingAndNeverClaimsAnythingAboutTheMachine() {
        val banned = Regex("\\b(healthy|good|ok|okay|diagnos\\w*|fault\\w*|accurat\\w*)\\b", RegexOption.IGNORE_CASE)
        for (count in 1..2) {
            val en = Explainer.problemText(code, Language.EN, earlierChecks = count)
            assertEquals(null, banned.find(en)?.value, en)
            val hi = Explainer.problemText(code, Language.HI, earlierChecks = count)
            assertTrue(hi.any { it in 'ऀ'..'ॿ' }, "no Hindi in: $hi")
            for (word in listOf("सिग्नल", "पंखुड", "ठीक", "स्वास्थ्य")) assertFalse(hi.contains(word), "'$word' in: $hi")
        }
    }

    @Test
    fun anOddFirstCheckLeavesOneCheckSoEveryLaterNormalCheckIsRefusedWithTheEarlyText() {
        val odd = assertIs<CheckOutcome.BaselineAdded>(CheckEngine.run(newMachine(), recording(1, a1x = 5.0), 1L))
        assertEquals(1, odd.machine.baselineChecks)
        for ((index, seed) in listOf(2L, 3L).withIndex()) {
            val refused = assertIs<CheckOutcome.Rejected>(CheckEngine.run(odd.machine, recording(seed), 2L + index))
            val problem = refused.problems.first { it.code == code }
            // The count the result screen passes is the machine's own, and it stays 1 because nothing was saved.
            val text = Explainer.problemText(problem.code, Language.EN, problem.channel, earlierChecks = odd.machine.baselineChecks)
            assertTrue(text.contains("odd one"), text)
        }
    }
}
