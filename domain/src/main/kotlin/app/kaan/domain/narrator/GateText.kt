package app.kaan.domain.narrator

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Text preparation for [Faithfulness]: one place that turns whatever a model wrote into a form the checks can trust.
 *
 * [normalise] compatibility-normalises (full-width and superscript digits become ordinary digits), turns the digits of every
 * script into ASCII digits, removes invisible format characters (zero-width spaces, soft hyphens) so they cannot split a
 * forbidden word, and drops thousands separators. [fold] then lower-cases and makes the common Devanagari spelling variants
 * equal: the nukta is removed, a chandrabindu becomes an anusvara, and a nasal consonant with a virama before a consonant
 * becomes an anusvara (सम्भावना, संभावना). Every check, and every list of words, goes through the same two steps.
 */
internal object GateText {
    private const val NUKTA = "\u093C"
    private val NASAL_BEFORE_CONSONANT = Regex("[\u0919\u091E\u0923\u0928\u092E]\u094D(?=[\u0915-\u0939])")
    private val THOUSANDS = Regex("""(\d),(\d{3})(?!\d)""")
    private val BIDI_CONTROLS = Regex("[\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]")
    private val DASHES_AND_SPACES = Regex("""[\s\u2010-\u2015\u2212-]+""")
    private val COMBINING_MARKS = Regex("\\p{Mn}+")

    fun normalise(text: String): String {
        val compat = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val out = StringBuilder(compat.length)
        // By code point, so characters outside the Basic Multilingual Plane (tag characters, mathematical digits) are read too.
        var i = 0
        while (i < compat.length) {
            val cp = compat.codePointAt(i)
            i += Character.charCount(cp)
            when {
                Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER.toInt() -> out.append('0' + Character.digit(cp, 10))
                Character.getType(cp) == Character.FORMAT.toInt() -> Unit
                else -> out.appendCodePoint(cp)
            }
        }
        return THOUSANDS.replace(out.toString(), "$1$2")
    }

    /** For word matching and number reading: lower case and the Devanagari spelling variants made equal. Call on [normalise]d text. */
    fun fold(normalised: String): String =
        NASAL_BEFORE_CONSONANT.replace(
            normalised.lowercase(Locale.ROOT).replace('\u2019', '\'').replace(NUKTA, "").replace('\u0901', '\u0902'),
            "\u0902",
        )

    /** A word from one of the word lists, folded exactly like the text it is matched against. */
    fun foldWord(word: String): String = fold(normalise(word))

    /** For matching English words: one space between words however they were separated, and no accents. Call on [fold]ed text. */
    fun plainEnglish(folded: String): String =
        COMBINING_MARKS.replace(Normalizer.normalize(folded, Normalizer.Form.NFKD), "").let { DASHES_AND_SPACES.replace(it, " ") }

    /** True when the raw text holds a bidirectional control, which could make the shown line read differently from the checked one. */
    fun hasBidiControl(raw: String): Boolean = BIDI_CONTROLS.containsMatchIn(raw)

    // ---- number fragments -------------------------------------------------------------------------------------------

    enum class Kind { RANGE, DB, HZ, BARE }

    /** A number in the text with what it is attached to. A range keeps both ends in [low] and [high]; others use [low]. */
    data class Fragment(val kind: Kind, val low: Double, val high: Double, val start: Int, val end: Int)

    private const val NUM = """\d+(?:\.\d+)?"""
    private const val HZ_UNIT = """(?:k?hz|k?hertz|kilohertz|हर्ट्ज)(?![a-z])"""
    private const val DB_UNIT = """(?:db|decibels?|डेसिबल|डीबी)(?![a-z])"""
    private const val SEPARATOR = """(?:-|[\u2010-\u2015\u2212~]|to|से|and|और)"""
    private val FRAGMENT = Regex(
        "($NUM)\\s*($HZ_UNIT)?\\s*$SEPARATOR\\s*($NUM)\\s*($HZ_UNIT)" +
            "|($NUM)\\s*-?\\s*$DB_UNIT" +
            "|($NUM)\\s*-?\\s*($HZ_UNIT)" +
            "|($NUM)",
    )

    /** Reads the fragments of [folded] text. */
    fun fragments(folded: String): List<Fragment> = FRAGMENT.findAll(folded).map { m ->
        val g = m.groups
        val end = m.range.last + 1
        when {
            g[1] != null -> {
                val scale = if (g[4]!!.value.startsWith("k")) 1000.0 else 1.0
                Fragment(Kind.RANGE, g[1]!!.value.toDouble() * scale, g[3]!!.value.toDouble() * scale, m.range.first, end)
            }
            g[5] != null -> Fragment(Kind.DB, g[5]!!.value.toDouble(), g[5]!!.value.toDouble(), m.range.first, end)
            g[6] != null -> {
                val v = g[6]!!.value.toDouble() * if (g[7]!!.value.startsWith("k")) 1000.0 else 1.0
                Fragment(Kind.HZ, v, v, m.range.first, end)
            }
            else -> Fragment(Kind.BARE, g[8]!!.value.toDouble(), g[8]!!.value.toDouble(), m.range.first, end)
        }
    }.toList()

    fun same(a: Double, b: Int): Boolean = abs(a - b) < 1e-9

    /** "9" for 9.0, "9.5" for 9.5: how a number appears in a problem code. */
    fun show(v: Double): String = if (v == floor(v)) v.toLong().toString() else v.toString()

    private val SENTENCE_END = Regex("""(?<!\d)\.(?!\d)|[।!?;\n|]""")

    /** Sentences of folded text; a full stop between digits (a decimal point) does not end one. */
    fun sentences(folded: String): List<String> = SENTENCE_END.split(folded).filter { it.isNotBlank() }
}
