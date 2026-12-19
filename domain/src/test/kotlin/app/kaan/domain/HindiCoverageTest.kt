package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Hindi review fixes have to hold on EVERY path that produces text, not on the one record a test
 * happened to build. This walks every status, both channels, every "look first" frequency branch, an
 * increase and a decrease, with and without a flat change.
 */
class HindiCoverageTest {

    /** Centres chosen so each branch of the "where to look first" pointer is reached: vibration 40/100 Hz, sound 500/2000 Hz. */
    private val centres = mapOf(
        Channel.VIBRATION to listOf(20.0, 70.0, 250.0),
        Channel.SOUND to listOf(200.0, 1000.0, 5000.0),
    )

    private fun record(status: CheckStatus, channel: Channel, centre: Double, deltaDb: Double, flat: Boolean) =
        CheckRecord(
            atEpochMs = 1L, status = status, score = 1.4, flatChange = flat,
            notes = listOf(ChangeNote(channel, centre * 0.8, centre * 1.25, deltaDb)),
        )

    private fun allHindiTexts(): List<String> = buildList {
        for (status in CheckStatus.entries) {
            add(Explainer.statusLabel(status, Language.HI))
            add(Explainer.shortStatusLabel(status, Language.HI))
            add(Explainer.explain(CheckRecord(1L, status, 0.2), Language.HI).let { it.headline + "\n" + it.lines.joinToString("\n") })
        }
        for (status in listOf(CheckStatus.WATCH, CheckStatus.CHANGED)) {
            for ((channel, list) in centres) for (centre in list) for (delta in listOf(9.0, -9.0)) for (flat in listOf(false, true)) {
                add(Explainer.explain(record(status, channel, centre, delta, flat), Language.HI).lines.joinToString("\n"))
            }
        }
        for (code in ProblemCode.entries) for (channel in listOf(null, Channel.VIBRATION, Channel.SOUND)) add(Explainer.problemText(code, Language.HI, channel))
        for (level in EvidenceLevel.entries) for (flat in listOf(false, true)) {
            val flagged = record(CheckStatus.CHANGED, Channel.VIBRATION, 70.0, 9.0, flat).copy(evidence = level)
            EvidenceStrength.line(flagged, Language.HI)?.let { add(it) }
        }
        add(Explainer.repeatAdvice(Language.HI))
        add(Explainer.footer(Language.HI))
    }

    @Test
    fun noHindiTextReadsAsPetalsOrAMobileSignal() {
        val text = allHindiTexts().joinToString("\n")
        // The stem, not one inflected form: the earlier wrong word was the plural पंखुड़ियाँ.
        assertFalse(text.contains("पंखुड"), "petals, not fan blades")
        assertFalse(text.contains("सिग्नल"), "reads as mobile-network signal in an offline app")
    }

    @Test
    fun theFanBladePhraseIsReallyReachedOnBothChannelsSoTheScanAboveIsNotVacuous() {
        val vibrationBelow40 = Explainer.explain(record(CheckStatus.CHANGED, Channel.VIBRATION, 20.0, 9.0, false), Language.HI).lines.joinToString("\n")
        val soundMid = Explainer.explain(record(CheckStatus.CHANGED, Channel.SOUND, 1000.0, 9.0, false), Language.HI).lines.joinToString("\n")
        assertTrue(vibrationBelow40.contains("पंखे के ब्लेड"), vibrationBelow40)
        assertTrue(soundMid.contains("पंखे के ब्लेड"), soundMid)
    }

    @Test
    fun everyHindiTextHasDevanagariSoNothingFellBackToEnglish() {
        for (text in allHindiTexts()) assertTrue(text.any { it in 'ऀ'..'ॿ' }, "no Hindi in: $text")
    }
}
