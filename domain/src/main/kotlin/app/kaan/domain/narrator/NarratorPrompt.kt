package app.kaan.domain.narrator

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The exact texts a narrator is given and the reader of its reply. The student prompt is deliberately short and fixed: the
 * small on-device model is fine-tuned on this very text, so changing a word means training again.
 */
object NarratorPrompt {
    private val json = Json { encodeDefaults = true }

    private const val RULES =
        "Use only the numbers in the findings and write the strongest change with its Hz range and its dB. " +
            "Say it in one sentence: the channel, the Hz range, the dB, and whether it is higher or lower than this machine's normal. " +
            "Then say how many checks stand out: \"1 check stands out\" or \"2 checks in a row stand out\", as the findings say. " +
            "Never name a fault or a cause, and never give a percentage or a probability."

    /** Ways to word the same findings, so the teacher's texts do not all read alike. */
    val STYLES: List<String> = listOf(
        "Two short sentences: the verdict first, then the detail.",
        "One short paragraph that starts with the numbers.",
        "Plain, friendly words, as if speaking to a farmer who owns the machine.",
        "A short note a technician could paste into a job card.",
        "Start with what to do next, then say what changed.",
        "Three very short sentences.",
    )

    /** For constrained decoding: both languages are required and nothing else is allowed. */
    const val SCHEMA: String =
        """{"type":"object","properties":{"en":{"type":"string","minLength":1,"maxLength":420},"hi":{"type":"string","minLength":1,"maxLength":700}},"required":["en","hi"],"additionalProperties":false}"""

    private fun findings(input: NarratorInput): String = json.encodeToString(input)

    /** The prompt the on-device model is trained on and run with. */
    fun student(input: NarratorInput): String =
        "You explain one machine check to a mechanic. Reply only with JSON of the form {\"en\": \"...\", \"hi\": \"...\"}: " +
            "two or three short sentences in English and the same in Hindi (Devanagari). $RULES\n" +
            "Findings: ${findings(input)}"

    /** The prompt a larger hosted model writes training examples from. */
    fun teacher(input: NarratorInput, style: String): String =
        "You write short explanations of one machine check for a mechanic or the owner of a small machine in India. " +
            "The detector has already decided everything; you only put it into words. " +
            "Reply only with JSON of the form {\"en\": \"...\", \"hi\": \"...\"}: the same message in English and in simple Hindi written in Devanagari " +
            "(keep the units Hz and dB in Latin letters, and write numbers as ASCII digits). " +
            "$RULES Do not add any other number, not even a time or a count. " +
            "Meaning of the fields: status WATCH means a little different from this machine's normal and CHANGED means clearly different; " +
            "evidence low means this is the first check that stands out so it should be repeated, medium or strong means two checks in a row stand out, " +
            "and strong also means both vibration and sound show it; flatChange true means every frequency moved together, which pressing the phone " +
            "differently can also produce. Keep it under 60 words per language. Style: $style\n" +
            "Findings: ${findings(input)}"

    /** Reads a model's reply: tolerant of code fences and of words around the JSON, strict about the two strings. */
    fun parse(raw: String): NarratorOutput? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = try {
            Json.parseToJsonElement(raw.substring(start, end + 1)) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return null
        fun text(key: String): String? =
            (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
        val en = text("en") ?: return null
        val hi = text("hi") ?: return null
        return NarratorOutput(en, hi)
    }
}
