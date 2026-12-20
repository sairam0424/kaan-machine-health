package app.kaan.domain.narrator

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NarratorPromptTest {
    private val input = NarratorInput(
        status = "CHANGED", evidence = "strong", checksInARow = 2, flatChange = false,
        changes = listOf(NarratorChange("vibration", 20, 28, "higher", 9)),
    )

    @Test
    fun theStudentPromptCarriesTheFindingsAsCompactJsonAndTheRules() {
        val p = NarratorPrompt.student(input)
        assertTrue(p.contains("""{"status":"CHANGED","evidence":"strong","checksInARow":2,"flatChange":false,"changes":[{"channel":"vibration","lowHz":20,"highHz":28,"direction":"higher","db":9}]}"""), p)
        assertTrue("only the numbers" in p, p)
        assertTrue(Regex("\"en\".*\"hi\"").containsMatchIn(p), "the reply shape is stated: $p")
        assertTrue("never name a fault" in p.lowercase(), p)
    }

    @Test
    fun thePromptIsTheSameEveryTimeBecauseAFineTunedModelIsTrainedOnThisExactText() {
        assertEquals(NarratorPrompt.student(input), NarratorPrompt.student(input.copy()))
        assertNotEquals(NarratorPrompt.student(input), NarratorPrompt.student(input.copy(evidence = "low")))
    }

    @Test
    fun theTeacherPromptAddsAStyleAndStaysInTheSameRules() {
        assertTrue(NarratorPrompt.STYLES.size >= 5, "styles give the training texts some variety")
        for (style in NarratorPrompt.STYLES) {
            val p = NarratorPrompt.teacher(input, style)
            assertTrue(style in p)
            assertTrue("only the numbers" in p)
            assertTrue("Devanagari" in p)
            assertTrue(""""lowHz":20""" in p)
        }
    }

    @Test
    fun theSchemaIsValidJsonRequiringBothLanguages() {
        val schema = Json.parseToJsonElement(NarratorPrompt.SCHEMA).jsonObject
        assertEquals("object", schema.getValue("type").jsonPrimitive.content)
        assertEquals(setOf("en", "hi"), schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertEquals("false", schema.getValue("additionalProperties").jsonPrimitive.content)
    }

    // ---- reading a reply ----

    @Test
    fun aPlainJsonReplyIsRead() {
        val o = assertNotNull(NarratorPrompt.parse("""{"en":"Hello","hi":"नमस्ते"}"""))
        assertEquals(NarratorOutput("Hello", "नमस्ते"), o)
    }

    @Test
    fun aReplyInCodeFencesOrWithProseAroundItIsStillRead() {
        assertNotNull(NarratorPrompt.parse("```json\n{\"en\":\"a\",\"hi\":\"ब\"}\n```"))
        assertNotNull(NarratorPrompt.parse("Sure! Here you go: {\"en\":\"a\",\"hi\":\"ब\"} Hope that helps."))
    }

    @Test
    fun unknownKeysAreIgnoredButTheTwoTextsAreRequired() {
        assertNotNull(NarratorPrompt.parse("""{"en":"a","hi":"ब","note":"x"}"""))
        assertNull(NarratorPrompt.parse("""{"en":"a"}"""))
        assertNull(NarratorPrompt.parse("""{"en":"a","hi":""}"""))
        assertNull(NarratorPrompt.parse("""{"en":"  ","hi":"ब"}"""))
    }

    @Test
    fun anythingThatIsNotAnObjectWithTheTwoStringsIsRefused() {
        for (raw in listOf("", "not json", "[1,2]", """{"en":1,"hi":2}""", "{", """{"en":"a","hi":"ब"""")) {
            assertNull(NarratorPrompt.parse(raw), "should refuse: $raw")
        }
    }
    @Test
    fun theRulesAskForTheSentenceShapeTheGateChecks() {
        val input = NarratorInput("WATCH", "low", 1, false, listOf(NarratorChange("vibration", 20, 28, "higher", 9)))
        val student = NarratorPrompt.student(input)
        val teacher = NarratorPrompt.teacher(input, NarratorPrompt.STYLES.first())
        for (p in listOf(student, teacher)) {
            assertTrue("one sentence" in p, p)
            assertTrue("higher or lower than this machine's normal" in p, p)
            assertTrue("1 check stands out" in p && "2 checks in a row stand out" in p, p)
        }
    }

    @Test
    fun theTeacherPromptNeverUsesAWordTheGateRefuses() {
        val input = NarratorInput("WATCH", "low", 1, true, listOf(NarratorChange("vibration", 20, 28, "higher", 9)))
        val teacher = NarratorPrompt.teacher(input, NarratorPrompt.STYLES.first())
        // The instruction itself says "Never name a fault or a cause"; every other use of a refused word would be copied by the teacher.
        val withoutRule = teacher.replace("Never name a fault or a cause", "")
        assertTrue(!withoutRule.lowercase().contains("caus"), withoutRule)
        assertTrue(!withoutRule.lowercase().contains("fault"), withoutRule)
    }
}
