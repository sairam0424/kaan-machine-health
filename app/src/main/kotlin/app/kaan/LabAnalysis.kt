package app.kaan

import app.kaan.capture.RawCapture
import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.ChannelResult
import app.kaan.dsp.Resampler
import app.kaan.dsp.VibrationPipeline
import java.util.Locale

/** Plain-text summary of one raw capture, shown on the Lab screen. */
object LabAnalysis {

    fun summarise(raw: RawCapture): List<String> {
        val lines = ArrayList<String>()
        lines += vibrationLines(raw)
        lines += audioLines(raw)
        return lines
    }

    private fun vibrationLines(raw: RawCapture): List<String> {
        val imu = raw.imu
        val out = ArrayList<String>()
        out += "Accelerometer: ${imu.sensorName}"
        out += "Samples: ${imu.size}"
        if (imu.size < 200) return out + "Too few samples to analyse."

        // The recording is already on disk when this runs, so a failure here must only shorten the summary.
        return try {
            val t = DoubleArray(imu.size) { (imu.tNs[it] - imu.tNs[0]) / 1e9 }
            val rate = Resampler.medianRateHz(t)
            out += fmt("Delivered rate: %.0f Hz (requested %d us, sensor minimum %d us)",
                rate, imu.requestedPeriodUs, imu.sensorMinDelayUs)
            // The gate a baseline check must pass, so the summary says whether this recording could teach a normal.
            val pipeline = VibrationPipeline.forNativeRate(rate, VibrationPipeline.BASELINE_THRESHOLDS)
            val r = pipeline.process(
                t,
                DoubleArray(imu.size) { imu.x[it].toDouble() },
                DoubleArray(imu.size) { imu.y[it].toDouble() },
                DoubleArray(imu.size) { imu.z[it].toDouble() },
            )
            out + describe("Vibration", r, "m/s2") +
                fmt("Vibration gate RMS %.4f m/s2; a baseline check needs at least %.3f", r.rms, VibrationPipeline.BASELINE_THRESHOLDS.minRms)
        } catch (e: RuntimeException) {
            out + "Vibration not analysed: ${e.message}"
        }
    }

    private fun audioLines(raw: RawCapture): List<String> {
        val audio = raw.audio
        val out = ArrayList<String>()
        out += "Microphone: ${audio.source} at ${audio.sampleRateHz} Hz, ${audio.pcm.size} samples"
        if (audio.pcm.size < audio.sampleRateHz * 2 || audio.sampleRateHz == 0) {
            return out + "Too little audio to analyse."
        }
        return try {
            val pcm = DoubleArray(audio.pcm.size) { audio.pcm[it] / 32768.0 }
            val r = AudioPipeline.forSampleRate(audio.sampleRateHz.toDouble()).process(pcm)
            out + describe("Sound", r, "FS")
        } catch (e: RuntimeException) {
            out + "Sound not analysed: ${e.message}"
        }
    }

    private fun describe(name: String, r: ChannelResult, unit: String): List<String> {
        val issues = if (r.quality.ok) "OK" else r.quality.issues.joinToString(", ")
        return listOf(
            fmt("%s: strongest frequency %.1f Hz, RMS %.4f %s", name, r.profile.peakHz, r.profile.totalRms, unit),
            "$name quality: $issues (${fmt("%.0f", r.analysedSeconds)} s analysed)",
        )
    }

    private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)
}
