package app.kaan.domain

import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.BandPlan
import app.kaan.dsp.BaselineModel
import kotlinx.serialization.Serializable

/** The shape of an audio analysis key: aud-fs<rate>-seg<n>-trim<s>-<source>. */
private val AUDIO_KEY = Regex("^aud-fs\\d+-seg\\d+-trim[0-9.]+-(.+)$")

@Serializable
enum class MachineKind { PUMP, MOTOR, FAN, MILL, COMPRESSOR, OTHER }

@Serializable
enum class Channel { VIBRATION, SOUND }

/** NORMAL, WATCH and CHANGED compare a check with the machine's own baseline. SIGNAL_LOST means no machine signal was found. */
@Serializable
enum class CheckStatus { NORMAL, WATCH, CHANGED, SIGNAL_LOST }

/** What was read off the motor nameplate. Free text because plates vary widely. */
@Serializable
data class Nameplate(
    val make: String? = null,
    val power: String? = null,
    val rpm: String? = null,
    val rawText: String? = null,
)

/**
 * The healthy checks recorded for one channel of one machine, with the exact analysis settings
 * they were made with. Later checks must be analysed with the same settings, so these are stored.
 */
@Serializable
data class ChannelBaseline(
    val analysisKey: String,
    val fs: Double,
    val segmentLength: Int,
    val edgesHz: List<Double>,
    val vectors: List<List<Double>>,
) {
    val checks: Int get() = vectors.size

    /**
     * The microphone source this sound baseline was recorded with, or null when the key names none
     * (a vibration baseline, an older key, or "unknown"). A later check must use the same source.
     */
    val audioSource: String?
        get() = AUDIO_KEY.matchEntire(analysisKey)?.groupValues?.get(1)?.takeIf { it != AudioPipeline.UNKNOWN_SOURCE }

    fun plan(): BandPlan = BandPlan(edgesHz.toDoubleArray())

    fun withVector(bandDb: DoubleArray): ChannelBaseline = copy(vectors = vectors + listOf(bandDb.toList()))

    fun toModel(): BaselineModel =
        BaselineModel.fromVectors(plan(), analysisKey, vectors.map { it.toDoubleArray() })
}

@Serializable
data class ChangeNote(
    val channel: Channel,
    val lowHz: Double,
    val highHz: Double,
    /** Positive means louder or stronger than this machine's baseline. */
    val deltaDb: Double,
)

@Serializable
data class CheckRecord(
    val atEpochMs: Long,
    val status: CheckStatus,
    /** 1.0 is the CHANGED line (see DriftResult.score); the larger of the two channels. */
    val score: Double,
    val vibrationScore: Double = 0.0,
    val soundScore: Double = 0.0,
    /** True when every band moved about the same, which is often how pressing the phone differently looks. */
    val flatChange: Boolean = false,
    val notes: List<ChangeNote> = emptyList(),
    val baselineChecks: Int = 0,
    /**
     * True when the check differed enough to be CHANGED but no recent earlier check had been flagged, so it is shown
     * as WATCH until a repeat agrees. One odd check is not a trend.
     */
    val awaitingConfirmation: Boolean = false,
    /** How much evidence backs a flagged check (see [EvidenceStrength]); null for NORMAL and SIGNAL_LOST. Not a probability. */
    val evidence: EvidenceLevel? = null,
)

@Serializable
data class Machine(
    val id: String,
    val name: String,
    val kind: MachineKind,
    val createdAtEpochMs: Long,
    val notes: String = "",
    val nameplate: Nameplate? = null,
    val vibration: ChannelBaseline? = null,
    val sound: ChannelBaseline? = null,
    val checks: List<CheckRecord> = emptyList(),
    /** Version of the stored layout, so a later app version can migrate older files instead of failing to read them. */
    val schemaVersion: Int = SCHEMA_VERSION,
    /** True for the built-in example machine: its history is illustrative, not a recording. */
    val isSample: Boolean = false,
    /**
     * When the machine's current baseline was completed (the time of its latest baseline check). A flagged check made
     * against an earlier, discarded baseline cannot confirm a new one. Zero for machines saved before this existed.
     */
    val baselineSinceEpochMs: Long = 0L,
    /**
     * How many checks the history held when the current normal was started: the checks before that index were scored against
     * an older, discarded normal. Set the moment the normal is forgotten and again at every baseline check. It is a position,
     * not a time, so a phone clock that is set back cannot hide new checks or revive old ones. -1 for machines saved before
     * this existed: they fall back to comparing check times with [baselineSinceEpochMs] (see [withCheck]).
     */
    val historyBeforeBaseline: Int = -1,
) {
    /** Forget the learned normal (history is kept) so the machine can be taught again, for example after a repair. */
    fun withoutBaseline(): Machine = copy(vibration = null, sound = null, historyBeforeBaseline = checks.size)

    /**
     * The machine with [record] added at the end of its history. A file with no [historyBeforeBaseline] judges checks by time,
     * so a check made with the phone clock set back before the learning time would be hidden: such a file gets its position
     * here, at the moment it would matter.
     */
    fun withCheck(record: CheckRecord): Machine {
        val added = copy(checks = checks + record)
        val isHidden = historyBeforeBaseline < 0 && record.atEpochMs < baselineSinceEpochMs
        return if (isHidden) added.copy(historyBeforeBaseline = checks.size - currentChecks.size) else added
    }

    /** Number of accepted baseline checks (the smaller of the two channels). */
    val baselineChecks: Int get() = minOf(vibration?.checks ?: 0, sound?.checks ?: 0)

    val baselineComplete: Boolean get() = baselineChecks >= CheckEngine.BASELINE_CHECKS

    /**
     * The checks that were scored against the CURRENT normal. "Learn normal again" keeps the whole history, but a check made
     * against the discarded normal is no longer how the machine is now: every screen that says how the machine is now (the
     * home line, the cards, the trend, the shared record) reads this, and only the History list shows all of [checks].
     */
    val currentChecks: List<CheckRecord>
        get() = when {
            historyBeforeBaseline >= 0 -> checks.drop(historyBeforeBaseline)
            // An older file with no normal at all (reset in the older app, not yet taught again) has no current answer.
            vibration == null && sound == null -> emptyList()
            else -> checks.filter { it.atEpochMs >= baselineSinceEpochMs }
        }

    /** The machine's latest check against the current normal, or null when none has been scored since it was learned. */
    val currentCheck: CheckRecord? get() = currentChecks.lastOrNull()

    init {
        require(ID_PATTERN.matches(id)) { "machine id may only contain letters, digits, '-' and '_'" }
    }

    companion object {
        const val SCHEMA_VERSION = 1
        val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
