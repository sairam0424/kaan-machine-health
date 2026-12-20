package app.kaan.narrator

import android.util.Log
import app.kaan.domain.narrator.NarratorPrompt
import app.kaan.domain.narrator.TextModel
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import java.util.concurrent.CancellationException

/** A model whose running generation can be stopped from another thread. */
interface Cancellable {
    /** Tells the native decoder to stop the generation that is running, if one is. Safe to call from any thread. */
    fun cancel()

    /** Registers the answer to "should the next generation give up?" before it starts; it is also asked while loading. */
    fun begin(isCancelled: () -> Boolean)
}

/**
 * The one file that touches the on-device model runtime (LiteRT-LM), so the dependency can be moved to a build
 * flavor or swapped without touching the rest of the app.
 *
 * Every call runs blocking on the caller's thread: the first call loads the model (seconds), later calls reuse it.
 * Callers must therefore never use the main thread (see [NarratorService]). Any failure is thrown; the
 * [app.kaan.domain.narrator.GuardedNarrator] turns it into the fixed template text. The native load cannot be interrupted,
 * so a stop that arrives during it is honoured as soon as it returns: [begin] supplies the check, and [cancel] stops a
 * decoder that is already running.
 *
 * It must be checked on a phone, and has not been: it is written against the 0.21.0 sources and builds, but no model has ever
 * been loaded through it, and there is no JVM test because it needs the native library and a model file.
 */
class LiteRtTextModel(private val modelPath: String, private val cacheDir: String) : TextModel, Cancellable, AutoCloseable {
    private var engine: Engine? = null

    /** False once constrained (JSON-schema) decoding has failed on this model, so later calls do not pay for the failure twice. */
    private var constrainedWorks = true

    @Volatile private var running: Conversation? = null
    @Volatile private var isCancelled: () -> Boolean = { false }

    override fun begin(isCancelled: () -> Boolean) {
        this.isCancelled = isCancelled
    }

    @Synchronized
    override fun generate(prompt: String): String {
        val started = engine ?: start().also { engine = it }
        stopIfCancelled()
        if (constrainedWorks) {
            try {
                return ask(started, prompt, constrained = true)
            } catch (e: Exception) {
                // A stop we asked for is not a reason to try again.
                if (isCancelled()) throw e
                // Constrained decoding may not be available for every model file. The reply is still checked for JSON
                // and for every number afterwards, so asking once more without the constraint is safe.
                Log.w(TAG, "constrained decoding failed (${e.javaClass.simpleName}); asking without it from now on")
                constrainedWorks = false
            }
        }
        stopIfCancelled()
        return ask(started, prompt, constrained = false)
    }

    override fun cancel() {
        try {
            running?.cancelProcess()
        } catch (e: Exception) {
            Log.w(TAG, "cancel failed (${e.javaClass.simpleName})")
        }
    }

    @Synchronized
    override fun close() {
        val loaded = engine ?: return
        engine = null
        loaded.close()
    }

    private fun stopIfCancelled() {
        if (isCancelled()) throw CancellationException("generation was cancelled")
    }

    private fun start(): Engine {
        val created = Engine(
            EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                maxNumTokens = MAX_CONTEXT_TOKENS,
                cacheDir = cacheDir,
            ),
        )
        try {
            created.initialize()
        } catch (e: Throwable) {
            runCatching { created.close() }
            throw e
        }
        return created
    }

    /** A fresh conversation per call, so one check's findings never leak into the next. */
    private fun ask(loaded: Engine, prompt: String, constrained: Boolean): String {
        val config = ConversationConfig(
            // Greedy decoding: the same findings should give the same words.
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.2),
            enableResponseFormat = constrained,
            maxOutputToken = MAX_OUTPUT_TOKENS,
        )
        loaded.createConversation(config).use { conversation ->
            running = conversation
            try {
                // A stop that came between the check above and here would otherwise find nothing to cancel.
                stopIfCancelled()
                val reply = if (constrained) {
                    conversation.sendMessage(prompt, responseFormat = ResponseFormat.json(NarratorPrompt.SCHEMA))
                } else {
                    conversation.sendMessage(prompt)
                }
                // LiteRT-LM 0.21.0 has no Message.text; toString() joins the text parts.
                return reply.toString()
            } finally {
                running = null
            }
        }
    }

    private companion object {
        const val TAG = "KaanNarrator"

        /** Prompt (about 250 tokens) plus the reply. Devanagari costs several tokens per word, so the reply budget is generous. */
        const val MAX_CONTEXT_TOKENS = 1024
        const val MAX_OUTPUT_TOKENS = 512
    }
}
