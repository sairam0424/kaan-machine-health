package app.kaan.domain

import kotlinx.serialization.Serializable
import java.util.Locale

/** How much evidence backs a flagged check. Not a probability: nothing here has been calibrated on real machines. */
@Serializable
enum class EvidenceLevel { LOW, MEDIUM, HIGH }

/**
 * A deterministic stand-in for "how sure is it": computed from what the detector saw, never written by a language model
 * (a model's own percentages are overconfident), and shown as a word together with the number it rests on.
 *
 * - LOW: the first flagged check. One odd check is not a trend, however strong it looks.
 * - MEDIUM: it repeated, but only one channel shows it, or every frequency moved together (which pressing the phone differently can do).
 * - HIGH: it repeated, both vibration and sound show it, and it is not a flat shift.
 */
object EvidenceStrength {
    /** About the WATCH line in units of the CHANGED line (see DriftResult.score); a channel at or above it counts as flagged. */
    const val FLAGGED_SCORE = 0.65

    fun levelOf(
        status: CheckStatus,
        vibrationScore: Double,
        soundScore: Double,
        flatChange: Boolean,
        repeated: Boolean,
    ): EvidenceLevel? {
        if (status != CheckStatus.WATCH && status != CheckStatus.CHANGED) return null
        if (!repeated) return EvidenceLevel.LOW
        val both = vibrationScore >= FLAGGED_SCORE && soundScore >= FLAGGED_SCORE
        return if (both && !flatChange) EvidenceLevel.HIGH else EvidenceLevel.MEDIUM
    }

    /** One sentence for a flagged check: the level, and how many times the "clearly different" line the check reached. */
    fun line(record: CheckRecord, lang: Language): String? {
        val level = record.evidence ?: return null
        val times = String.format(Locale.US, "%.1f", record.score)
        return when (lang) {
            Language.EN -> when (level) {
                EvidenceLevel.LOW -> "Evidence: low. One check so far, at $times times the line for \u201Cclearly different\u201D."
                EvidenceLevel.MEDIUM -> "Evidence: medium. It repeated, at $times times the line for \u201Cclearly different\u201D, but " +
                    if (record.flatChange) "all frequencies moved together, which can be how the phone was held." else "only one of vibration and sound shows it."
                EvidenceLevel.HIGH -> "Evidence: strong. It repeated, and both vibration and sound show it, at $times times the line for \u201Cclearly different\u201D."
            }
            Language.HI -> when (level) {
                EvidenceLevel.LOW -> "प्रमाण: कम। अब तक एक ही जाँच, \u201Cसाफ़ अलग\u201D रेखा से $times गुना।"
                EvidenceLevel.MEDIUM -> "प्रमाण: मध्यम। बदलाव दोहराया, \u201Cसाफ़ अलग\u201D रेखा से $times गुना, लेकिन " +
                    if (record.flatChange) "सभी आवृत्तियाँ साथ बदलीं, जो फ़ोन पकड़ने के तरीके से भी हो सकता है।" else "कंपन और आवाज़ में से सिर्फ़ एक में दिखता है।"
                EvidenceLevel.HIGH -> "प्रमाण: मज़बूत। बदलाव दोहराया, और कंपन तथा आवाज़ दोनों में दिखता है, \u201Cसाफ़ अलग\u201D रेखा से $times गुना।"
            }
        }
    }
}
