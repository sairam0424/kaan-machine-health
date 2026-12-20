package app.kaan.tools

import app.kaan.domain.narrator.NarratorScenarios
import app.kaan.domain.narrator.Scenario
import app.kaan.domain.narrator.Split
import app.kaan.domain.narrator.TemplateNarrator
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NarratorCliTest {
    private fun tmp(): File = Files.createTempDirectory("kaan-narrator-cli").toFile()

    private fun run(vararg args: String): Pair<Int, String> {
        val out = StringBuilder()
        val code = Cli.run(args.toList(), out)
        return code to out.toString()
    }

    private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    /** A scenario line as the teacher script writes it back: the scenario fields plus the teacher's name and its raw reply. */
    private fun replyLine(s: Scenario, teacher: String, raw: String): String =
        NarratorScenarios.toJsonLine(s).dropLast(1) + ",\"teacher\":\"${escape(teacher)}\",\"raw\":\"${escape(raw)}\"}"

    private fun faithfulReply(s: Scenario): String {
        val t = TemplateNarrator.narrate(s.record)
        return "{\"en\": \"${escape(t.en)}\", \"hi\": \"${escape(t.hi)}\"}"
    }

    @Test
    fun scenariosWritesTheRequestedNumberOfLinesAndSaysHowTheyAreSplit() {
        val dir = tmp()
        val (code, text) = run("narrator-scenarios", "--out", dir.path, "--count", "60", "--seed", "5")
        assertEquals(0, code, text)
        val lines = File(dir, "scenarios.jsonl").readLines()
        assertEquals(60, lines.size)
        assertTrue(lines.all { it.startsWith("{") && "\"student_prompt\"" in it && "\"teacher_prompt\"" in it }, "every line carries both prompts")
        assertTrue("60 scenarios" in text, text)
        for (split in listOf("train", "validation", "test")) assertTrue("$split " in text, "the summary names $split: $text")
    }

    @Test
    fun theSameSeedGivesTheSameFileAndAnotherSeedDoesNot() {
        val a = tmp(); val b = tmp(); val c = tmp()
        run("narrator-scenarios", "--out", a.path, "--count", "40", "--seed", "9")
        run("narrator-scenarios", "--out", b.path, "--count", "40", "--seed", "9")
        run("narrator-scenarios", "--out", c.path, "--count", "40", "--seed", "10")
        assertEquals(File(a, "scenarios.jsonl").readText(), File(b, "scenarios.jsonl").readText())
        assertFalse(File(a, "scenarios.jsonl").readText() == File(c, "scenarios.jsonl").readText())
    }

    @Test
    fun scenariosRefusesMissingOrNonsenseOptions() {
        assertEquals(2, run("narrator-scenarios").first)
        assertEquals(2, run("narrator-scenarios", "--out").first)
        val (code, text) = run("narrator-scenarios", "--out", tmp().path, "--count", "0")
        assertEquals(1, code)
        assertTrue(text.startsWith("error:"), text)
        assertEquals(1, run("narrator-scenarios", "--out", tmp().path, "--count", "many").first)
    }

    @Test
    fun checkSummarisesPassRatesAndKeepsOnlyFaithfulTrainingExamples() {
        val all = NarratorScenarios.generate(seed = 21, count = 300)
        val train = all.filter { it.split == Split.TRAIN }.take(3)
        val test = all.first { it.split == Split.TEST }
        val file = File(tmp(), "replies.jsonl")
        file.writeText(
            listOf(
                replyLine(train[0], "teacher-a", faithfulReply(train[0])),
                replyLine(train[1], "teacher-a", "Sorry, I cannot do that."),
                replyLine(train[2], "teacher-b", faithfulReply(train[2])),
                replyLine(test, "teacher-b", faithfulReply(test)),
                "this line is not json",
            ).joinToString("\n") + "\n",
        )
        val keep = File(tmp(), "kept.jsonl")

        val (code, text) = run("narrator-check", file.path, "--keep", keep.path)
        assertEquals(0, code, text)
        assertTrue("checked: 5" in text, text)
        assertTrue("passed: 3" in text, text)
        assertTrue("train 2/3" in text, "split breakdown: $text")
        assertTrue("test 1/1" in text, text)
        assertTrue("teacher-a 1/2" in text && "teacher-b 2/2" in text, "teacher breakdown: $text")
        assertTrue("not-json 1" in text && "bad-line 1" in text, "problem breakdown: $text")
        assertTrue("kept: 2" in text, text)
        assertEquals(2, keep.readLines().size, "the passing test-family reply is not kept")
        assertTrue(keep.readLines().all { "\"messages\"" in it })
    }

    @Test
    fun checkCountsProblemsByCodeNotByTheNumberOrWordThatTriggeredThem() {
        val train = NarratorScenarios.generate(seed = 21, count = 300).filter { it.split == Split.TRAIN }.take(2)
        val file = File(tmp(), "replies.jsonl")
        // Two replies break the same rule with different numbers: they must be one problem code counted twice.
        val bad = train.map { s ->
            val t = TemplateNarrator.narrate(s.record)
            replyLine(s, "t", "{\"en\": \"${escape(t.en)} Check again in ${97 + train.indexOf(s)} days.\", \"hi\": \"${escape(t.hi)}\"}")
        }
        file.writeText(bad.joinToString("\n") + "\n")
        val (code, text) = run("narrator-check", file.path)
        assertEquals(0, code, text)
        assertTrue("problems: extra-number 2" in text, text)
    }

    @Test
    fun checkWorksWithoutKeepAndWritesNothing() {
        val s = NarratorScenarios.generate(seed = 3, count = 50).first { it.split == Split.TRAIN }
        val file = File(tmp(), "replies.jsonl")
        file.writeText(replyLine(s, "t", faithfulReply(s)) + "\n")
        val (code, text) = run("narrator-check", file.path)
        assertEquals(0, code, text)
        assertTrue("passed: 1" in text, text)
        assertFalse("kept:" in text, "nothing is kept unless --keep is given")
        assertEquals(listOf("replies.jsonl"), file.parentFile.list()!!.toList(), "and nothing is written")
    }

    @Test
    fun checkReportsAMissingFileOrOptionInsteadOfCrashing() {
        assertEquals(2, run("narrator-check").first)
        assertEquals(2, run("narrator-check", "x.jsonl", "--keep").first)
        val (code, text) = run("narrator-check", File(tmp(), "nope.jsonl").path)
        assertEquals(1, code)
        assertTrue(text.startsWith("error:"), text)
    }
    @Test
    fun keepRefusesToOverwriteTheRepliesFileItIsJudging() {
        val s = NarratorScenarios.generate(seed = 3, count = 50).first { it.split == Split.TRAIN }
        val dir = tmp()
        val file = File(dir, "replies.jsonl")
        val original = replyLine(s, "t", faithfulReply(s)) + "\n"
        file.writeText(original)
        for (spelling in listOf(file.path, File(dir, "./replies.jsonl").path, File(File(dir, "sub").also { it.mkdirs() }, "../replies.jsonl").path)) {
            val (code, text) = run("narrator-check", file.path, "--keep", spelling)
            assertEquals(1, code, text)
            assertTrue(text.startsWith("error:") && "different file" in text, text)
            assertEquals(original, file.readText(), "the paid teacher replies must be untouched")
        }
    }

    @Test
    fun duplicateRepliesFromOverlappingRunsAreCountedOnce() {
        val s = NarratorScenarios.generate(seed = 3, count = 50).first { it.split == Split.TRAIN }
        val line = replyLine(s, "teacher-a", faithfulReply(s))
        val other = replyLine(s, "teacher-b", faithfulReply(s))
        val file = File(tmp(), "replies.jsonl")
        file.writeText(listOf(line, line, other).joinToString("\n") + "\n")
        val keep = File(tmp(), "kept.jsonl")
        val (code, text) = run("narrator-check", file.path, "--keep", keep.path)
        assertEquals(0, code, text)
        assertTrue("checked: 2" in text, text)
        assertTrue("duplicates skipped: 1" in text, text)
        assertEquals(2, keep.readLines().size, "one per teacher")
    }
    @Test
    fun unknownOptionsAndStrayArgumentsAreRefusedInsteadOfIgnored() {
        assertEquals(2, run("narrator-scenarios", "--out", tmp().path, "--cuont", "5").first)
        assertEquals(2, run("narrator-scenarios", "--out", "--count", "5").first, "an option cannot be the value of another")
        // Same rule where a swallowed option would otherwise be read as a number (exit 1) instead of refused as usage (exit 2).
        assertEquals(2, run("narrator-scenarios", "--out", tmp().path, "--seed", "--count").first)
        val s = NarratorScenarios.generate(seed = 3, count = 50).first { it.split == Split.TRAIN }
        val file = File(tmp(), "replies.jsonl").also { it.writeText(replyLine(s, "t", faithfulReply(s)) + "\n") }
        assertEquals(2, run("narrator-check", file.path, "--kepp", "x").first)
        assertEquals(2, run("narrator-check", file.path, "other.jsonl").first, "two files are not one")
        assertEquals(0, run("narrator-check", file.path).first)
    }

    @Test
    fun theNewerReplyForTheSameScenarioAndTeacherWins() {
        val s = NarratorScenarios.generate(seed = 3, count = 50).first { it.split == Split.TRAIN }
        val file = File(tmp(), "replies.jsonl")
        // An earlier reply that fails, then the re-asked one (after a prompt edit) that passes.
        file.writeText(listOf(replyLine(s, "t", "Sorry, I cannot do that."), replyLine(s, "t", faithfulReply(s))).joinToString("\n") + "\n")
        val keep = File(tmp(), "kept.jsonl")
        val (code, text) = run("narrator-check", file.path, "--keep", keep.path)
        assertEquals(0, code, text)
        assertTrue("checked: 1" in text && "passed: 1" in text && "duplicates skipped: 1" in text, text)
        assertEquals(1, keep.readLines().size)
    }

    @Test
    fun repliesToDifferentFindingsThatShareAnIdAreBothCounted() {
        val a = NarratorScenarios.generate(seed = 1, count = 200)
        val b = NarratorScenarios.generate(seed = 2, count = 200)
        val i = a.indices.first { a[it].input != b[it].input && a[it].split == Split.TRAIN && b[it].split == Split.TRAIN }
        val file = File(tmp(), "replies.jsonl")
        file.writeText(listOf(replyLine(a[i], "t", faithfulReply(a[i])), replyLine(b[i], "t", faithfulReply(b[i]))).joinToString("\n") + "\n")
        val (code, text) = run("narrator-check", file.path)
        assertEquals(0, code, text)
        assertTrue("checked: 2" in text, text)
        assertFalse("duplicates skipped" in text, "two seeds reuse ids, but they are not repeats: $text")
    }
}
