package app.kaan.domain.narrator

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NarratorReplyCheckerTest {
    private val scenarios = NarratorScenarios.generate(seed = 11, count = 400)
    private val train = scenarios.first { it.split == Split.TRAIN }
    private val test = scenarios.first { it.split == Split.TEST }

    private fun faithfulRaw(s: Scenario): String {
        val t = TemplateNarrator.narrate(s.record)
        return buildJsonObject { put("en", t.en); put("hi", t.hi) }.toString()
    }

    private fun line(s: Scenario, raw: String?, teacher: String? = "teacher-a", claimedSplit: String? = null): String =
        buildJsonObject {
            put("id", s.id)
            put("input", Json.encodeToJsonElement(s.input))
            if (teacher != null) put("teacher", teacher)
            if (raw != null) put("raw", raw)
            if (claimedSplit != null) put("split", claimedSplit)
        }.toString()

    @Test
    fun aFaithfulReplyPassesAndBecomesATrainingExampleInChatFormat() {
        val checked = NarratorReplyChecker.check(line(train, faithfulRaw(train)))
        assertTrue(checked.passed, checked.problems.toString())
        assertEquals(Split.TRAIN, checked.split)
        assertEquals("teacher-a", checked.teacher)
        val kept = Json.parseToJsonElement(assertNotNull(checked.keptLine)).jsonObject
        assertEquals(train.id, kept["id"]!!.jsonPrimitive.content)
        assertEquals("train", kept["split"]!!.jsonPrimitive.content)
        val messages: JsonArray = kept["messages"]!!.jsonArray
        assertEquals(listOf("user", "assistant"), messages.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        assertEquals(NarratorPrompt.student(train.input), messages[0].jsonObject["content"]!!.jsonPrimitive.content)
        val answer = assertNotNull(NarratorPrompt.parse(messages[1].jsonObject["content"]!!.jsonPrimitive.content))
        val reference = TemplateNarrator.narrate(train.record)
        assertEquals(reference.en, answer.en)
        assertEquals(reference.hi, answer.hi)
    }

    @Test
    fun theTrainingTextIsTheCleanedJsonEvenWhenTheTeacherWrappedItInAFenceAndProse() {
        val wrapped = "Here you go:\n```json\n${faithfulRaw(train)}\n```\nHope that helps."
        val checked = NarratorReplyChecker.check(line(train, wrapped))
        assertTrue(checked.passed, checked.problems.toString())
        val assistant = Json.parseToJsonElement(checked.keptLine!!).jsonObject["messages"]!!.jsonArray[1]
            .jsonObject["content"]!!.jsonPrimitive.content
        assertTrue(assistant.startsWith("{") && assistant.endsWith("}"), assistant)
    }

    @Test
    fun aTestFamilyScenarioMayPassButIsNeverKeptForTraining() {
        val checked = NarratorReplyChecker.check(line(test, faithfulRaw(test)))
        assertTrue(checked.passed, checked.problems.toString())
        assertEquals(Split.TEST, checked.split)
        assertNull(checked.keptLine)
    }

    @Test
    fun theSplitIsWorkedOutFromTheFindingsNotTakenFromTheFile() {
        val checked = NarratorReplyChecker.check(line(test, faithfulRaw(test), claimedSplit = "train"))
        assertEquals(Split.TEST, checked.split)
        assertNull(checked.keptLine, "a mislabelled file must not leak test findings into training")
    }

    @Test
    fun aReplyWithANumberThatIsNotInTheFindingsFailsWithItsCode() {
        val t = TemplateNarrator.narrate(train.record)
        val raw = buildJsonObject { put("en", t.en + " Check again in 99 days."); put("hi", t.hi) }.toString()
        val checked = NarratorReplyChecker.check(line(train, raw))
        assertTrue("extra-number:en:99" in checked.problems, checked.problems.toString())
        assertNull(checked.keptLine)
    }

    @Test
    fun aReplyThatIsNotJsonIsReportedAsSuch() {
        assertEquals(listOf("not-json"), NarratorReplyChecker.check(line(train, "I cannot help with that.")).problems)
        val oneLanguage = buildJsonObject { put("en", "only english") }.toString()
        assertEquals(listOf("not-json"), NarratorReplyChecker.check(line(train, oneLanguage)).problems)
    }

    @Test
    fun aLineWithNoReplyOrNoFindingsOrNoJsonNeverCrashesTheRun() {
        assertEquals(listOf("no-reply"), NarratorReplyChecker.check(line(train, raw = null)).problems)
        assertEquals(listOf("bad-line"), NarratorReplyChecker.check("this is not json").problems)
        assertEquals(listOf("bad-line"), NarratorReplyChecker.check("""{"id":"x","raw":"{}"}""").problems)
        assertEquals(listOf("bad-line"), NarratorReplyChecker.check("""{"id":"x","input":{"status":"WATCH"},"raw":"{}"}""").problems)
        val notAnObject = JsonArray(listOf(JsonPrimitive(1))).toString()
        assertEquals(listOf("bad-line"), NarratorReplyChecker.check(notAnObject).problems)
    }

    @Test
    fun aMissingTeacherNameIsUnknown() {
        assertEquals("unknown", NarratorReplyChecker.check(line(train, faithfulRaw(train), teacher = null)).teacher)
    }

    @Test
    fun aKeptLineIsOneLineOfJsonSoTheFileCanBeReadLineByLine() {
        val kept = NarratorReplyChecker.check(line(train, faithfulRaw(train))).keptLine!!
        assertTrue('\n' !in kept)
        assertTrue(Json.parseToJsonElement(kept) is JsonObject)
    }
    @Test
    fun anInputThatCannotBeGroupedIsABadLineNotACrash() {
        val emptyChannel = """{"id":"x","input":{"status":"WATCH","evidence":"low","checksInARow":1,"flatChange":false,"changes":[{"channel":"","lowHz":1,"highHz":2,"direction":"higher","db":3}]},"raw":"{}"}"""
        assertEquals(listOf("bad-line"), NarratorReplyChecker.check(emptyChannel).problems)
    }

    @Test
    fun theSameIdWithOtherFindingsIsAnotherScenario() {
        val a = NarratorReplyChecker.check(line(train, faithfulRaw(train)))
        val other = NarratorScenarios.generate(seed = 12, count = 400).first { it.input != train.input && it.split != Split.TEST }
        val b = NarratorReplyChecker.check(line(other.copy(id = train.id), faithfulRaw(other)))
        assertNotEquals(a.scenarioKey, b.scenarioKey, "findings that differ under one id must not be mistaken for a repeat")
        val again = NarratorReplyChecker.check(line(train, faithfulRaw(train), teacher = "someone-else"))
        assertEquals(a.scenarioKey, again.scenarioKey, "the key names the scenario, not the teacher")
    }
}
