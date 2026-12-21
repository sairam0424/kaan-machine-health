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
    /** Which microphone source recorded [pcm]; a baseline is only comparable with the same source. */
    val audioSource: String = AudioPipeline.UNKNOWN_SOURCE,
)

enum class ProblemCode {
    TOO_SHORT, TOO_QUIET, UNSTEADY, CLIPPING, INVALID_DATA, RATE_MISMATCH,

    /** A baseline check differs so much from the earlier healthy checks that it cannot be the same machine state. */
    INCONSISTENT_BASELINE,

    /** The phone's accelerometer or microphone is too slow for Kaan. Repeating the check cannot help. */
    UNSUPPORTED_DEVICE,

    /** The analysis settings stored with the machine's baseline no longer match this recording (for example another microphone). */
    BASELINE_SETTINGS_CHANGED,

    /** The microphone returned only zeros: it is muted, in use by a call, or blocked. */
    MICROPHONE_BLOCKED,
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
        /** Show CHANGED only when an earlier recent check was also flagged. Calibration tools turn this off to see each check alone. */
        confirm: Boolean = true,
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
        } catch (e: SettingsMismatch) {
            return CheckOutcome.Rejected(listOf(Problem(ProblemCode.BASELINE_SETTINGS_CHANGED, e.channel, e.message.orEmpty())))
        } catch (e: InvalidRecordingException) {
            return CheckOutcome.Rejected(listOf(Problem(e.reason.toCode(), null, e.message ?: e.reason.name)))
        } catch (e: IllegalArgumentException) {
            return CheckOutcome.Rejected(listOf(Problem(ProblemCode.INVALID_DATA, null, e.message ?: "invalid recording")))
        } catch (e: IllegalStateException) {
            // For example a band with no spectral bin.
            return CheckOutcome.Rejected(listOf(Problem(ProblemCode.INVALID_DATA, null, e.message ?: "invalid state")))
        }

        val problems = vib.quality.issues.map { Problem(it.toCode(), Channel.VIBRATION, it.name) } +
            snd.quality.issues.map { Problem(it.toCode(), Channel.SOUND, it.name) }
        if (problems.isNotEmpty()) return CheckOutcome.Rejected(problems)

        return if (!machine.baselineComplete) {
            addBaselineCheck(machine, vibPipeline, audioPipeline, vib, snd, thresholds, nowEpochMs)
        } else {
            score(machine, vib, snd, nowEpochMs, thresholds, confirm)
        }
    }

    private fun addBaselineCheck(
        machine: Machine,
        vibPipeline: VibrationPipeline,
        audioPipeline: AudioPipeline,
        vib: ChannelResult,
        snd: ChannelResult,
        thresholds: DriftThresholds,
        nowEpochMs: Long,
    ): CheckOutcome {
        // A baseline check that disagrees strongly with the earlier ones (machine off, a different
        // spot, a different state) must not become part of "normal". The same thresholds apply as when scoring.
        val inconsistent = ArrayList<Problem>()
        machine.vibration?.let {
            if (BaselineConsistency.isInconsistent(it.vectors, vib.profile.bandDb, thresholds)) {
                inconsistent += Problem(ProblemCode.INCONSISTENT_BASELINE, Channel.VIBRATION, "differs from the earlier normal checks")
            }
        }
        machine.sound?.let {
            if (BaselineConsistency.isInconsistent(it.vectors, snd.profile.bandDb, thresholds)) {
                inconsistent += Problem(ProblemCode.INCONSISTENT_BASELINE, Channel.SOUND, "differs from the earlier normal checks")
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
        val updated = machine.copy(vibration = vibBase, sound = soundBase, baselineSinceEpochMs = nowEpochMs, historyBeforeBaseline = machine.checks.size)
        return CheckOutcome.BaselineAdded(updated, updated.baselineChecks, BASELINE_CHECKS)
    }

    /** Compares one check's band levels with the machine's baseline and returns the machine with the new record. Internal so the example machine uses exactly this scorer. */
    internal fun score(
        machine: Machine,
        vib: ChannelResult,
        snd: ChannelResult,
        nowEpochMs: Long,
        thresholds: DriftThresholds,
        confirm: Boolean = true,
    ): CheckOutcome {
        val vibDrift = machine.vibration!!.toModel().score(vib.profile, thresholds)
        val soundDrift = machine.sound!!.toModel().score(snd.profile, thresholds)

        val raw = when {
            vibDrift.signalLost && soundDrift.signalLost -> CheckStatus.SIGNAL_LOST
            else -> maxOf(vibDrift.status.toCheck(), soundDrift.status.toCheck())
        }
        val shown = if (confirm) Confirmation.apply(raw, machine.checks.lastOrNull(), nowEpochMs, machine.baselineSinceEpochMs) else Confirmation.Result(raw, false)
        // Only channels that actually changed are listed: ordinary scatter in a quiet channel is not
        // "what changed", and it would hide the case where only the microphone noticed something.
        val notes = (
            (if (vibDrift.status == DriftStatus.NORMAL) emptyList() else vibDrift.topChanges(NOTES_PER_CHANNEL))
                .map { it to Channel.VIBRATION } +
                (if (soundDrift.status == DriftStatus.NORMAL) emptyList() else soundDrift.topChanges(NOTES_PER_CHANNEL))
                    .map { it to Channel.SOUND }
            )
            .sortedByDescending { abs(it.first.z) }
            .map { (c, channel) -> ChangeNote(channel, c.lowHz, c.highHz, c.deltaDb) }
        val worst = if (vibDrift.score >= soundDrift.score) vibDrift else soundDrift
        val flat = worst.pattern == DriftPattern.OVERALL_LEVEL
        val repeated = Confirmation.confirms(machine.checks.lastOrNull(), nowEpochMs, machine.baselineSinceEpochMs)

        val record = CheckRecord(
            atEpochMs = nowEpochMs,
            status = shown.status,
            score = max(vibDrift.score, soundDrift.score),
            vibrationScore = vibDrift.score,
            soundScore = soundDrift.score,
            flatChange = flat,
            notes = notes,
            baselineChecks = machine.baselineChecks,
            awaitingConfirmation = shown.awaitingConfirmation,
            evidence = EvidenceStrength.levelOf(shown.status, vibDrift.status != DriftStatus.NORMAL, soundDrift.status != DriftStatus.NORMAL, flat, repeated),
        )
        return CheckOutcome.Scored(machine.copy(checks = machine.checks + record), record, vibDrift, soundDrift)
    }

    /** Rebuilds the exact analysis settings a machine's baseline was recorded with. */
    private fun vibrationPipeline(machine: Machine, input: RecordingInput): VibrationPipeline {
        // Teaching a normal needs a signal clearly above the sensor's noise; scoring a later check does not,
        // so that a machine that was switched off is recorded as such instead of being rejected.
        val gate = if (machine.baselineComplete) VibrationPipeline.DEFAULT_THRESHOLDS else VibrationPipeline.BASELINE_THRESHOLDS
        val stored = machine.vibration
            ?: return VibrationPipeline.forNativeRate(Resampler.medianRateHz(input.tSeconds), gate)
        return VibrationPipeline(stored.fs, stored.plan(), stored.segmentLength, thresholds = gate).also {
            if (it.analysisKey != stored.analysisKey) {
                throw SettingsMismatch(Channel.VIBRATION, "stored vibration settings ${stored.analysisKey} do not match ${it.analysisKey}")
            }
        }
    }

    private fun audioPipeline(machine: Machine, input: RecordingInput): AudioPipeline {
        val stored = machine.sound ?: return AudioPipeline.forSampleRate(input.audioRateHz, input.audioSource)
        return AudioPipeline(input.audioRateHz, stored.plan(), stored.segmentLength, source = input.audioSource).also {
            if (it.analysisKey != stored.analysisKey) {
                throw SettingsMismatch(Channel.SOUND, "stored sound settings ${stored.analysisKey} do not match ${it.analysisKey}")
            }
        }
    }

    /** The settings stored with a baseline cannot be rebuilt from this recording. */
    private class SettingsMismatch(val channel: Channel, message: String) : RuntimeException(message)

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
        QualityIssue.SILENT_INPUT -> ProblemCode.MICROPHONE_BLOCKED
        // Knocks and voices read as "keep steady / wait for a steadier moment"; stuck samples as "unusable data, try again".
        QualityIssue.DISTURBED -> ProblemCode.UNSTEADY
        QualityIssue.DROPOUT -> ProblemCode.INVALID_DATA
    }

    private fun InvalidReason.toCode(): ProblemCode = when (this) {
        InvalidReason.TOO_SHORT -> ProblemCode.TOO_SHORT
        InvalidReason.RATE_MISMATCH -> ProblemCode.RATE_MISMATCH
        InvalidReason.UNSUPPORTED_RATE -> ProblemCode.UNSUPPORTED_DEVICE
        InvalidReason.NON_FINITE, InvalidReason.BAD_TIMESTAMPS -> ProblemCode.INVALID_DATA
    }
}
