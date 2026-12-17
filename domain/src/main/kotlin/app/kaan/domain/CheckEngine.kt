package app.kaan.domain

import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.ChannelResult
import app.kaan.dsp.DriftPattern
import app.kaan.dsp.DriftResult
import app.kaan.dsp.DriftStatus
import app.kaan.dsp.DriftThresholds
import app.kaan.dsp.InvalidReason
import app.kaan.dsp.InvalidRecordingException
import app.kaan.dsp.QualityIssue
import app.kaan.dsp.Resampler
import app.kaan.dsp.VibrationPipeline
import kotlin.math.abs
import kotlin.math.max

/** One recording as plain arrays: accelerometer timestamps in seconds, three axes, and PCM in [-1, 1]. */
class RecordingInput(
    val tSeconds: DoubleArray,
    val x: DoubleArray,
    val y: DoubleArray,
    val z: DoubleArray,
    val pcm: DoubleArray,
    val audioRateHz: Double,
)

enum class ProblemCode {
    TOO_SHORT, TOO_QUIET, UNSTEADY, CLIPPING, INVALID_DATA, RATE_MISMATCH,

    /** A baseline check differs so much from the earlier healthy checks that it cannot be the same machine state. */
    INCONSISTENT_BASELINE,
}

data class Problem(val code: ProblemCode, val channel: Channel?, val detail: String)

sealed interface CheckOutcome {
    /** The check was accepted as one of the machine's healthy baseline checks. */
    data class BaselineAdded(val machine: Machine, val have: Int, val need: Int) : CheckOutcome

    /** The check was compared with the machine's baseline. */
    data class Scored(
        val machine: Machine,
        val record: CheckRecord,
        val vibration: DriftResult,
        val sound: DriftResult,
    ) : CheckOutcome

    /** The recording could not be used. The machine is unchanged. */
    data class Rejected(val problems: List<Problem>) : CheckOutcome
}

/**
 * Turns one recording into a baseline check or a scored check for a machine. Pure: it returns a new
 * [Machine] and never modifies the one it is given.
 */
object CheckEngine {
    const val BASELINE_CHECKS = 3
    private const val NOTES_PER_CHANNEL = 2

    fun run(
        machine: Machine,
        input: RecordingInput,
        nowEpochMs: Long,
        thresholds: DriftThresholds = DriftThresholds(),
    ): CheckOutcome {
        val vib: ChannelResult
        val snd: ChannelResult
        val vibPipeline: VibrationPipeline
        val audioPipeline: AudioPipeline
        try {
            vibPipeline = vibrationPipeline(machine, input)
            audioPipeline = audioPipeline(machine, input)
            vib = vibPipeline.process(input.tSeconds, input.x, input.y, input.z)
            snd = audioPipeline.process(input.pcm)
        } catch (e: InvalidRecordingException) {
            return CheckOutcome.Rejected(listOf(Problem(e.reason.toCode(), null, e.message ?: e.reason.name)))
        } catch (e: IllegalArgumentException) {
            return CheckOutcome.Rejected(listOf(Problem(ProblemCode.INVALID_DATA, null, e.message ?: "invalid recording")))
        } catch (e: IllegalStateException) {
            // For example a band with no spectral bin, or stored settings that no longer match.
            return CheckOutcome.Rejected(listOf(Problem(ProblemCode.INVALID_DATA, null, e.message ?: "invalid state")))
        }

        val problems = vib.quality.issues.map { Problem(it.toCode(), Channel.VIBRATION, it.name) } +
            snd.quality.issues.map { Problem(it.toCode(), Channel.SOUND, it.name) }
        if (problems.isNotEmpty()) return CheckOutcome.Rejected(problems)

        return if (!machine.baselineComplete) {
            addBaselineCheck(machine, vibPipeline, audioPipeline, vib, snd)
        } else {
            score(machine, vib, snd, nowEpochMs, thresholds)
        }
    }

    private fun addBaselineCheck(
        machine: Machine,
        vibPipeline: VibrationPipeline,
        audioPipeline: AudioPipeline,
        vib: ChannelResult,
        snd: ChannelResult,
    ): CheckOutcome {
        // A baseline check that disagrees strongly with the earlier ones (machine off, a different
        // spot, a different state) must not become part of "normal".
        val inconsistent = ArrayList<Problem>()
        machine.vibration?.let {
            if (BaselineConsistency.isInconsistent(it.vectors, vib.profile.bandDb)) {
                inconsistent += Problem(ProblemCode.INCONSISTENT_BASELINE, Channel.VIBRATION, "differs from the earlier healthy checks")
            }
        }
        machine.sound?.let {
            if (BaselineConsistency.isInconsistent(it.vectors, snd.profile.bandDb)) {
                inconsistent += Problem(ProblemCode.INCONSISTENT_BASELINE, Channel.SOUND, "differs from the earlier healthy checks")
            }
        }
        if (inconsistent.isNotEmpty()) return CheckOutcome.Rejected(inconsistent)

        val vibBase = (machine.vibration ?: ChannelBaseline(
            analysisKey = vibPipeline.analysisKey,
            fs = vibPipeline.fs,
            segmentLength = vibPipeline.segmentLength,
            edgesHz = vibPipeline.plan.edgesHz.toList(),
            vectors = emptyList(),
        )).withVector(vib.profile.bandDb)
        val soundBase = (machine.sound ?: ChannelBaseline(
            analysisKey = audioPipeline.analysisKey,
            fs = audioPipeline.fs,
            segmentLength = audioPipeline.segmentLength,
            edgesHz = audioPipeline.plan.edgesHz.toList(),
            vectors = emptyList(),
        )).withVector(snd.profile.bandDb)
        val updated = machine.copy(vibration = vibBase, sound = soundBase)
        return CheckOutcome.BaselineAdded(updated, updated.baselineChecks, BASELINE_CHECKS)
    }

    private fun score(
        machine: Machine,
        vib: ChannelResult,
        snd: ChannelResult,
        nowEpochMs: Long,
        thresholds: DriftThresholds,
    ): CheckOutcome {
        val vibDrift = machine.vibration!!.toModel().score(vib.profile, thresholds)
        val soundDrift = machine.sound!!.toModel().score(snd.profile, thresholds)

        val status = when {
            vibDrift.signalLost && soundDrift.signalLost -> CheckStatus.SIGNAL_LOST
            else -> maxOf(vibDrift.status.toCheck(), soundDrift.status.toCheck())
        }
        val notes = (vibDrift.topChanges(NOTES_PER_CHANNEL).map { it to Channel.VIBRATION } +
            soundDrift.topChanges(NOTES_PER_CHANNEL).map { it to Channel.SOUND })
            .sortedByDescending { abs(it.first.z) }
            .map { (c, channel) -> ChangeNote(channel, c.lowHz, c.highHz, c.deltaDb) }
        val worst = if (vibDrift.score >= soundDrift.score) vibDrift else soundDrift

        val record = CheckRecord(
            atEpochMs = nowEpochMs,
            status = status,
            score = max(vibDrift.score, soundDrift.score),
            vibrationScore = vibDrift.score,
            soundScore = soundDrift.score,
            flatChange = worst.pattern == DriftPattern.OVERALL_LEVEL,
            notes = notes,
            baselineChecks = machine.baselineChecks,
        )
        return CheckOutcome.Scored(machine.copy(checks = machine.checks + record), record, vibDrift, soundDrift)
    }

    /** Rebuilds the exact analysis settings a machine's baseline was recorded with. */
    private fun vibrationPipeline(machine: Machine, input: RecordingInput): VibrationPipeline {
        val stored = machine.vibration
            ?: return VibrationPipeline.forNativeRate(Resampler.medianRateHz(input.tSeconds))
        return VibrationPipeline(stored.fs, stored.plan(), stored.segmentLength).also {
            check(it.analysisKey == stored.analysisKey) { "stored vibration settings do not match ${stored.analysisKey}" }
        }
    }

    private fun audioPipeline(machine: Machine, input: RecordingInput): AudioPipeline {
        val stored = machine.sound ?: return AudioPipeline.forSampleRate(input.audioRateHz)
        return AudioPipeline(input.audioRateHz, stored.plan(), stored.segmentLength).also {
            check(it.analysisKey == stored.analysisKey) { "stored sound settings do not match ${stored.analysisKey}" }
        }
    }

    private fun DriftStatus.toCheck(): CheckStatus = when (this) {
        DriftStatus.NORMAL -> CheckStatus.NORMAL
        DriftStatus.WATCH -> CheckStatus.WATCH
        DriftStatus.CHANGED -> CheckStatus.CHANGED
    }

    private fun QualityIssue.toCode(): ProblemCode = when (this) {
        QualityIssue.TOO_SHORT -> ProblemCode.TOO_SHORT
        QualityIssue.TOO_QUIET -> ProblemCode.TOO_QUIET
        QualityIssue.UNSTEADY -> ProblemCode.UNSTEADY
        QualityIssue.CLIPPING -> ProblemCode.CLIPPING
    }

    private fun InvalidReason.toCode(): ProblemCode = when (this) {
        InvalidReason.TOO_SHORT -> ProblemCode.TOO_SHORT
        InvalidReason.RATE_MISMATCH -> ProblemCode.RATE_MISMATCH
        InvalidReason.NON_FINITE, InvalidReason.BAD_TIMESTAMPS -> ProblemCode.INVALID_DATA
    }
}
