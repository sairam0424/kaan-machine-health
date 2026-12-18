package app.kaan.dsp

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Facts about the microphone that decide whether a recording means anything. */
class AudioInputTest {

    @Test
    fun aMicrophoneThatReturnsOnlyZerosIsFlaggedAsSilentInputNotJustQuiet() {
        // Android hands out exact zeros when the microphone is muted or taken by a call.
        val result = AudioPipeline.forSampleRate(48_000.0).process(DoubleArray(48_000 * 30))
        assertTrue(QualityIssue.SILENT_INPUT in result.quality.issues)
        assertTrue(QualityIssue.TOO_QUIET in result.quality.issues, "still too quiet to analyse")
    }

    @Test
    fun aLiveButQuietMicrophoneIsStillJudgedByTheQualityGate() {
        val noise = java.util.Random(5)
        val pcm = DoubleArray(48_000 * 30) { 1e-5 * (noise.nextDouble() * 2 - 1) }
        val result = AudioPipeline.forSampleRate(48_000.0).process(pcm)
        assertTrue(QualityIssue.TOO_QUIET in result.quality.issues)
        assertTrue(QualityIssue.SILENT_INPUT !in result.quality.issues, "a live microphone is not blocked")
    }

    @Test
    fun theMicrophoneSourceIsPartOfTheAnalysisKey() {
        val raw = AudioPipeline.forSampleRate(48_000.0, "UNPROCESSED").analysisKey
        val processed = AudioPipeline.forSampleRate(48_000.0, "MIC").analysisKey
        assertNotEquals(raw, processed, "a baseline made with one source must not be compared with the other")
        assertContains(raw, "UNPROCESSED")
    }
}
