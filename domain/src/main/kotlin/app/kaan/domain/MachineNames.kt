package app.kaan.domain

/** The rules for the name a person gives a machine. Pure, so the same rule can be tested without the app. */
object MachineNames {

    /**
     * [raw] trimmed, cut to at most [maxChars] characters and trimmed again, so a pasted long name can never be saved
     * and the cut never leaves a trailing space. The cut never splits a surrogate pair (an emoji), which would leave
     * half a character. The result may be empty: the caller then picks its own default name.
     */
    fun capped(raw: String, maxChars: Int): String {
        require(maxChars > 0) { "maxChars must be positive, was $maxChars" }
        val trimmed = raw.trim()
        if (trimmed.length <= maxChars) return trimmed
        val cut = if (trimmed[maxChars - 1].isHighSurrogate()) maxChars - 1 else maxChars
        return trimmed.take(cut).trim()
    }
}
