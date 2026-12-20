package app.kaan.tools

import app.kaan.domain.narrator.NarratorReplyChecker
import app.kaan.domain.narrator.NarratorScenarios
import app.kaan.domain.narrator.Split
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * The laptop-side half of the optional on-device narrator: make the synthetic findings a teacher model writes
 * explanations for, then judge what comes back. No network and no key here; the scripts under `ml/` do the asking.
 *
 *   narrator-scenarios --out DIR [--count N] [--seed S]   write DIR/scenarios.jsonl
 *   narrator-check REPLIES.jsonl [--keep OUT.jsonl]        pass rates, and the faithful train/validation examples
 */
internal object NarratorCommands {
    const val USAGE = """  narrator-scenarios --out <folder> [--count <n>] [--seed <n>]
  narrator-check <replies.jsonl> [--keep <out.jsonl>]"""

    private const val DEFAULT_COUNT = 800
    private const val DEFAULT_SEED = 1L
    private const val SCENARIO_FILE = "scenarios.jsonl"

    private class Options(val values: Map<String, String>, val positional: List<String>)

    /**
     * Splits `--name value` pairs from plain arguments. Null when a known option has no value (or its value is another
     * option) and when an unknown option appears: a misspelt flag must stop the run, not be taken for a file name.
     */
    private fun parse(args: List<String>, known: Set<String>): Options? {
        val values = LinkedHashMap<String, String>()
        val positional = ArrayList<String>()
        var i = 0
        while (i < args.size) {
            val arg = args[i]
            if (arg in known) {
                if (i + 1 >= args.size || args[i + 1].startsWith("--")) return null
                values[arg] = args[i + 1]
                i += 2
            } else if (arg.startsWith("--")) {
                return null
            } else {
                positional += arg
                i += 1
            }
        }
        return Options(values, positional)
    }

    fun scenarios(args: List<String>, out: Appendable): Int {
        val options = parse(args, setOf("--out", "--count", "--seed"))
        val dir = options?.values?.get("--out")
        if (options == null || dir == null || options.positional.isNotEmpty()) {
            out.appendLine(USAGE)
            return 2
        }
        val count = options.values["--count"]?.let { it.toIntOrNull() ?: throw IllegalArgumentException("--count must be a whole number, got '$it'") }
            ?: DEFAULT_COUNT
        require(count > 0) { "--count must be at least 1" }
        val seed = options.values["--seed"]?.let { it.toLongOrNull() ?: throw IllegalArgumentException("--seed must be a whole number, got '$it'") }
            ?: DEFAULT_SEED

        val scenarios = NarratorScenarios.generate(seed, count)
        val folder = File(dir).also { it.mkdirs() }
        val file = File(folder, SCENARIO_FILE)
        file.writeText(scenarios.joinToString(separator = "\n", postfix = "\n") { NarratorScenarios.toJsonLine(it) })

        val bySplit = scenarios.groupingBy { it.split }.eachCount()
        out.appendLine("$count scenarios (seed $seed) written to ${file.path}")
        out.appendLine(Split.entries.joinToString(", ") { "${it.name.lowercase()} ${bySplit[it] ?: 0}" })
        return 0
    }

    private class Tally(var passed: Int = 0, var total: Int = 0) {
        fun add(ok: Boolean) {
            total += 1
            if (ok) passed += 1
        }
        override fun toString() = "$passed/$total"
    }

    fun check(args: List<String>, out: Appendable): Int {
        val options = parse(args, setOf("--keep"))
        val path = options?.positional?.singleOrNull()
        if (options == null || path == null) {
            out.appendLine(USAGE)
            return 2
        }
        val input = File(path)
        require(input.isFile) { "cannot read '$path'" }
        val keepTarget = options.values["--keep"]?.let { File(it) }
        // The replies cost money to collect: never let the file of kept examples be the file that is being judged.
        require(keepTarget == null || keepTarget.canonicalFile != input.canonicalFile) { "--keep must name a different file from the replies file" }

        val bySplit = sortedMapOf<String, Tally>()
        val byTeacher = sortedMapOf<String, Tally>()
        val problems = HashMap<String, Int>()
        val kept = ArrayList<String>()
        // One reply per scenario and teacher, and the NEWEST one wins: a reply asked again after a prompt edit, or written twice by
        // two overlapping runs, is counted once. The key holds the findings too, so two seeds that reuse an id stay separate.
        val latest = LinkedHashMap<Pair<String, String>, NarratorReplyChecker.Checked>()
        val unreadable = ArrayList<NarratorReplyChecker.Checked>()
        var duplicates = 0
        input.useLines { lines ->
            for (line in lines.filter { it.isNotBlank() }) {
                val result = NarratorReplyChecker.check(line)
                if (result.problems.contains("bad-line")) unreadable += result
                else if (latest.put(result.scenarioKey to result.teacher, result) != null) duplicates += 1
            }
        }
        val results = latest.values + unreadable
        val checked = results.size
        val passed = results.count { it.passed }
        for (result in results) {
            bySplit.getOrPut(result.split?.name?.lowercase() ?: "unknown") { Tally() }.add(result.passed)
            byTeacher.getOrPut(result.teacher) { Tally() }.add(result.passed)
            for (code in result.problems.map { it.substringBefore(':') }.distinct()) problems.merge(code, 1, Int::plus)
            result.keptLine?.let { kept += it }
        }

        out.appendLine("checked: $checked")
        if (duplicates > 0) out.appendLine("duplicates skipped: $duplicates")
        out.appendLine(String.format(Locale.US, "passed: %d (%.1f%%)", passed, if (checked == 0) 0.0 else 100.0 * passed / checked))
        out.appendLine("by split: " + bySplit.entries.joinToString(", ") { "${it.key} ${it.value}" })
        out.appendLine("by teacher: " + byTeacher.entries.joinToString(", ") { "${it.key} ${it.value}" })
        out.appendLine(
            "problems: " + if (problems.isEmpty()) "none" else
                problems.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .joinToString(", ") { "${it.key} ${it.value}" },
        )

        keepTarget?.let { target ->
            target.absoluteFile.parentFile?.mkdirs()
            // Written beside the target and moved into place, so an interrupted run never leaves a half-written file.
            val temporary = File.createTempFile("kept-", ".part", target.absoluteFile.parentFile)
            try {
                temporary.writeText(if (kept.isEmpty()) "" else kept.joinToString(separator = "\n", postfix = "\n"))
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
            out.appendLine("kept: ${kept.size} -> ${target.path} (train and validation findings only; the test split is never written)")
        }
        return 0
    }
}
