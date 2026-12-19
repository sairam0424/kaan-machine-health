package app.kaan.domain

import kotlinx.serialization.Serializable

/** How much evidence backs a flagged check. Not a probability: nothing here has been calibrated on real machines. */
@Serializable
enum class EvidenceLevel { LOW, MEDIUM, HIGH }

/**
 * A deterministic stand-in for "how sure is it": computed from what the detector saw, never written by a language model
 * (a model's own percentages are overconfident), and shown as a word together with the number it rests on: how many
 * checks in a row stand out, and how many of the two channels show it.
 *
 * - LOW: the first flagged check. One odd check is not a trend, however strong it looks.
 * - MEDIUM: it repeated, but only one channel shows it, or every frequency moved together (which pressing the phone differently can do).
 * - HIGH: it repeated, both vibration and sound show it, and it is not a flat shift.
 */
object EvidenceStrength {
    fun levelOf(
        status: CheckStatus,
        vibrationFlagged: Boolean,
        soundFlagged: Boolean,
        flatChange: Boolean,
        repeated: Boolean,
    ): EvidenceLevel? {
        if (status != CheckStatus.WATCH && status != CheckStatus.CHANGED) return null
        if (!repeated) return EvidenceLevel.LOW
        return if (vibrationFlagged && soundFlagged && !flatChange) EvidenceLevel.HIGH else EvidenceLevel.MEDIUM
    }

    /** One sentence for a flagged check: how strong the evidence that the machine changed is, and the counts it rests on. */
    fun line(record: CheckRecord, lang: Language): String? {
        val level = record.evidence ?: return null
        return when (lang) {
            Language.EN -> when (level) {
                EvidenceLevel.LOW -> "Evidence that it changed: low. 1 check stands out. No earlier check agrees with it yet."
                EvidenceLevel.MEDIUM -> "Evidence that it changed: medium. 2 checks in a row stand out, but " +
                    if (record.flatChange) "all frequencies moved together, which can be how the phone was held." else "only one of vibration and sound shows it."
                EvidenceLevel.HIGH -> "Evidence that it changed: strong. 2 checks in a row stand out, and both vibration and sound show it."
            }
            Language.HI -> when (level) {
                EvidenceLevel.LOW -> "बदलाव का प्रमाण: कम। 1 जाँच अलग दिखी और अभी तक किसी पिछली जाँच ने इससे सहमति नहीं जताई।"
                EvidenceLevel.MEDIUM -> "बदलाव का प्रमाण: मध्यम। लगातार 2 जाँचों में फ़र्क दिखा, लेकिन " +
                    if (record.flatChange) "सभी आवृत्तियाँ साथ बदलीं, जो फ़ोन पकड़ने के तरीके से भी हो सकता है।" else "कंपन और आवाज़ में से सिर्फ़ एक में दिखता है।"
                EvidenceLevel.HIGH -> "बदलाव का प्रमाण: मज़बूत। लगातार 2 जाँचों में फ़र्क दिखा, और कंपन तथा आवाज़ दोनों में दिखता है।"
            }
        }
    }
}
