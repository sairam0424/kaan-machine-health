package app.kaan.domain

import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.BandPlan
import app.kaan.dsp.DriftThresholds
import app.kaan.dsp.ChannelResult
import app.kaan.dsp.Quality
import app.kaan.dsp.SpectralProfile
import app.kaan.dsp.VibrationPipeline
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * An example machine for people who have no machine in front of them (a judge installing the app,
 * a new user exploring). It is marked [Machine.isSample] and the app says so on every screen that
 * shows it: its history is illustrative, it is not a recording, and it cannot be checked.
 *
 * Its baseline uses the real analysis settings, and each day's check is produced by the same scorer
 * the app uses for a real machine (see [CheckEngine.score]). The statuses, scores and "what changed"
 * notes are therefore what the engine would say about those band levels, not numbers drawn to match.
 * The band levels themselves are made up and are not levels a phone could record.
 */
object SampleMachine {
    const val ID = "sample-machine"
    const val NAME = "Sample: washing machine"
    private const val NAME_HI = "सैंपल: वॉशिंग मशीन"

    /** The name to show: it is data, so the stored name stays English, but a Hindi screen should not mix scripts. */
    fun displayName(lang: Language): String = if (lang == Language.HI) NAME_HI else NAME

    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val HOUR_MS = 60L * 60 * 1000
    private const val MOTOR_HUM_HZ = 24.0
    private const val SOUND_HZ = 3400.0

    /** How far above its own normal the machine sits on each day, oldest first: steady, then a slow drift. */
    private class Day(val vibrationDb: Double, val soundDb: Double)

    private val DAYS = listOf(
        Day(1.0, 0.0), Day(1.6, 0.0), Day(2.2, 0.0), Day(1.8, 0.0), Day(2.6, 0.0), Day(2.0, 0.0), Day(3.0, 0.0),
        Day(3.4, 0.5), Day(4.2, 1.0), Day(6.0, 1.5), Day(7.0, 2.0), Day(9.2, 3.0), Day(12.0, 6.0), Day(10.5, 5.0),
    )

    fun create(nowMs: Long): Machine {
        val vib = VibrationPipeline.forNativeRate(400.0)
        val snd = AudioPipeline.forSampleRate(48_000.0, "UNPROCESSED")

        val vibCentres = DoubleArray(vib.plan.count) { vib.plan.centreHz(it) }
        val sndCentres = DoubleArray(snd.plan.count) { snd.plan.centreHz(it) }
        // A washing motor hums near 24 Hz; sound falls with frequency with a small hump near 550 Hz.
        val vibMean = DoubleArray(vibCentres.size) { -40.0 - 7.0 * ln(vibCentres[it] / 3.0) / ln(2.0) + 9.0 * bump(vibCentres[it], MOTOR_HUM_HZ) }
        val sndMean = DoubleArray(sndCentres.size) { -44.0 - 5.0 * ln(sndCentres[it] / 60.0) / ln(2.0) + 6.0 * bump(sndCentres[it], 550.0) }

        // Three healthy repeats: the same shape with a small, fixed difference each time.
        fun repeats(mean: DoubleArray) = (0 until CheckEngine.BASELINE_CHECKS).map { k ->
            mean.indices.map { i -> mean[i] + 0.7 * sin(1.7 * i + 2.1 * k) }
        }

        val first = nowMs - 3 * HOUR_MS - (DAYS.size - 1) * DAY_MS
        var machine = Machine(
            id = ID,
            name = NAME,
            kind = MachineKind.MOTOR,
            createdAtEpochMs = first - DAY_MS,
            vibration = ChannelBaseline(vib.analysisKey, vib.fs, vib.segmentLength, vib.plan.edgesHz.toList(), repeats(vibMean)),
            sound = ChannelBaseline(snd.analysisKey, snd.fs, snd.segmentLength, snd.plan.edgesHz.toList(), repeats(sndMean)),
            isSample = true,
        )

        val vibBand = bandContaining(vib.plan, MOTOR_HUM_HZ)
        val sndBand = bandContaining(snd.plan, SOUND_HZ)
        for ((i, day) in DAYS.withIndex()) {
            // Every band wobbles a little from day to day; one band in each channel carries the drift.
            val vibDb = DoubleArray(vibMean.size) { vibMean[it] + wobble(it, i) }.also { it[vibBand] += day.vibrationDb }
            val sndDb = DoubleArray(sndMean.size) { sndMean[it] + wobble(it, i) }.also { it[sndBand] += day.soundDb }
            val vibResult = ChannelResult(SpectralProfile(vib.plan, vibDb, 0.5, MOTOR_HUM_HZ, vib.analysisKey), Quality(emptyList()), 29.0, 0.5)
            val sndResult = ChannelResult(SpectralProfile(snd.plan, sndDb, 0.05, 550.0, snd.analysisKey), Quality(emptyList()), 29.0, 0.05)
            val outcome = CheckEngine.score(machine, vibResult, sndResult, first + i * DAY_MS, DriftThresholds())
            machine = (outcome as CheckOutcome.Scored).machine
        }
        return machine
    }

    private fun bandContaining(plan: BandPlan, hz: Double): Int =
        (0 until plan.count).first { plan.lowHz(it) <= hz && hz < plan.highHz(it) }

    private fun wobble(band: Int, day: Int): Double = 0.4 * sin(0.9 * band + 1.3 * day)

    /** A smooth bump of height 1 around [centre] on a log-frequency axis. */
    private fun bump(freq: Double, centre: Double): Double {
        val x = ln(freq / centre) / ln(2.0)
        return exp(-x * x / 0.8)
    }
}
