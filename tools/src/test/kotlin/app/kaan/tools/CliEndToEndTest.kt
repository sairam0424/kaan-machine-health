package app.kaan.tools

import app.kaan.domain.CaptureData
import app.kaan.domain.CaptureFiles
import app.kaan.domain.CaptureMeta
import app.kaan.dsp.Synth
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * End to end on the laptop side: synthetic machines are written in the exact format the phone saves,
 * then read back and analysed by the same code the app uses. Synthetic signals, not field data.
 */
class CliEndToEndTest {

    private val root: File = Files.createTempDirectory("kaan-e2e").toFile()

    private fun capture(
        name: String,
        seed: Long,
        a1x: Double = 1.0,
        gain: Double = 1.0,
        humGain: Double = 1.0,
        audioNoise: Double = 0.002,
        highTones: List<Pair<Double, Double>> = emptyList(),
        quiet: Boolean = false,
    ): File {
        val a = Synth.accel(seed = seed, a1x = if (quiet) 0.0 else a1x, gain = gain, noise = if (quiet) 1e-5 else 0.05)
        val pcm = Synth.audio(seed, hum = if (quiet) 0.0 else humGain, noise = if (quiet) 1e-6 else audioNoise, highTones = highTones)
        val base = 5_000_000_000_000L
        val data = CaptureData(
            tNs = LongArray(a.t.size) { base + (a.t[it] * 1e9).toLong() },
            x = FloatArray(a.x.size) { a.x[it].toFloat() },
            y = FloatArray(a.y.size) { a.y[it].toFloat() },
            z = FloatArray(a.z.size) { a.z[it].toFloat() },
            pcm = ShortArray(pcm.size) { (pcm[it] * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort() },
            meta = CaptureMeta(
                label = name, capturedAt = "20261217_000000", durationMs = 30_000, device = "test device",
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
    fun captureFolderRoundTripsExactly() {
        val dir = capture("roundtrip", seed = 1)
        val back = CaptureFiles.read(dir)
        val again = File(root, "roundtrip2").also { CaptureFiles.write(it, back) }
        val twice = CaptureFiles.read(again)
        assertContentEquals(back.tNs, twice.tNs)
        assertContentEquals(back.x, twice.x)
        assertContentEquals(back.pcm, twice.pcm)
        assertEquals(back.meta, twice.meta)
        assertEquals(30_000, back.meta.durationMs)
        assertTrue(File(dir, "imu.csv").readLines().first() == "t_ns,x,y,z")
    }

    @Test
    fun aDamagedCaptureGivesAClearError() {
        val dir = capture("damaged", seed = 2)
        File(dir, "imu.csv").writeText("time,x,y,z\n1,2,3,4\n")
        val (code, text) = cli("analyze", dir.path)
        assertEquals(1, code)
        assertTrue(text.contains("unexpected header"), text)

        val dir2 = capture("damaged2", seed = 3)
        File(dir2, "imu.csv").writeText("t_ns,x,y,z\n1,2,abc,4\n")
        assertTrue(cli("analyze", dir2.path).second.contains("line 2 is not numeric"))

        File(capture("damaged3", seed = 4), "audio.pcm").writeBytes(ByteArray(3))
        assertTrue(cli("analyze", File(root, "damaged3").path).second.contains("odd number of bytes"))

        assertFailsWith<IllegalArgumentException> { CaptureFiles.read(File(root, "missing")) }
    }

    @Test
    fun analyzeReportsTheDeliveredRateTheRunningSpeedAndQuality() {
        val dir = capture("fan_healthy", seed = 5)
        val (code, text) = cli("analyze", dir.path)
        assertEquals(0, code, text)
        assertTrue(Regex("delivered rate 4[12]\\d\\.\\d Hz").containsMatchIn(text), text)
        assertTrue(Regex("vibration: strongest frequency 2[34]\\.\\d Hz").containsMatchIn(text), text)
        assertTrue(Regex("sound: strongest frequency (9\\d|10\\d)\\.\\d Hz").containsMatchIn(text), text)
        assertEquals(2, Regex("quality: OK").findAll(text).count(), text)
    }

    @Test
    fun analyzeShowsHowTheVibrationIsSharedBetweenTheAxes() {
        val (code, text) = cli("analyze", capture("fan_axes", seed = 5).path)
        assertEquals(0, code, text)
        assertTrue(Regex("axis share x \\d+%, y \\d+%, z \\d+%").containsMatchIn(text), text)
    }

    @Test
    fun evaluateBuildsABaselineAndScoresEveryCheck() {
        val b1 = capture("base1", 11, a1x = 1.03)
        val b2 = capture("base2", 12, a1x = 1.06)
        val b3 = capture("base3", 13, a1x = 1.09)
        val healthy = capture("check_healthy", 21)
        val unbalanced = capture("check_unbalanced", 22, a1x = 3.5)
        val worn = capture("check_worn", 23, highTones = listOf(3000.0 to 0.01, 4200.0 to 0.01, 5500.0 to 0.01))
        val off = capture("check_off", 24, gain = 0.05, humGain = 0.05, audioNoise = 0.0001)
        val quiet = capture("check_quiet", 25, quiet = true)

        val (code, text) = cli(
            "evaluate",
            "--baseline", b1.path, "--baseline", b2.path, "--baseline", b3.path,
            healthy.path, unbalanced.path, worn.path, off.path, quiet.path,
        )
        assertEquals(0, code, text)
        val rows = text.lines().filter { it.startsWith("| check_") }
        assertEquals(5, rows.size, text)
        fun rowFor(name: String) = rows.single { it.startsWith("| $name ") }
        assertTrue(rowFor("check_healthy").contains("| NORMAL |"), rowFor("check_healthy"))
        assertTrue(rowFor("check_unbalanced").contains("| CHANGED |") && rowFor("check_unbalanced").contains("vibration 2"), rowFor("check_unbalanced"))
        assertTrue(!rowFor("check_worn").contains("| NORMAL |") && rowFor("check_worn").contains("sound"), rowFor("check_worn"))
        assertTrue(rowFor("check_off").contains("| SIGNAL_LOST |"), rowFor("check_off"))
        assertTrue(rowFor("check_quiet").contains("REJECTED") && rowFor("check_quiet").contains("TOO_QUIET"), rowFor("check_quiet"))
    }

    @Test
    fun evaluateRefusesABaselineThatWasNotAccepted() {
        val good1 = capture("g1", 31)
        val good2 = capture("g2", 32)
        val bad = capture("bad", 33, quiet = true)
        val (code, text) = cli("evaluate", "--baseline", good1.path, "--baseline", good2.path, "--baseline", bad.path)
        assertEquals(1, code)
        assertTrue(text.contains("was not accepted") && text.contains("TOO_QUIET"), text)
    }

    @Test
    fun scatterReportsHowMuchHealthyRepeatsDiffer() {
        val dirs = (1L..5L).map { capture("rep$it", 40 + it, a1x = 1.0 + 0.03 * it).path }
        val (code, text) = cli("scatter", *dirs.toTypedArray())
        assertEquals(0, code, text)
        assertTrue(text.contains("## vibration: 5 recordings") && text.contains("## sound: 5 recordings"), text)
        val worst = Regex("largest per-band std = ([0-9.]+) dB").find(text)!!.groupValues[1].toDouble()
        assertTrue(worst < 2.0, "synthetic repeats should be tight, got $worst dB")
    }

    @Test
    fun scatterLeavesOutRecordingsThatWouldNeverBeAcceptedAsHealthy() {
        val good = (1L..4L).map { capture("ok$it", 60 + it, a1x = 1.0 + 0.02 * it).path }
        val quiet = capture("silent", 70, quiet = true).path
        val (code, text) = cli("scatter", *(good + quiet).toTypedArray())
        assertEquals(0, code, text)
        assertTrue(text.contains("recording 5 excluded") && text.contains("TOO_QUIET"), text)
        assertTrue(text.contains("## vibration: 4 recordings"), text)

        val (code2, text2) = cli("scatter", good[0], good[1], quiet, quiet)
        assertEquals(1, code2, text2)
        assertTrue(text2.contains("scatter needs at least 3"), text2)
    }

    @Test
    fun aCaptureWhoseFilesDisagreeWithItsMetadataIsRefused() {
        val dir = capture("cut", seed = 80)
        val csv = File(dir, "imu.csv")
        csv.writeText(csv.readLines().take(500).joinToString("\n") + "\n") // a copy that was cut short
        val (code, text) = cli("analyze", dir.path)
        assertEquals(1, code)
        assertTrue(text.contains("meta.json says") && text.contains("accelerometer samples"), text)
    }

    @Test
    fun usageErrorsReturnCodeTwoWithHelp() {
        assertEquals(2, cli().first)
        assertTrue(cli("nonsense").second.contains("unknown command"))
        assertEquals(2, cli("evaluate", "--baseline", "a").first)
        assertEquals(2, cli("scatter", "a", "b").first)
        assertEquals(2, cli("analyze").first)
    }
}
