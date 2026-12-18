package app.kaan.domain

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** What the user is told: no diagnosis in either language, and advice that matches the actual problem. */
class ExplainerClaimsTest {

    private val machine = Machine(id = "m-1", name = "Borewell pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun record(status: CheckStatus) = CheckRecord(
        atEpochMs = 1_700_000_000_000L,
        status = status,
        score = 1.4,
        notes = listOf(
            ChangeNote(Channel.VIBRATION, 21.9, 30.5, 8.0),
            ChangeNote(Channel.SOUND, 2900.0, 4100.0, 9.0),
        ),
        flatChange = true,
    )

    @Test
    fun theHindiTextNeverNamesAFault() {
        val everything = CheckStatus.entries.flatMap { status ->
            val e = Explainer.explain(record(status), Language.HI)
            listOf(e.headline, e.footer) + e.lines
        }.joinToString(" ")
        for (word in listOf("खराब", "खराबी", "टूट", "दोष", "विफल", "फेल")) {
            assertTrue(word !in everything, "the Hindi text must not claim '$word'")
        }
    }

    @Test
    fun aSoundThatKeepsChangingIsNotBlamedOnTheUsersHand() {
        for (lang in Language.entries) {
            val sound = Explainer.problemText(ProblemCode.UNSTEADY, lang, Channel.SOUND)
            val vibration = Explainer.problemText(ProblemCode.UNSTEADY, lang, Channel.VIBRATION)
            assertNotEquals(vibration, sound, "the sound channel needs its own advice in $lang")
        }
        assertTrue(Explainer.problemText(ProblemCode.UNSTEADY, Language.EN, Channel.VIBRATION).contains("hold it steady"))
        assertTrue(!Explainer.problemText(ProblemCode.UNSTEADY, Language.EN, Channel.SOUND).contains("hold it steady"))
    }

    @Test
    fun aDeviceThatCannotWorkIsToldSoInsteadOfBeingAskedToTryAgain() {
        for (lang in Language.entries) {
            val text = Explainer.problemText(ProblemCode.UNSUPPORTED_DEVICE, lang)
            assertNotEquals(Explainer.problemText(ProblemCode.INVALID_DATA, lang), text)
        }
        assertTrue(Explainer.problemText(ProblemCode.UNSUPPORTED_DEVICE, Language.EN).contains("will not help"))
        assertTrue(Explainer.problemText(ProblemCode.BASELINE_SETTINGS_CHANGED, Language.EN).contains("Learn normal again"))
    }

    @Test
    fun theBlockedMicrophoneAdviceNamesOnlyCausesThatReallyGiveExactZeros() {
        // A covered microphone still returns noise, so "covered" would send the user the wrong way.
        for (lang in Language.entries) {
            val text = Explainer.problemText(ProblemCode.MICROPHONE_BLOCKED, lang)
            assertTrue("covered" !in text && "ढका" !in text, text)
        }
        assertTrue(Explainer.problemText(ProblemCode.MICROPHONE_BLOCKED, Language.EN).contains("permission"))
    }

    @Test
    fun aChangedSettingsMessageDoesNotBlameAHeadsetOnly() {
        val text = Explainer.problemText(ProblemCode.BASELINE_SETTINGS_CHANGED, Language.EN)
        assertTrue(text.contains("updated") && text.contains("Learn normal again"), text)
    }

    @Test
    fun aRecordForAMachineWithNoCheckYetStillReads() {
        val lines = Explainer.reportLines(machine, null, Language.EN, ZoneId.of("Asia/Kolkata"))
        assertTrue(lines.first().contains("Borewell pump"))
        assertTrue(lines.last().contains("not why"), "the footer must always be present")
    }
}
