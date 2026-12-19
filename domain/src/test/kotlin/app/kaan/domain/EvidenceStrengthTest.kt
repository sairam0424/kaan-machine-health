package app.kaan.domain

import app.kaan.dsp.Synth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EvidenceStrengthTest {
    private fun level(
        status: CheckStatus = CheckStatus.WATCH,
        vibration: Boolean = true,
        sound: Boolean = false,
        flat: Boolean = false,
        repeated: Boolean = true,
    ) = EvidenceStrength.levelOf(status, vibration, sound, flat, repeated)

    // ---- the rule ----

    @Test
    fun aNormalCheckOrALostSignalStatesNoEvidenceStrength() {
        assertNull(level(status = CheckStatus.NORMAL))
        assertNull(level(status = CheckStatus.SIGNAL_LOST))
    }

    @Test
    fun aFirstFlaggedCheckIsLowEvidenceHoweverStrongItLooks() {
        assertEquals(EvidenceLevel.LOW, level(repeated = false))
        assertEquals(EvidenceLevel.LOW, level(status = CheckStatus.CHANGED, vibration = true, sound = true, repeated = false))
    }

    @Test
    fun aRepeatedChangeSeenByOneChannelIsMedium() {
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = true, sound = false))
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = false, sound = true))
    }

    @Test
    fun aRepeatedChangeSeenByBothChannelsIsHighUnlessEverythingMovedTogether() {
        assertEquals(EvidenceLevel.HIGH, level(vibration = true, sound = true))
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = true, sound = true, flat = true))
    }

    // ---- the words ----

    private fun record(evidence: EvidenceLevel?, status: CheckStatus = CheckStatus.CHANGED, flat: Boolean = false) =
        CheckRecord(1L, status, 1.34, vibrationScore = 1.34, soundScore = 0.2, flatChange = flat, evidence = evidence)

    private fun line(level: EvidenceLevel, lang: Language, flat: Boolean = false) =
        assertNotNull(EvidenceStrength.line(record(level, flat = flat), lang))

    @Test
    fun noLineIsGivenWhenThereIsNoEvidenceLevel() {
        assertNull(EvidenceStrength.line(record(null, status = CheckStatus.NORMAL), Language.EN))
    }

    @Test
    fun theLineSaysWhatTheEvidenceIsFor() {
        assertTrue(line(EvidenceLevel.LOW, Language.EN).startsWith("Evidence that it changed: low"), line(EvidenceLevel.LOW, Language.EN))
        assertTrue(line(EvidenceLevel.MEDIUM, Language.EN).startsWith("Evidence that it changed: medium"))
        assertTrue(line(EvidenceLevel.HIGH, Language.EN).startsWith("Evidence that it changed: strong"))
    }

    @Test
    fun theLineStatesHowManyChecksAgree() {
        assertTrue("No earlier check agrees" in line(EvidenceLevel.LOW, Language.EN))
        assertTrue("2 checks in a row" in line(EvidenceLevel.MEDIUM, Language.EN))
        assertTrue("2 checks in a row" in line(EvidenceLevel.HIGH, Language.EN))
        assertTrue("both vibration and sound" in line(EvidenceLevel.HIGH, Language.EN))
    }

    @Test
    fun aMediumLineSaysWhyItIsNotStrong() {
        assertTrue("only one of vibration and sound" in line(EvidenceLevel.MEDIUM, Language.EN))
        assertTrue("moved together" in line(EvidenceLevel.MEDIUM, Language.EN, flat = true))
    }

    @Test
    fun theLineNeverCarriesASeverityMultiplierThatCouldContradictTheHeadline() {
        // The headline of a first strong change is "A little different"; a number above the clearly-different line beside it would contradict it.
        for (lang in Language.values()) for (level in EvidenceLevel.values()) {
            assertFalse(Regex("\\d+\\.\\d").containsMatchIn(line(level, lang)), line(level, lang))
        }
    }

    @Test
    fun theLineNeverPresentsItselfAsAProbability() {
        val hindiProbabilityWords = Regex("संभावना|संभव|प्रतिशत|शायद|ज़रूर|पक्का")
        for (lang in Language.values()) for (level in EvidenceLevel.values()) for (flat in listOf(false, true)) {
            val line = line(level, lang, flat)
            assertFalse('%' in line, "a percentage would read as a probability: $line")
            assertFalse(Regex("(?i)probab|chance|likel|sure that|certain").containsMatchIn(line), line)
            assertFalse(hindiProbabilityWords.containsMatchIn(line), line)
        }
    }

    @Test
    fun theHindiLineIsInHindiAndKeepsTheNumberOfChecks() {
        val line = line(EvidenceLevel.HIGH, Language.HI)
        assertTrue(line.any { it in 'ऀ'..'ॿ' }, line)
        assertTrue("2" in line, line)
    }

    // ---- through the engine ----

    private fun recording(seed: Long, a1x: Double = 1.0, worn: Boolean = false): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = a1x)
        val pcm = if (worn) Synth.audio(seed, highTones = listOf(3000.0 to 0.01, 4200.0 to 0.01, 5500.0 to 0.01)) else Synth.audio(seed)
        return RecordingInput(a.t, a.x, a.y, a.z, pcm, 48000.0)
    }

    private fun withBaseline(): Machine {
        var m = Machine(id = "m1", name = "Test fan", kind = MachineKind.FAN, createdAtEpochMs = 1_000L)
        for (seed in 1L..3L) m = (CheckEngine.run(m, recording(seed, a1x = 1.0 + 0.03 * seed), 10_000L + seed) as CheckOutcome.BaselineAdded).machine
        return m
    }

    @Test
    fun theEngineStoresLowThenHighEvidenceAsTheSameChangeRepeatsOnBothChannels() {
        val hour = 60L * 60 * 1000
        val first = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(90, a1x = 3.5, worn = true), 100 * hour))
        assertEquals(EvidenceLevel.LOW, first.record.evidence)
        val second = assertIs<CheckOutcome.Scored>(CheckEngine.run(first.machine, recording(91, a1x = 3.5, worn = true), 101 * hour))
        assertEquals(EvidenceLevel.HIGH, second.record.evidence)
    }

    @Test
    fun aChangeOnOneChannelThatRepeatsIsMedium() {
        val hour = 60L * 60 * 1000
        val first = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(90, a1x = 3.5), 100 * hour))
        val second = assertIs<CheckOutcome.Scored>(CheckEngine.run(first.machine, recording(91, a1x = 3.5), 101 * hour))
        assertEquals(EvidenceLevel.MEDIUM, second.record.evidence)
    }

    @Test
    fun aNormalCheckStoresNoEvidenceLevel() {
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(77), 20_000L))
        assertNull(out.record.evidence)
    }
}
