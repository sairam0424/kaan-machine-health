package app.kaan.capture

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Mono 16-bit PCM from the microphone. [failed] is true when the recording stopped because the
 * microphone returned an error part-way through (for example another app took it).
 */
class AudioCapture(
    val pcm: ShortArray,
    val sampleRateHz: Int,
    val source: String,
    val failed: Boolean = false,
)

/**
 * Records with the UNPROCESSED source when the phone supports it (no gain control, noise
 * suppression or equalisation, so levels are comparable between checks), otherwise the MIC source.
 * The caller must hold RECORD_AUDIO.
 */
class AudioRecorder(private val context: Context) {
    private val lock = Any()
    private var record: AudioRecord? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var failed = false
    private var buffer = ShortArray(48_000 * 40)
    private var count = 0
    private var sourceName = "none"

    /**
     * Tries UNPROCESSED first when the phone advertises it, then falls back to MIC. A phone that
     * advertises UNPROCESSED but cannot open it must still be able to record. The source that worked
     * is stored with the recording, and a baseline only accepts checks made with the same source.
     * When [requiredSource] is set (the machine already has a sound baseline) only that source is
     * tried, so a passing failure cannot silently switch a machine to another microphone.
     */
    fun start(requestedSampleRateHz: Int = 48_000, requiredSource: String? = null): Boolean {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val unprocessed =
            audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val candidates = buildList {
            if (unprocessed) add(MediaRecorder.AudioSource.UNPROCESSED to "UNPROCESSED")
            add(MediaRecorder.AudioSource.MIC to "MIC")
        }
        val allowed = if (requiredSource == null) candidates else candidates.filter { it.second == requiredSource }
        return allowed.any { (source, name) -> tryStart(source, name, requestedSampleRateHz) }
    }

    @SuppressLint("MissingPermission")
    private fun tryStart(source: Int, name: String, requestedSampleRateHz: Int): Boolean {
        val minBytes = AudioRecord.getMinBufferSize(
            requestedSampleRateHz, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBytes <= 0) return false

        val rec = try {
            AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(requestedSampleRateHz)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBytes * 4, requestedSampleRateHz * 2))
                .build()
        } catch (e: UnsupportedOperationException) {
            return false
        } catch (e: IllegalArgumentException) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }

        synchronized(lock) { count = 0 }
        failed = false
        try {
            rec.startRecording()
        } catch (e: IllegalStateException) {
            rec.release()
            return false
        }
        // startRecording() does not throw when another app holds the microphone: check the state.
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            rec.release()
            return false
        }
        record = rec
        sourceName = name
        running = true
        thread = Thread({ readLoop(rec) }, "kaan-audio").also {
            it.priority = Thread.MAX_PRIORITY
            it.start()
        }
        return true
    }

    /** The microphone level over the latest [window] samples (about 0.1 s), as a fraction of full scale. */
    fun recentRms(window: Int = 4_800): Double = synchronized(lock) {
        val n = minOf(window, count)
        if (n < 480) return 0.0
        var sum = 0.0
        for (i in count - n until count) sum += buffer[i]
        val mean = sum / n
        var acc = 0.0
        for (i in count - n until count) {
            val d = buffer[i] - mean
            acc += d * d
        }
        kotlin.math.sqrt(acc / n) / 32768.0
    }

    fun stop(): AudioCapture {
        running = false
        thread?.join(2_000)
        thread = null
        val rec = record
        record = null
        val rate = rec?.sampleRate ?: 0
        try {
            rec?.stop()
        } finally {
            rec?.release()
        }
        return synchronized(lock) {
            AudioCapture(buffer.copyOf(count), rate, sourceName, failed)
        }
    }

    private fun readLoop(rec: AudioRecord) {
        val chunk = ShortArray(4_096)
        while (running) {
            val read = rec.read(chunk, 0, chunk.size)
            if (read > 0) {
                synchronized(lock) {
                    if (count + read > buffer.size) buffer = buffer.copyOf(buffer.size * 2)
                    System.arraycopy(chunk, 0, buffer, count, read)
                    count += read
                }
            } else if (read < 0) {
                failed = true
                break
            }
        }
    }
}
