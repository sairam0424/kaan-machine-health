package app.kaan.domain

import java.text.BreakIterator

/** The rules for the name a person gives a machine. Pure, so the same rule can be tested without the app. */
object MachineNames {

    /** The longest machine name that is kept. The name field, a pasted name and the saved name all use this one number. */
    const val MAX_CHARS = 40

    /** Zero width joiner and non-joiner: they glue the letters around them into one shape (half forms, emoji sequences). */
    private const val ZERO_WIDTH_NON_JOINER = '\u200C'
    private const val ZERO_WIDTH_JOINER = '\u200D'

    /**
     * The virama (halant) of the Indic scripts. A letter that ends in one is the first half of a conjunct such as
     * "क्ष", so a cut right after it leaves a dangling half letter.
     */
    private const val VIRAMAS = "\u094D\u09CD\u0A4D\u0ACD\u0B4D\u0BCD\u0C4D\u0CCD\u0D4D\u0DCA"

    /**
     * [raw] cut to at most [maxChars] UTF-16 units, with no trimming: a typed trailing space is kept, so a person can
     * type a space and go on with the next word. The cut is made on a grapheme-cluster boundary, so it never leaves
     * half a character: not half of a surrogate pair (an emoji), not a letter without its vowel sign or accent, not
     * the first half of a Devanagari conjunct, and not a joiner with nothing after it. When even the first character
     * does not fit in [maxChars] the result is empty. The result is never longer than [maxChars].
     */
    fun cut(raw: String, maxChars: Int): String {
        require(maxChars > 0) { "maxChars must be positive, was $maxChars" }
        if (raw.length <= maxChars) return raw
        val boundaries = BreakIterator.getCharacterInstance()
        boundaries.setText(raw)
        var end = if (boundaries.isBoundary(maxChars)) maxChars else boundaries.preceding(maxChars)
        // The platform's boundary rules differ in age (Android's ICU against the JVM's own), and some older ones still
        // split before a vowel sign or after a virama, so the cut is checked again and stepped back until it is safe.
        while (end > 0 && splitsCharacter(raw, end)) {
            end = boundaries.preceding(end)
        }
        return raw.substring(0, end.coerceAtLeast(0))
    }

    /**
     * [raw] trimmed, cut to at most [maxChars] characters (see [cut]) and trimmed again, so a pasted long name can
     * never be saved and the cut never leaves a trailing space. The result may be empty: the caller then picks its
     * own default name.
     */
    fun capped(raw: String, maxChars: Int): String = cut(raw.trim(), maxChars).trim()

    /** True when ending the text at [end] would leave half of a character before it or the rest of one after it. */
    private fun splitsCharacter(text: String, end: Int): Boolean {
        val before = text[end - 1]
        val after = text[end]
        return (before.isHighSurrogate() && after.isLowSurrogate()) ||
            isJoiner(before) || before in VIRAMAS ||
            isJoiner(after) || isCombiningMark(after)
    }

    private fun isJoiner(c: Char): Boolean = c == ZERO_WIDTH_JOINER || c == ZERO_WIDTH_NON_JOINER

    /** A vowel sign, accent or other mark that belongs to the letter before it (Unicode categories Mn, Mc and Me). */
    private fun isCombiningMark(c: Char): Boolean = when (c.category) {
        CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK -> true
        else -> false
    }
}
