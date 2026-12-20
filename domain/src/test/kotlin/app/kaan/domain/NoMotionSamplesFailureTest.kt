package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * ENG-3 of the v0.5.0 review: if the accelerometer registers but delivers nothing, the recording reaches the domain with
 * no readings. The app tells that apart from every other failure by the wording of the refusal below, so the wording is
 * pinned here. It is an IllegalArgumentException (the app's other failure marks are read from IllegalStateException
 * only), and its text contains "no accelerometer", which the app also uses for a phone with no sensor at all: the app
 * checks for the longer "no accelerometer samples" first, so a silent sensor is never reported as a missing one.
 */
class NoMotionSamplesFailureTest {

    private fun capture(samples: Int) = CaptureData(
        tNs = LongArray(samples) { it * 5_000_000L },
        x = FloatArray(samples),
        y = FloatArray(samples),
        z = FloatArray(samples),
        pcm = ShortArray(4_800),
        meta = CaptureMeta(label = "test", capturedAt = "20261220_100000", durationMs = 30_000L, audioSampleRateHz = 48_000),
    )

    @Test
    fun aRecordingWithNoOrOneAccelerometerReadingIsRefusedWithTheMarkTheAppLooksFor() {
        for (samples in 0..1) {
            val refusal = assertFailsWith<IllegalArgumentException>("$samples readings") {
                CaptureFiles.toRecordingInput(capture(samples))
            }
            assertTrue(refusal.message.orEmpty().contains("no accelerometer samples"), refusal.message)
        }
    }

    @Test
    fun aRecordingWithTwoReadingsIsNotRefusedForHavingNoReadings() {
        assertEquals(2, CaptureFiles.toRecordingInput(capture(2)).tSeconds.size)
    }
}
