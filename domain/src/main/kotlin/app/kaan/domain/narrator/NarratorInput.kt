package app.kaan.domain.narrator

import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceLevel
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One band that moved, in the same rounded numbers the fixed text shows: the range with `roundToInt`, the amount as
 * `%.0f` of the absolute value, the direction as a word. These are the only numbers a narrator may write.
 */
@Serializable
data class NarratorChange(val channel: String, val lowHz: Int, val highHz: Int, val direction: String, val db: Int)

/**
 * What a narrator is told: the detector's finished findings. Nothing in it is computed by a model, and the detector
 * (not the narrator) decides the status and the evidence level. [status] is `WATCH` or `CHANGED`; [evidence] is
 * `low`, `medium` or `strong`; [checksInARow] is 1 or 2.
 */
@Serializable
data class NarratorInput(
    val status: String,
    val evidence: String,
    val checksInARow: Int,
    val flatChange: Boolean,
    val changes: List<NarratorChange>,
) {
    companion object {
        const val MAX_CHANGES = 3

        /** The findings of a flagged check, or null when there is nothing to narrate (normal, no signal). */
        fun from(record: CheckRecord): NarratorInput? {
            if (record.status != CheckStatus.WATCH && record.status != CheckStatus.CHANGED) return null
            val level = record.evidence ?: EvidenceLevel.LOW
            return NarratorInput(
                status = record.status.name,
                evidence = when (level) {
                    EvidenceLevel.LOW -> "low"
                    EvidenceLevel.MEDIUM -> "medium"
                    EvidenceLevel.HIGH -> "strong"
                },
                checksInARow = if (level == EvidenceLevel.LOW) 1 else 2,
                flatChange = record.flatChange,
                changes = record.notes.take(MAX_CHANGES).map {
                    NarratorChange(
                        channel = if (it.channel == app.kaan.domain.Channel.VIBRATION) "vibration" else "sound",
                        lowHz = it.lowHz.roundToInt(),
                        highHz = it.highHz.roundToInt(),
                        direction = if (it.deltaDb > 0.0) "higher" else "lower",
                        db = String.format(Locale.US, "%.0f", abs(it.deltaDb)).toInt(),
                    )
                },
            )
        }
    }
}
