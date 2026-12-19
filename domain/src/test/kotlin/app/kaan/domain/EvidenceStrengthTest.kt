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
        vibration: Double = 0.9,
        sound: Double = 0.1,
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
        assertEquals(EvidenceLevel.LOW, level(status = CheckStatus.CHANGED, vibration = 2.0, sound = 2.0, repeated = false))
    }

    @Test
    fun aRepeatedChangeSeenByOneChannelIsMedium() {
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = 1.2, sound = 0.1))
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = 0.1, sound = 1.2))
    }

    @Test
    fun aRepeatedChangeSeenByBothChannelsIsHighUnlessEverythingMovedTogether() {
        assertEquals(EvidenceLevel.HIGH, level(vibration = 1.0, sound = 0.8))
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = 1.0, sound = 0.8, flat = true))
    }

    @Test
    fun aChannelCountsAsFlaggedFromTheWatchLineUp() {
        assertEquals(EvidenceLevel.MEDIUM, level(vibration = 1.0, sound = EvidenceStrength.FLAGGED_SCORE - 0.01))
        assertEquals(EvidenceLevel.HIGH, level(vibration = 1.0, sound = EvidenceStrength.FLAGGED_SCORE))
    }

    // ---- the words ----

    private fun record(evidence: EvidenceLevel?, score: Double = 1.34, status: CheckStatus = CheckStatus.CHANGED, flat: Boolean = false) =
        CheckRecord(1L, status, score, vibrationScore = score, soundScore = 0.2, flatChange = flat, evidence = evidence)

    @Test
    fun noLineIsGivenWhenThereIsNoEvidenceLevel() {
        assertNull(EvidenceStrength.line(record(null, status = CheckStatus.NORMAL), Language.EN))
    }

    @Test
    fun theLineNamesTheLevelAndHowFarPastTheClearlyDifferentLineTheCheckIs() {
        val low = assertNotNull(EvidenceStrength.line(record(EvidenceLevel.LOW), Language.EN))
        val medium = assertNotNull(EvidenceStrength.line(record(EvidenceLevel.MEDIUM), Language.EN))
        val high = assertNotNull(EvidenceStrength.line(record(EvidenceLevel.HIGH), Language.EN))
        assertTrue(low.startsWith("Evidence: low"), low)
        assertTrue(medium.startsWith("Evidence: medium"), medium)
        assertTrue(high.startsWith("Evidence: strong"), high)
        for (line in listOf(low, medium, high)) assertTrue("1.3" in line, "the number comes with the word: $line")
    }

    @Test
    fun theLineNeverPresentsItselfAsAProbability() {
        for (lang in Language.values()) for (level in EvidenceLevel.values()) for (flat in listOf(false, true)) {
            val line = assertNotNull(EvidenceStrength.line(record(level, flat = flat), lang))
            assertFalse('%' in line, "a percentage would read as a probability: $line")
            assertFalse(Regex("(?i)probab|chance|likel|sure that").containsMatchIn(line), line)
        }
    }

    @Test
    fun aMediumLineSaysWhyItIsNotStrong() {
        val oneChannel = assertNotNull(EvidenceStrength.line(record(EvidenceLevel.MEDIUM), Language.EN))
        val together = assertNotNull(EvidenceStrength.line(record(EvidenceLevel.MEDIUM, flat = true), Language.EN))
        assertTrue("only one of vibration and sound" in oneChannel, oneChannel)
        assertTrue("moved together" in together, together)
    }

    @Test
    fun theHindiLineIsInHindiAndKeepsTheNumberWithADot() {
        val line = assertNotNull(EvidenceStrength.line(record(EvidenceLevel.HIGH), Language.HI))
        assertTrue(line.any { it in 'ऀ'..'ॿ' }, line)
        assertTrue("1.3" in line, line)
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
    fun aNormalCheckStoresNoEvidenceLevel() {
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(77), 20_000L))
        assertNull(out.record.evidence)
    }
}
