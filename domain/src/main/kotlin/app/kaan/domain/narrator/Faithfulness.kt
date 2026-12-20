package app.kaan.domain.narrator

import app.kaan.domain.narrator.GateText.Kind
import app.kaan.domain.narrator.GateText.same
import app.kaan.domain.narrator.GateText.show

/** The two-language text a narrator returns. */
data class NarratorOutput(val en: String, val hi: String)

data class Limits(val maxEnChars: Int, val maxHiChars: Int) {
    companion object {
        val DEFAULT = Limits(420, 700)
        val NONE = Limits(Int.MAX_VALUE, Int.MAX_VALUE)
    }
}

/** [problems] are stable short codes (for example `extra-number:en:5`), so a run can be summarised by counting them. */
data class FaithfulnessReport(val problems: List<String>) {
    val ok: Boolean get() = problems.isEmpty()
}

/**
 * The gate that decides whether text a model wrote may be shown. It is deterministic code, not another model, and it errs
 * towards refusing: a refused text is replaced by the fixed template, so a false alarm costs only the nicer wording.
 *
 * What it checks, in both languages, on text folded to one spelling (see [GateText]):
 *  - Numbers are read as labelled fragments, not as a bag of digits. A range (`20-28 Hz`, `20 Hz to 28 Hz`, `between 20 and
 *    28 hertz`, `1-2 kHz`) must be one of the findings' ranges, a dB figure one of their dB values, and a bare number is
 *    allowed only as the count of checks, directly in front of the word check (or जाँच).
 *  - A sentence that names a change names exactly one, and in that sentence its own dB, its own channel word and its own
 *    direction word must appear, with no word of the other channel, no opposite direction word (apart from a phrase such as
 *    "lower frequency range") and no negation. The strongest change must be stated this way.
 *  - Fault, cause, stop-the-machine, reassurance, certainty and probability words are refused (a list: other wording of the
 *    same idea is not caught), as are intensity words that the status does not support, strength words that the evidence
 *    level does not support, spelled-out numbers in English, English words in the Hindi field, letters of other scripts in
 *    either field, and bidirectional control characters.
 *
 * It does not prove the text is true: it narrows what a model can say about the numbers, units, direction and channel of
 * the findings, and removes the commonest ways of saying something else.
 */
object Faithfulness {
    private val NUMBER = Regex("""\d+(?:\.\d+)?""")
    private val DEVANAGARI = '\u0900'..'\u097F'

    private val FORBIDDEN_EN = listOf(
        "fault", "failure", "fail", "will fail", "going to fail", "broken", "damag", "cause is", "defect", "malfunction", "breakdown",
        "no need to worry", "safe", "probab", "likely", "chance", "percent", "%",
        "caus", "due to", "because of", "the reason", "reason is", "stop the", "stop using", "stop it", "shut down", "shutdown",
        "shut off", "turn off", "turn it off", "switch off the", "switch it off", "power off", "do not run", "don't run",
        "keep running", "unsafe", "danger", "urgent", "immediately", "healthy", "no problem", "nothing wrong", "nothing is wrong",
        "nothing to worry", "worry", "serious", "worn", "wear", "crack", "a leak", "leaking", "replace", "repair", "risk",
        "likelihood", "maybe", "perhaps", "possibly", "possibility", "definite", "certainly", "certainty", "is certain", "be certain",
        "certain that", "certain to", "confirmed",
        "guarantee", "proven", "in good condition", "all fine", "is fine", "looks fine", "is ok", "okay", "problem", "issue",
        "trouble", "concern", "misalign", "imbalanc", "overheat", "abnormal", "unusual", "indicates", "suggests", "points to",
        "sign of", "is loose", "are loose",
    ).map { it to Regex("(?<![a-z])" + Regex.escape(it)) }

    /** Intensity words that overstate a WATCH ("a little different") and words that understate a CHANGED ("clearly different"). */
    private val FORBIDDEN_WATCH_EN = listOf("clearly", "significant", "major", "severe", "critical", "huge", "sharp", "dramatic", "alarming")
        .map { it to Regex("(?<![a-z])" + Regex.escape(it)) }
    private val FORBIDDEN_CHANGED_EN = listOf("slight", "minor", "a little", "barely", "tiny")
        .map { it to Regex("(?<![a-z])" + Regex.escape(it)) }

    private val FORBIDDEN_HI = listOf(
        "खराब", "खराबी", "टूट", "दोष", "विफल", "फेल", "संभावना", "प्रतिशत", "%",
        "कारण", "वजह", "तुरंत", "खतरा", "खतरनाक", "सुरक्षित", "चिंता", "समस्या", "ठीक है", "ठीक नहीं", "ठीक नही", "ठीक नहि", "शायद", "संभव", "फीसदी", "घिस",
        "निश्चित", "पुष्टि", "गारंटी", "रिसाव है", "रिसाव हो", "दरार", "मरम्मत", "बंद करें", "बंद कर दें", "बंद कीजिए", "बंद करना",
        "रोक दें", "रोकें", "रुकें", "चलाते रहें", "चलाना जारी", "गड़बड़", "दिक्कत", "परेशानी", "बिगड़", "नुकसान",
    ).map { it to GateText.foldWord(it) }

    private val SPELLED_NUMBER = Regex(
        """\b(two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|zero|hundred|thousand|twice|thrice|double|triple|half|once|single|second|third)\b""",
    )
    private val SPELLED_ONE_BEFORE_UNIT = Regex("""\bone\s+(?:db|decibels?|hz|hertz|khz|kilohertz)\b""")
    private val SPELLED_COUNT_LEFTOVER = Regex("""\bone\s+(?:consecutive\s+)?(?:checks?|readings?)\b""")
    private val SPELLED_ONE_BEFORE_CHECK = Regex("""\bone\s+(?=(?:consecutive\s+)?checks?\b)""")
    private val SPELLED_TWO_BEFORE_CHECK = Regex("""\btwo\s+(?=(?:consecutive\s+)?checks?\b)""")
    private val STRONG_EN = Regex("""\bstrong(ly)?\b""")
    private val STRONG_HI = GateText.foldWord("मज़बूत")

    private const val D = "\u0900-\u097F"
    private val FREQUENCY_PHRASE = Regex("""\b(lower|higher|upper)\s+(frequency|frequencies|range|ranges|band|bands|end|part|pitch)\b""")
    private val EN_HIGHER = Regex("""\b(higher|above|louder|increased?|increases|increasing|rises?|risen|rising|stronger|greater|up|more|over|elevated|raised|bigger|larger|climbed)\b""")
    private val EN_LOWER = Regex("""\b(lower|below|quieter|decreased?|decreases|decreasing|dropped|drops?|fallen|falls?|weaker|less|reduced?|down|under|smaller|shallower)\b""")
    private val HI_HIGHER = Regex("(?<![$D])(ज्यादा|अधिक|ऊंचा|ऊपर|बढ|बडा|तेज)")
    private val HI_LOWER = Regex("(?<![$D])(कम(?![$D])|कमी|घट|नीचे|नीचा|धीमा|कमजोर)")
    private val EN_NEGATION = Regex("""\b(not|no|never|without|nor|cannot)\b|n't\b""")
    private val HI_NEGATION = Regex("(?<![$D])(नहीं|नही|नहि|ना|न|मत|बिना)(?![$D])")

    private val EN_VIBRATION = Regex("""\b(vibrations?|vibrating|shakes?|shaking)\b""")
    private val EN_SOUND = Regex("""\b(sounds?|noise|audio|microphone)\b""")
    private val HI_VIBRATION = Regex("कंपन")
    private val HI_SOUND = Regex("आवाज|ध्वनि|शोर|माइक्रोफोन|माइक")

    /** A count is a number directly in front of the word check ("2 checks in a row", "लगातार 2 जाँचों"). */
    private val COUNT_PHRASE = Regex("""^\s*(?:consecutive\s+|successive\s+)?(?:checks?|जांच)""")
    private val LATIN_WORD = Regex("[A-Za-z]+")
    private val LATIN_ALLOWED_IN_HINDI = setOf("hz", "khz", "db", "kaan")
    private val DEVANAGARI_DIGITS = '\u0966'..'\u096F'
    private val ARABIC_INDIC_DIGITS = '\u0660'..'\u0669'

    /** The numbers in [text], with the digits of any script turned into ASCII digits: "२०-२८" gives 20 and 28. */
    fun numbersIn(text: String): List<String> = NUMBER.findAll(GateText.normalise(text)).map { it.value }.toList()

    /** Text far beyond any limit is refused by size alone, before any pattern is run on it. */
    private const val MAX_CHARS_READ = 5_000

    fun check(input: NarratorInput, output: NarratorOutput, limits: Limits = Limits.DEFAULT): FaithfulnessReport {
        val tooLong = listOfNotNull(
            "length:en".takeIf { output.en.length > MAX_CHARS_READ },
            "length:hi".takeIf { output.hi.length > MAX_CHARS_READ },
        )
        if (tooLong.isNotEmpty()) return FaithfulnessReport(tooLong)
        val problems = ArrayList<String>()
        val en = GateText.fold(GateText.normalise(output.en))
        val hi = GateText.fold(GateText.normalise(output.hi))
        for ((lang, raw, folded) in listOf(Triple("en", output.en, en), Triple("hi", output.hi, hi))) {
            if (raw.isBlank()) problems += "empty:$lang"
            if (GateText.hasBidiControl(raw)) problems += "bidi-control:$lang"
            problems += numberProblems(lang, folded, input)
        }
        problems += forbiddenProblems(en, hi, input)
        problems += languageProblems(output, en, hi)

        if (output.en.length > limits.maxEnChars) problems += "length:en"
        if (output.hi.length > limits.maxHiChars) problems += "length:hi"
        problems += uniformDirectionProblems(input, en)
        return FaithfulnessReport(problems.distinct())
    }

    // ---- numbers, sentence by sentence ------------------------------------------------------------------------------

    private fun NarratorChange.hasRange(f: GateText.Fragment) = f.kind == Kind.RANGE && same(f.low, lowHz) && same(f.high, highHz)

    private fun NarratorChange.isNamedBy(fragments: List<GateText.Fragment>): Boolean =
        fragments.any { hasRange(it) } ||
            (fragments.any { it.kind == Kind.HZ && same(it.low, lowHz) } && fragments.any { it.kind == Kind.HZ && same(it.low, highHz) })

    /** Spelled-out counts that equal the real count, directly in front of the word check, are read as digits ("one check"). */
    private fun withSpelledCount(text: String, input: NarratorInput): String = when (input.checksInARow) {
        1 -> SPELLED_ONE_BEFORE_CHECK.replace(text, "1 ")
        2 -> SPELLED_TWO_BEFORE_CHECK.replace(text, "2 ")
        else -> text
    }

    private fun numberProblems(lang: String, folded: String, input: NarratorInput): List<String> {
        val text = withSpelledCount(folded, input)
        val out = ArrayList<String>()
        val all = GateText.fragments(text)

        for (f in all) {
            val allowed = when (f.kind) {
                Kind.RANGE -> input.changes.any { it.hasRange(f) }
                Kind.DB -> input.changes.any { same(f.low, it.db) }
                Kind.HZ -> input.changes.any { same(f.low, it.lowHz) || same(f.low, it.highHz) }
                Kind.BARE -> same(f.low, input.checksInARow) && COUNT_PHRASE.containsMatchIn(text.substring(f.end))
            }
            if (!allowed) out += "extra-number:$lang:" + if (f.kind == Kind.RANGE) "${show(f.low)}-${show(f.high)}" else show(f.low)
        }

        val strongest = input.changes.firstOrNull()
        if (strongest != null) {
            out += missingNumbers(lang, strongest, all)
            out += sentenceProblems(lang, text, input, strongest, hasMissing = out.any { it.startsWith("missing-number:$lang") })
        }
        return out
    }

    private fun missingNumbers(lang: String, strongest: NarratorChange, all: List<GateText.Fragment>): List<String> {
        val out = ArrayList<String>()
        if (!strongest.isNamedBy(all)) {
            out += "missing-number:$lang:${strongest.lowHz}"
            if (strongest.highHz != strongest.lowHz) out += "missing-number:$lang:${strongest.highHz}"
        }
        if (all.none { it.kind == Kind.DB && same(it.low, strongest.db) }) out += "missing-number:$lang:${strongest.db}"
        return out
    }

    /** Every sentence that names a change is checked on its own, because a pairing cannot be read across sentences. */
    private fun sentenceProblems(lang: String, text: String, input: NarratorInput, strongest: NarratorChange, hasMissing: Boolean): List<String> {
        val out = ArrayList<String>()
        var strongestStated = false
        for (sentence in GateText.sentences(text)) {
            val fragments = GateText.fragments(sentence)
            val named = input.changes.filter { it.isNamedBy(fragments) }.distinctBy { it.lowHz to it.highHz }
            if (named.isEmpty()) continue
            if (named.size > 1) {
                out += "multi-range:$lang"
                continue
            }
            val change = named.single()
            val dbs = fragments.filter { it.kind == Kind.DB }
            for (f in dbs) if (!same(f.low, change.db)) out += "number-mismatch:$lang:${show(f.low)}"
            val dbStated = dbs.any { same(it.low, change.db) }
            if (!dbStated) out += "missing-number:$lang:${change.db}"

            val own = ChannelWords.has(lang, sentence, change.channel)
            val other = ChannelWords.has(lang, sentence, if (change.channel == "vibration") "sound" else "vibration")
            if (other || !own) out += "channel:$lang"

            val words = DirectionWords.of(lang, sentence)
            val opposite = if (change.direction == "higher") "lower" else "higher"
            if (words.has(opposite)) out += "direction-mismatch:$lang"
            if (!words.has(change.direction)) out += "direction-missing:$lang"
            if (negated(lang, sentence)) out += "negation:$lang"

            if (change == strongest && dbStated && own && !other && words.has(change.direction) && !words.has(opposite)) strongestStated = true
        }
        if (!strongestStated && !hasMissing && out.none { it.endsWith(":$lang") && it.startsWith("multi-range") }) out += "strongest-unstated:$lang"
        return out
    }

    private fun negated(lang: String, sentence: String) =
        if (lang == "en") EN_NEGATION.containsMatchIn(sentence) else HI_NEGATION.containsMatchIn(sentence)

    private class DirectionWords(private val higher: Boolean, private val lower: Boolean) {
        fun has(direction: String) = if (direction == "higher") higher else lower

        companion object {
            fun of(lang: String, sentence: String): DirectionWords {
                if (lang == "en") {
                    val words = FREQUENCY_PHRASE.replace(GateText.plainEnglish(sentence), " ")
                    return DirectionWords(EN_HIGHER.containsMatchIn(words), EN_LOWER.containsMatchIn(words))
                }
                return DirectionWords(HI_HIGHER.containsMatchIn(sentence), HI_LOWER.containsMatchIn(sentence))
            }
        }
    }

    private object ChannelWords {
        fun has(lang: String, sentence: String, channel: String): Boolean = when {
            lang == "en" && channel == "vibration" -> EN_VIBRATION.containsMatchIn(sentence)
            lang == "en" -> EN_SOUND.containsMatchIn(sentence)
            channel == "vibration" -> HI_VIBRATION.containsMatchIn(sentence)
            else -> HI_SOUND.containsMatchIn(sentence)
        }
    }

    // ---- words ------------------------------------------------------------------------------------------------------

    private fun forbiddenProblems(enFolded: String, hiFolded: String, input: NarratorInput): List<String> {
        val out = ArrayList<String>()
        val en = GateText.plainEnglish(enFolded)
        val hiAsEnglish = GateText.plainEnglish(hiFolded)
        for ((word, pattern) in FORBIDDEN_EN) {
            if (pattern.containsMatchIn(en)) out += "forbidden:en:$word"
            // English words written inside the Hindi field must not slip past the English list.
            if (pattern.containsMatchIn(hiAsEnglish)) out += "forbidden:hi:$word"
        }
        for ((word, folded) in FORBIDDEN_HI) if (folded in hiFolded) out += "forbidden:hi:$word"

        val statusWords = if (input.status == "CHANGED") FORBIDDEN_CHANGED_EN else FORBIDDEN_WATCH_EN
        for ((word, pattern) in statusWords) if (pattern.containsMatchIn(en)) out += "forbidden:en:$word"

        val counted = withSpelledCount(en, input)
        for (match in SPELLED_NUMBER.findAll(counted)) out += "spelled-number:en:${match.value}"
        if (SPELLED_COUNT_LEFTOVER.containsMatchIn(counted) || SPELLED_ONE_BEFORE_UNIT.containsMatchIn(counted)) out += "spelled-number:en:one"
        if (input.evidence != "strong") {
            if (STRONG_EN.containsMatchIn(en)) out += "strength:en"
            if (STRONG_HI in hiFolded) out += "strength:hi"
        }
        return out
    }

    private fun languageProblems(output: NarratorOutput, enFolded: String, hiFolded: String): List<String> {
        val out = ArrayList<String>()
        if (output.en.any { it in DEVANAGARI }) out += "language:en-has-devanagari"
        if (output.hi.isNotBlank() && output.hi.none { it in DEVANAGARI }) out += "language:hi-has-no-devanagari"

        for (cp in enFolded.codePoints().filter { Character.isLetter(it) }.distinct().toArray()) {
            val script = Character.UnicodeScript.of(cp)
            when {
                cp in 'a'.code..'z'.code || script == Character.UnicodeScript.DEVANAGARI -> Unit
                script == Character.UnicodeScript.LATIN -> out += "language:en-non-ascii"
                else -> out += "language:en-script:$script"
            }
        }
        for (script in hiFolded.codePoints().filter { Character.isLetter(it) }.toArray().map { Character.UnicodeScript.of(it) }.toSet()) {
            if (script != Character.UnicodeScript.DEVANAGARI && script != Character.UnicodeScript.LATIN) out += "language:hi-script:$script"
        }
        for (word in LATIN_WORD.findAll(hiFolded).map { it.value }.distinct()) {
            if (word !in LATIN_ALLOWED_IN_HINDI) out += "language:hi-latin:$word"
        }
        return out
    }

    /** When every change goes the same way, the English may not say the opposite without ever saying the right word. */
    private fun uniformDirectionProblems(input: NarratorInput, enFolded: String): List<String> {
        val directions = input.changes.map { it.direction }.toSet()
        if (directions.size != 1) return emptyList()
        val words = DirectionWords.of("en", enFolded)
        val direction = directions.single()
        val opposite = if (direction == "higher") "lower" else "higher"
        return if (words.has(opposite) && !words.has(direction)) listOf("direction:en") else emptyList()
    }
}
