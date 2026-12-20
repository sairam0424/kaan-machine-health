package app.kaan.domain

import app.kaan.dsp.AudioPipeline
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Serializable
data class CaptureMeta(
    val label: String,
    val capturedAt: String,
    val durationMs: Long,
    val device: String = "",
    val androidSdk: Int = 0,
    val imuSensor: String = "",
    val imuSamples: Int = 0,
    val imuRequestedPeriodUs: Int = 0,
    val imuSensorMinDelayUs: Int = 0,
    val audioSource: String = "",
    val audioSampleRateHz: Int,
    val audioSamples: Int = 0,
    val audioFormat: String = "pcm_s16le mono",
)

/** A raw recording as the phone captured it: accelerometer samples (ns timestamps, gravity included) and PCM. */
class CaptureData(
    val tNs: LongArray,
    val x: FloatArray,
    val y: FloatArray,
    val z: FloatArray,
    val pcm: ShortArray,
    val meta: CaptureMeta,
) {
    init {
        require(tNs.size == x.size && x.size == y.size && y.size == z.size) {
            "timestamps and the three axes must have the same length"
        }
    }
}

/**
 * The on-disk format of a raw capture: imu.csv, audio.pcm and meta.json in one folder.
 * The phone writes it and the laptop tools read it through this one class, so what is analysed on a
 * laptop is exactly what the phone recorded.
 */
object CaptureFiles {
    private const val IMU_FILE = "imu.csv"
    private const val AUDIO_FILE = "audio.pcm"
    private const val META_FILE = "meta.json"
    private const val IMU_HEADER = "t_ns,x,y,z"

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    /** The longest label kept in a folder name, so a long typed label cannot make the save fail after a finished recording. */
    const val MAX_LABEL_CHARS = 40

    /**
     * The message of the IllegalArgumentException [toRecordingInput] throws for a recording with fewer than two
     * accelerometer readings (the sensor was there but sent nothing). The app tells this refusal from every other
     * failure by this text, so the thrower and the reader share this one constant and cannot drift apart.
     */
    const val NO_MOTION_SAMPLES_MESSAGE = "the capture has no accelerometer samples"

    /** The folder name for a recording: the time stamp, then the label reduced to letters, digits, '_' and '-'. */
    fun folderName(stamp: String, label: String): String {
        val safeLabel = label.trim().ifEmpty { "capture" }.replace(Regex("[^A-Za-z0-9_-]+"), "_").take(MAX_LABEL_CHARS)
        return "${stamp}_$safeLabel"
    }

    /** What deleting recording folders really did: how many are gone and how many are still on the phone. */
    data class Removal(val removed: Int, val failed: Int)

    /**
     * Deletes the folders and counts the result honestly. File.deleteRecursively returns false, and
     * never throws, when something could not be removed, so "N deleted" must not be taken from the
     * number of folders that were found.
     */
    fun deleteFolders(folders: List<File>): Removal {
        var removed = 0
        var failed = 0
        for (folder in folders) {
            if (folder.deleteRecursively() || !folder.exists()) removed++ else failed++
        }
        return Removal(removed, failed)
    }

    fun write(dir: File, data: CaptureData) {
        dir.mkdirs()
        File(dir, IMU_FILE).bufferedWriter().use { w ->
            w.write(IMU_HEADER)
            w.write("\n")
            for (i in data.tNs.indices) {
                w.write("${data.tNs[i]},${data.x[i]},${data.y[i]},${data.z[i]}\n")
            }
        }
        val bytes = ByteBuffer.allocate(data.pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(data.pcm)
        File(dir, AUDIO_FILE).outputStream().buffered().use { it.write(bytes.array()) }
        File(dir, META_FILE).writeText(json.encodeToString(CaptureMeta.serializer(), data.meta))
    }

    fun read(dir: File): CaptureData {
        require(dir.isDirectory) { "$dir is not a capture folder" }
        val meta = json.decodeFromString(CaptureMeta.serializer(), File(dir, META_FILE).readText())

        val t = ArrayList<Long>()
        val x = ArrayList<Float>()
        val y = ArrayList<Float>()
        val z = ArrayList<Float>()
        File(dir, IMU_FILE).bufferedReader().useLines { lines ->
            lines.forEachIndexed { index, line ->
                if (index == 0) {
                    require(line.trim() == IMU_HEADER) { "$IMU_FILE has an unexpected header: '$line'" }
                    return@forEachIndexed
                }
                if (line.isBlank()) return@forEachIndexed
                val parts = line.split(',')
                require(parts.size == 4) { "$IMU_FILE line ${index + 1} has ${parts.size} fields, expected 4" }
                try {
                    t.add(parts[0].toLong())
                    x.add(parts[1].toFloat())
                    y.add(parts[2].toFloat())
                    z.add(parts[3].toFloat())
                } catch (e: NumberFormatException) {
                    throw IllegalArgumentException("$IMU_FILE line ${index + 1} is not numeric: '$line'", e)
                }
            }
        }

        val raw = File(dir, AUDIO_FILE).readBytes()
        require(raw.size % 2 == 0) { "$AUDIO_FILE has an odd number of bytes" }
        val pcm = ShortArray(raw.size / 2)
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)

        // The counts the phone wrote in meta.json must match the files, or a copy was cut short.
        require(meta.imuSamples == 0 || meta.imuSamples == t.size) {
            "meta.json says ${meta.imuSamples} accelerometer samples but $IMU_FILE has ${t.size}"
        }
        require(meta.audioSamples == 0 || meta.audioSamples == pcm.size) {
            "meta.json says ${meta.audioSamples} audio samples but $AUDIO_FILE has ${pcm.size}"
        }

        return CaptureData(t.toLongArray(), x.toFloatArray(), y.toFloatArray(), z.toFloatArray(), pcm, meta)
    }

    /** Plain arrays for [CheckEngine]: seconds since the first sample, and PCM scaled to [-1, 1]. */
    fun toRecordingInput(data: CaptureData): RecordingInput {
        require(data.tNs.size >= 2) { NO_MOTION_SAMPLES_MESSAGE }
        val t0 = data.tNs[0]
        return RecordingInput(
            tSeconds = DoubleArray(data.tNs.size) { (data.tNs[it] - t0) / 1e9 },
            x = DoubleArray(data.x.size) { data.x[it].toDouble() },
            y = DoubleArray(data.y.size) { data.y[it].toDouble() },
            z = DoubleArray(data.z.size) { data.z[it].toDouble() },
            pcm = DoubleArray(data.pcm.size) { data.pcm[it] / 32768.0 },
            audioRateHz = data.meta.audioSampleRateHz.toDouble(),
            audioSource = data.meta.audioSource.ifBlank { AudioPipeline.UNKNOWN_SOURCE },
        )
    }
}
