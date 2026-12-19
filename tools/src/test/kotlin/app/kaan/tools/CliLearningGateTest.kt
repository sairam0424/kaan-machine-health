package app.kaan.tools

import app.kaan.domain.CaptureData
import app.kaan.domain.CaptureFiles
import app.kaan.domain.CaptureMeta
import app.kaan.dsp.Synth
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The laptop tool judges a recording with the gate a baseline check must pass, and prints the number the gate
 * used. A recording at the idle phone's own noise (about 0.04 m/s2) passes the scoring gate but must not be
 * accepted as a healthy repeat, and the person calibrating on a laptop has to be told by how much it falls short.
 */
class CliLearningGateTest {

    private val root: File = Files.createTempDirectory("kaan-cli-gate").toFile()

    /** [machineTone] 0.0 is an idle phone: only the sensor's own noise, set so the gate RMS is about 0.04. */
    private fun capture(name: String, seed: Long, machineTone: Double): File {
        val a = Synth.accel(seed = seed, a1x = machineTone, noise = if (machineTone == 0.0) 0.040 / sqrt(3.0) else 0.05)
        val pcm = Synth.audio(seed, hum = 1.0, noise = 0.002)
        val base = 5_000_000_000_000L
        val data = CaptureData(
            tNs = LongArray(a.t.size) { base + (a.t[it] * 1e9).toLong() },
            x = FloatArray(a.x.size) { a.x[it].toFloat() },
            y = FloatArray(a.y.size) { a.y[it].toFloat() },
            z = FloatArray(a.z.size) { a.z[it].toFloat() },
            pcm = ShortArray(pcm.size) { (pcm[it] * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort() },
            meta = CaptureMeta(
                label = name, capturedAt = "20261219_000000", durationMs = 30_000, device = "test device",
                androidSdk = 30, imuSensor = "synthetic accelerometer", imuSamples = a.t.size,
                imuRequestedPeriodUs = 2000, imuSensorMinDelayUs = 2500,
                audioSource = "UNPROCESSED", audioSampleRateHz = 48000, audioSamples = pcm.size,
            ),
        )
        return File(root, name).also { CaptureFiles.write(it, data) }
    }

    private fun cli(vararg args: String): Pair<Int, String> {
        val out = StringBuilder()
        val code = Cli.run(args.toList(), out)
        return code to out.toString()
    }

    @Test
    fun analyzeTellsAnIdlePhoneItFallsShortOfTheLearningLineAndPrintsTheGateNumber() {
        val (code, text) = cli("analyze", capture("idle", seed = 1, machineTone = 0.0).path)
        assertEquals(0, code, text)
        val vibration = text.lines().single { it.startsWith("vibration:") }
        assertTrue(vibration.contains("TOO_QUIET"), vibration)
        val gate = Regex("gate RMS (0\\.\\d+) m/s2, a baseline check needs at least 0\\.060").find(vibration)
        assertTrue(gate != null, vibration)
        val value = gate!!.groupValues[1].toDouble()
        assertTrue(value in 0.030..0.045, "an idle phone reads about 0.04, was $value")
    }

    @Test
    fun analyzeAcceptsARunningMachineAndStillPrintsTheGateNumber() {
        val (code, text) = cli("analyze", capture("running", seed = 2, machineTone = 1.0).path)
        assertEquals(0, code, text)
        val vibration = text.lines().single { it.startsWith("vibration:") }
        assertTrue(vibration.contains("quality: OK") && vibration.contains("gate RMS"), vibration)
    }

    @Test
    fun scatterLeavesOutAnIdlePhoneRecordingEvenThoughTheScoringGateWouldAcceptIt() {
        val good = (1L..4L).map { capture("ok$it", 10 + it, machineTone = 1.0 + 0.02 * it).path }
        val idle = capture("idle_phone", 20, machineTone = 0.0).path
        val (code, text) = cli("scatter", *(good + idle).toTypedArray())
        assertEquals(0, code, text)
        assertTrue(text.contains("recording 5 excluded") && text.contains("TOO_QUIET"), text)
        assertTrue(text.contains("## vibration: 4 recordings"), text)
    }
}
