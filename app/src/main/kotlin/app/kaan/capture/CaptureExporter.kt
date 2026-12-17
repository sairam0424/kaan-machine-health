package app.kaan.capture

import android.content.Context
import android.os.Build
import app.kaan.domain.CaptureData
import app.kaan.domain.CaptureFiles
import app.kaan.domain.CaptureMeta
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Converts what the phone recorded into the shared [CaptureData] format. */
fun RawCapture.toCaptureData(label: String, stamp: String): CaptureData = CaptureData(
    tNs = imu.tNs,
    x = imu.x,
    y = imu.y,
    z = imu.z,
    pcm = audio.pcm,
    meta = CaptureMeta(
        label = label,
        capturedAt = stamp,
        durationMs = durationMs,
        device = "${Build.MANUFACTURER} ${Build.MODEL}",
        androidSdk = Build.VERSION.SDK_INT,
        imuSensor = imu.sensorName,
        imuSamples = imu.size,
        imuRequestedPeriodUs = imu.requestedPeriodUs,
        imuSensorMinDelayUs = imu.sensorMinDelayUs,
        audioSource = audio.source,
        audioSampleRateHz = audio.sampleRateHz,
        audioSamples = audio.pcm.size,
    ),
)

/**
 * Writes a raw capture (accelerometer and microphone) to the app's external files folder so it can
 * be copied off the phone and analysed on a laptop with the same code (see the :tools module):
 *   adb pull /sdcard/Android/data/app.kaan/files/captures
 * Only the Lab screen uses this, because the user asked for a raw recording there. The microphone
 * data is sensitive and this folder is not private on every Android version, so ordinary checks
 * never write here and the Lab screen can delete everything in it.
 */
object CaptureExporter {
    /** About 3.5 MB per 30-second capture, so 80 captures is under 300 MB. */
    const val KEEP_NEWEST = 80

    fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun write(context: Context, label: String, raw: RawCapture, stamp: String = timestamp()): File {
        val safeLabel = label.trim().ifEmpty { "capture" }.replace(Regex("[^A-Za-z0-9_-]+"), "_")
        val dir = File(capturesDir(context), "${stamp}_$safeLabel")
        CaptureFiles.write(dir, raw.toCaptureData(label, stamp))
        return dir
    }

    /** Deletes the oldest capture folders beyond [keep], so recordings cannot fill the phone. */
    fun prune(context: Context, keep: Int = KEEP_NEWEST) {
        val folders = capturesDir(context).listFiles { f -> f.isDirectory }?.sortedBy { it.name }.orEmpty()
        folders.take((folders.size - keep).coerceAtLeast(0)).forEach { it.deleteRecursively() }
    }

    /** Number of saved recordings, so the Lab screen can say what is on the phone. */
    fun count(context: Context): Int = capturesDir(context).listFiles { f -> f.isDirectory }?.size ?: 0

    /** Deletes every saved recording and returns how many were removed. */
    fun deleteAll(context: Context): Int {
        val folders = capturesDir(context).listFiles { f -> f.isDirectory }.orEmpty()
        folders.forEach { it.deleteRecursively() }
        return folders.size
    }

    private fun capturesDir(context: Context): File = File(context.getExternalFilesDir(null), "captures")
}
