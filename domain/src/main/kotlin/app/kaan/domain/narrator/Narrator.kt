package app.kaan.domain.narrator

import app.kaan.domain.CheckRecord
import app.kaan.domain.Explainer
import app.kaan.domain.Language

enum class NarrationSource { TEMPLATE, ON_DEVICE_MODEL }

/** Text for a check in both languages, and where it came from. [fellBackBecause] says why a model's text was not used. */
data class Narration(val en: String, val hi: String, val source: NarrationSource, val fellBackBecause: String? = null) {
    fun text(lang: Language): String = if (lang == Language.HI) hi else en
}

/** Anything that turns a prompt into text: the on-device model in the app, a fake in tests. It may throw. */
fun interface TextModel {
    fun generate(prompt: String): String
}

/** The fixed English and Hindi explanation the app has always shown. It is the default and the fallback. */
object TemplateNarrator {
    fun narrate(record: CheckRecord, fellBackBecause: String? = null): Narration = Narration(
        en = Explainer.explain(record, Language.EN).lines.joinToString(" "),
        hi = Explainer.explain(record, Language.HI).lines.joinToString(" "),
        source = NarrationSource.TEMPLATE,
        fellBackBecause = fellBackBecause,
    )
}

/**
 * Asks [model] to word a flagged check and shows its text only if the reply is valid JSON with both languages and passes
 * [Faithfulness]. Anything else (no model, a failure to load or run, a reply that is not JSON, a changed number, a claimed
 * fault) gives the fixed template instead, with the reason. The model never decides the status or the evidence level: those
 * are in the findings it is given. Normal checks and lost signals are never sent to the model.
 *
 * Only the failures a missing or oversized model can cause are caught: ordinary exceptions, a native library that will not
 * load, and running out of memory. Other errors propagate.
 */
class GuardedNarrator(private val model: TextModel?, private val limits: Limits = Limits.DEFAULT) {
    fun narrate(record: CheckRecord): Narration {
        val input = NarratorInput.from(record) ?: return TemplateNarrator.narrate(record)
        val model = model ?: return TemplateNarrator.narrate(record, "no-model")
        val raw = try {
            model.generate(NarratorPrompt.student(input))
        } catch (e: Exception) {
            return TemplateNarrator.narrate(record, "model-error:${e.javaClass.simpleName}")
        } catch (e: LinkageError) {
            return TemplateNarrator.narrate(record, "model-error:${e.javaClass.simpleName}")
        } catch (e: OutOfMemoryError) {
            return TemplateNarrator.narrate(record, "model-error:${e.javaClass.simpleName}")
        }
        val output = NarratorPrompt.parse(raw) ?: return TemplateNarrator.narrate(record, "not-json")
        val report = Faithfulness.check(input, output, limits)
        if (!report.ok) return TemplateNarrator.narrate(record, "unfaithful:${report.problems.first()}")
        return Narration(output.en, output.hi, NarrationSource.ON_DEVICE_MODEL)
    }
}
