package app.kaan.capture

import android.content.Context
import android.hardware.SensorManager
import android.os.SystemClock
import app.kaan.domain.LiveLevel
import java.util.concurrent.CancellationException

class RawCapture(
    val imu: ImuCapture,
    val audio: AudioCapture,
    val durationMs: Long,
)

class ScanProgress(
    val elapsedMs: Long,
    val totalMs: Long,
    val imuSamples: Int,
    /** 0 to 1: how strongly the phone is vibrating right now (see LiveLevel). */
    val vibrationLevel: Float = 0f,
    /** 0 to 1: how loud the microphone hears right now. */
    val soundLevel: Float = 0f,
)

/** Runs the accelerometer and the microphone together for a fixed time. Blocking: call off the UI thread. */
class ScanSession(private val context: Context) {

    /**
     * @param isCancelled polled every 200 ms; when it returns true the recording stops and
     *   a [CancellationException] is thrown after the sensors are released.
     * @param requiredAudioSource when set, only this microphone source is used (a machine's baseline
     *   was recorded with it); there is no fallback, and a failure says so.
     */
    fun run(
        durationMs: Long,
        isCancelled: () -> Boolean = { false },
        requiredAudioSource: String? = null,
        onProgress: (ScanProgress) -> Unit,
    ): RawCapture {
        val sensors = context.getSystemService(SensorManager::class.java)
        val imu = ImuRecorder(sensors)
        val audio = AudioRecorder(context)

        check(imu.available) { "This phone has no accelerometer." }
        check(audio.start(requiredSource = requiredAudioSource)) {
            if (requiredAudioSource == null) {
                "Could not start the microphone. Is another app using it?"
            } else {
                "Could not start the same microphone this machine was set up with ($requiredAudioSource). " +
                    "Is another app using it? Try again in a moment."
            }
        }
        if (!imu.start()) {
            audio.stop()
            error("Could not start the accelerometer.")
        }

        val startedAt = SystemClock.elapsedRealtime()
        var audioCapture: AudioCapture? = null
        var imuCapture: ImuCapture? = null
        var cancelled = false
        try {
            while (true) {
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                onProgress(
                    ScanProgress(
                        elapsed, durationMs, imu.sampleCount,
                        vibrationLevel = LiveLevel.vibration(imu.recentRms()),
                        soundLevel = LiveLevel.sound(audio.recentRms()),
                    ),
                )
                if (isCancelled()) {
                    cancelled = true
                    break
                }
                if (elapsed >= durationMs) break
                Thread.sleep(200)
            }
        } finally {
            // Release both sensors even if stopping one of them throws.
            try {
                audioCapture = audio.stop()
            } finally {
                imuCapture = imu.stop()
            }
        }
        if (cancelled) throw CancellationException("recording cancelled")
        check(!audioCapture!!.failed) { "The microphone stopped during the recording. Try again." }
        return RawCapture(imuCapture!!, audioCapture, SystemClock.elapsedRealtime() - startedAt)
    }
}
