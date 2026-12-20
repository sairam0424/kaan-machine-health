package app.kaan.domain.narrator

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

/**
 * Judges one line of a teacher (or student) output file: `{"id", "input", "teacher", "raw"}` where `raw` is the model's
 * reply to the scenario's prompt. The verdict never trusts the file: the split is worked out again from the findings, and
 * the prompt in a kept example is rebuilt from the findings, so a mislabelled or edited file cannot leak held-out
 * findings into training or change what the student is taught to answer.
 *
 * A line that cannot be read gives the problem `bad-line` instead of an exception, so one bad line never stops a run.
 */
object NarratorReplyChecker {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * [problems] are [Faithfulness] codes plus `bad-line`, `no-reply` and `not-json`; empty means the reply passed.
     * [keptLine] is a chat-format training example, present only for a passing reply whose findings are not in the test split.
     */
    data class Checked(
        val id: String,
        val teacher: String,
        val split: Split?,
        val problems: List<String>,
        val keptLine: String?,
        /** Names the findings behind the reply (the id and the findings themselves), so two seeds that reuse an id are not taken for repeats. */
        val scenarioKey: String = id,
    ) {
        val passed: Boolean get() = problems.isEmpty()
    }

    fun check(line: String): Checked {
        val obj = parseObject(line) ?: return badLine("?", UNKNOWN_TEACHER)
        val id = text(obj, "id") ?: "?"
        val teacher = text(obj, "teacher") ?: UNKNOWN_TEACHER
        val input = readInput(obj) ?: return badLine(id, teacher)
        // Findings that cannot even be grouped (an empty channel name, say) are as unreadable as invalid JSON.
        val split = try {
            NarratorScenarios.splitOf(NarratorScenarios.familyOf(input))
        } catch (e: Exception) {
            return badLine(id, teacher)
        }
        val key = "$id#${input.hashCode()}"

        val raw = text(obj, "raw") ?: return Checked(id, teacher, split, listOf("no-reply"), null, key)
        val output = NarratorPrompt.parse(raw) ?: return Checked(id, teacher, split, listOf("not-json"), null, key)
        val problems = Faithfulness.check(input, output).problems
        val kept = if (problems.isEmpty() && split != Split.TEST) chatLine(id, split, teacher, input, output) else null
        return Checked(id, teacher, split, problems, kept, key)
    }

    private fun parseObject(line: String): JsonObject? =
        try {
            json.parseToJsonElement(line) as? JsonObject
        } catch (e: Exception) {
            null
        }

    private fun readInput(obj: JsonObject): NarratorInput? =
        try {
            obj["input"]?.let { json.decodeFromJsonElement<NarratorInput>(it) }
        } catch (e: Exception) {
            null
        }

    private fun text(obj: JsonObject, key: String): String? =
        (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun badLine(id: String, teacher: String) = Checked(id, teacher, null, listOf("bad-line"), null)

    /** The answer is re-serialised from the parsed reply, so a code fence or a sentence around the JSON never reaches training. */
    private fun chatLine(id: String, split: Split, teacher: String, input: NarratorInput, output: NarratorOutput): String {
        val answer = buildJsonObject { put("en", output.en); put("hi", output.hi) }.toString()
        return buildJsonObject {
            put("id", id)
            put("split", split.name.lowercase())
            put("teacher", teacher)
            put(
                "messages",
                JsonArray(
                    listOf(
                        buildJsonObject { put("role", "user"); put("content", NarratorPrompt.student(input)) },
                        buildJsonObject { put("role", "assistant"); put("content", answer) },
                    ),
                ),
            )
        }.toString()
    }

    private const val UNKNOWN_TEACHER = "unknown"
}
