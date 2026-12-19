package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The "very little vibration so far" hint must look at what the phone feels NOW. It used to keep the
 * highest value of the whole recording, so one early bump (the start buzz, a hand settling the phone)
 * hid the hint for all 30 seconds and a stopped machine was only refused at the end.
 */
class QuietHintTest {

    private fun feed(from: Long, to: Long, level: Float, into: List<LevelReading> = emptyList()): List<LevelReading> {
        var readings = into
        var t = from
        while (t <= to) {
            readings = QuietHint.withReading(readings, LevelReading(t, level))
            t += 200L
        }
        return readings
    }

    @Test
    fun noReadingsIsNotQuietBecauseNothingIsKnownYet() {
        assertFalse(QuietHint.isQuiet(emptyList(), nowMs = 10_000L))
    }

    @Test
    fun anEarlyBumpDoesNotHideTheHintForTheRestOfTheRecording() {
        // A strong reading at 0.4 s (the phone's own buzz), then only sensor noise.
        val readings = feed(600L, 9_000L, 0.1f, into = QuietHint.withReading(emptyList(), LevelReading(400L, 0.9f)))
        assertTrue(QuietHint.isQuiet(readings, nowMs = 9_000L))
    }

    @Test
    fun aBumpInTheLastThreeSecondsHoldsTheHintBackUntilItHasPassed() {
        var readings = feed(0L, 7_800L, 0.1f)
        readings = QuietHint.withReading(readings, LevelReading(8_000L, 0.8f))
        // The bump is 1 s old: not quiet yet.
        readings = feed(8_200L, 9_000L, 0.1f, into = readings)
        assertFalse(QuietHint.isQuiet(readings, nowMs = 9_000L))
        // Still inside the 3 s window 2.8 s later.
        readings = feed(9_200L, 10_800L, 0.1f, into = readings)
        assertFalse(QuietHint.isQuiet(readings, nowMs = 10_800L))
        // Once it is older than the window it no longer counts.
        readings = feed(11_000L, 11_000L, 0.1f, into = readings)
        assertTrue(QuietHint.isQuiet(readings, nowMs = 11_000L))
    }

    @Test
    fun aRunningMachineNeverGetsTheHint() {
        assertFalse(QuietHint.isQuiet(feed(0L, 20_000L, 0.6f), nowMs = 20_000L))
    }

    @Test
    fun aReadingExactlyOnTheGatesLineIsNotQuiet() {
        val line = LiveLevel.CLEAR_VIBRATION
        assertFalse(QuietHint.isQuiet(listOf(LevelReading(1_000L, line)), nowMs = 1_000L))
        assertTrue(QuietHint.isQuiet(listOf(LevelReading(1_000L, line - 0.001f)), nowMs = 1_000L))
    }

    @Test
    fun theKeptReadingsStayWithinTheWindowSoALongRecordingUsesNoMoreMemory() {
        val readings = feed(0L, 30_000L, 0.1f)
        val most = (QuietHint.WINDOW_MS / 200L).toInt() + 1
        assertTrue(readings.size <= most, "kept ${readings.size} readings, at most $most expected")
        assertEquals(30_000L, readings.last().atMs)
    }
}
