package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * ENG-3 of the v0.5.0 review: if the accelerometer registers but delivers nothing, the recording reaches the domain with
 * no readings. The app tells that apart from every other failure by the message of the refusal below, and both sides use
 * the one constant [CaptureFiles.NO_MOTION_SAMPLES_MESSAGE], so the refusal and the app's reading of it cannot drift apart.
 * It is an IllegalArgumentException; the app reads its other failure marks (including the "no accelerometer" of a phone
 * with no sensor at all) from IllegalStateException messages only, so this refusal is never taken for a missing sensor.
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
    fun aRecordingWithNoOrOneAccelerometerReadingIsRefusedWithTheSharedMessage() {
        for (samples in 0..1) {
            val refusal = assertFailsWith<IllegalArgumentException>("$samples readings") {
                CaptureFiles.toRecordingInput(capture(samples))
            }
            assertEquals(CaptureFiles.NO_MOTION_SAMPLES_MESSAGE, refusal.message, "$samples readings")
        }
    }

    @Test
    fun theSharedMessageIsNotBlankSoTheAppCanNeverMatchEveryFailureWithIt() {
        // The app looks for the message inside the failure's text: a blank one is inside every text, so every
        // IllegalArgumentException would read as a silent sensor.
        assertTrue(CaptureFiles.NO_MOTION_SAMPLES_MESSAGE.isNotBlank())
    }

    @Test
    fun aRecordingWithTwoReadingsIsNotRefusedForHavingNoReadings() {
        assertEquals(2, CaptureFiles.toRecordingInput(capture(2)).tSeconds.size)
    }
}
