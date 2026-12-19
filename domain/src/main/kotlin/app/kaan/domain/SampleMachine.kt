package app.kaan.domain

import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.VibrationPipeline
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * An example machine for people who have no machine in front of them (a judge installing the app,
 * a new user exploring). It is marked [Machine.isSample] and the app says so on every screen that
 * shows it: its history is illustrative, it is not a recording, and it cannot be checked.
 * Its baseline uses the real analysis settings, so the screens treat it like any other machine.
 */
object SampleMachine {
    const val ID = "sample-machine"
    const val NAME = "Sample: washing machine"

    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val HOUR_MS = 60L * 60 * 1000

    /** Check scores, oldest first: steady normal, then a slow drift that crosses both lines. */
    private val SCORES = doubleArrayOf(0.18, 0.22, 0.31, 0.27, 0.24, 0.35, 0.30, 0.41, 0.52, 0.74, 0.88, 1.15, 1.52, 1.34)

    fun create(nowMs: Long): Machine {
        val vib = VibrationPipeline.forNativeRate(400.0)
        val snd = AudioPipeline.forSampleRate(48_000.0, "UNPROCESSED")

        val vibCentres = DoubleArray(vib.plan.count) { vib.plan.centreHz(it) }
        val sndCentres = DoubleArray(snd.plan.count) { snd.plan.centreHz(it) }
        // A washing motor hums near 24 Hz; sound falls with frequency with a small hump near 550 Hz.
        val vibMean = DoubleArray(vibCentres.size) { -40.0 - 7.0 * ln(vibCentres[it] / 3.0) / ln(2.0) + 9.0 * bump(vibCentres[it], 24.0) }
        val sndMean = DoubleArray(sndCentres.size) { -44.0 - 5.0 * ln(sndCentres[it] / 60.0) / ln(2.0) + 6.0 * bump(sndCentres[it], 550.0) }

        // Three healthy repeats: the same shape with a small, fixed difference each time.
        fun repeats(mean: DoubleArray) = (0 until CheckEngine.BASELINE_CHECKS).map { k ->
            mean.indices.map { i -> mean[i] + 0.7 * sin(1.7 * i + 2.1 * k) }
        }

        val first = nowMs - 3 * HOUR_MS - (SCORES.size - 1) * DAY_MS
        val checks = SCORES.mapIndexed { i, score ->
            val status = when {
                score >= 1.0 -> CheckStatus.CHANGED
                score >= 0.65 -> CheckStatus.WATCH
                else -> CheckStatus.NORMAL
            }
            CheckRecord(
                atEpochMs = first + i * DAY_MS,
                status = status,
                score = score,
                vibrationScore = score,
                soundScore = score * 0.5,
                notes = if (status == CheckStatus.NORMAL) emptyList() else notes(score),
                baselineChecks = CheckEngine.BASELINE_CHECKS,
            )
        }

        return Machine(
            id = ID,
            name = NAME,
            kind = MachineKind.MOTOR,
            createdAtEpochMs = first - DAY_MS,
            vibration = ChannelBaseline(vib.analysisKey, vib.fs, vib.segmentLength, vib.plan.edgesHz.toList(), repeats(vibMean)),
            sound = ChannelBaseline(snd.analysisKey, snd.fs, snd.segmentLength, snd.plan.edgesHz.toList(), repeats(sndMean)),
            checks = checks,
            isSample = true,
        )
    }

    private fun notes(score: Double): List<ChangeNote> {
        val vibrationDb = (score * 6.0).coerceAtMost(9.0)
        val list = ArrayList<ChangeNote>()
        list += ChangeNote(Channel.VIBRATION, 21.9, 30.5, vibrationDb)
        if (score >= 1.0) list += ChangeNote(Channel.SOUND, 2900.0, 4100.0, score * 4.0)
        return list
    }

    /** A smooth bump of height 1 around [centre] on a log-frequency axis. */
    private fun bump(freq: Double, centre: Double): Double {
        val x = ln(freq / centre) / ln(2.0)
        return exp(-x * x / 0.8)
    }
}
