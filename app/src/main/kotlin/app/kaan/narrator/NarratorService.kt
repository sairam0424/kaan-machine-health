package app.kaan.narrator

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kaan.domain.CheckRecord
import app.kaan.domain.narrator.GuardedNarrator
import app.kaan.domain.narrator.Narration
import app.kaan.domain.narrator.NarratorModelStore
import app.kaan.domain.narrator.TemplateNarrator
import app.kaan.domain.narrator.TextModel
import java.io.File
import java.util.concurrent.Executors

/**
 * The optional "AI explanation" feature: off by default, no internet, and only ever the word choice of a flagged
 * check. The model file is copied onto the phone by the owner (Kaan has no internet permission and never downloads).
 *
 * Compose state is written on the main thread only. Generation and closing the model run one job at a time on one worker
 * thread; copying and deleting the file run on a second one, so a slow copy never holds up a generation (the file is replaced
 * by an atomic rename, so a model that is already loaded keeps reading the old one). Every stop request bumps [epoch]: a
 * queued job that sees a newer epoch does nothing, and a running one is told through the model's own "is cancelled" check,
 * so a stop can no longer be lost between queueing and starting. A generation that runs for [GENERATION_TIMEOUT_MS] is
 * stopped the same way, and the fixed text stands.
 */
class NarratorService(
    private val context: Context,
    private val newModel: (modelPath: String, cacheDir: String) -> TextModel = { path, cache -> LiteRtTextModel(path, cache) },
) {
    sealed interface ImportState {
        data object Idle : ImportState
        data object Copying : ImportState
        data class Failed(val reason: String) : ImportState
    }

    sealed interface Slot {
        data object Idle : Slot
        data class Working(val key: Long) : Slot
        data class Done(val key: Long, val narration: Narration) : Slot
    }

    private val prefs = context.getSharedPreferences("kaan", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val generation = Executors.newSingleThreadExecutor { job -> Thread(job, "kaan-narrator") }
    private val files = Executors.newSingleThreadExecutor { job -> Thread(job, "kaan-narrator-files") }
    private val store = NarratorModelStore(File(context.filesDir, "models"))

    /** Scratch space of the model runtime. Never kept across a replaced or removed model file. */
    private val engineCache = File(context.cacheDir, "narrator")

    /** Written by the generation thread, read by any. */
    @Volatile private var model: TextModel? = null

    /** Bumped by every stop request; a job started under an older value is cancelled. */
    @Volatile private var epoch = 0
    private var timeout: Runnable? = null

    var enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, false)); private set
    var modelStatus by mutableStateOf(store.status()); private set
    var importState by mutableStateOf<ImportState>(ImportState.Idle); private set
    var narration by mutableStateOf<Slot>(Slot.Idle); private set

    /** Why the last explanation used the fixed text (for example "unfaithful:extra-number:en:5"); null after a model text was shown. */
    var lastFallback by mutableStateOf<String?>(null); private set

    /** Set when the model file could not run (it would not load, took too long, or crashed the app last time); the feature then stays idle until the file or the switch changes. */
    var modelProblem by mutableStateOf<String?>(null); private set

    /** The first 12 hex characters of the SHA-256 of the file imported in the app, for comparing by eye with the export script's output. */
    var modelFingerprint by mutableStateOf(savedFingerprint()); private set

    /** True when the feature is switched on and a usable model file is on the phone. */
    val isActive: Boolean get() = enabled && modelStatus is NarratorModelStore.Status.Ready && modelProblem == null

    init {
        // A native crash while a model was loading, running or closing leaves this flag set: do not repeat it on every launch.
        if (prefs.getBoolean(KEY_RUNNING, false)) {
            prefs.edit().putBoolean(KEY_RUNNING, false).putBoolean(KEY_ENABLED, false).commit()
            enabled = false
            modelProblem = "crashed-last-time"
        }
        // Nothing can be importing at start-up, so a half-copied file is the leftover of a killed import.
        files.execute { store.discardLeftovers() }
    }

    fun switchTo(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        enabled = on
        if (on) {
            // A fresh start: what went wrong before (a crash, a timeout) is tried again, and an old reason is not shown any more.
            modelProblem = null
            lastFallback = null
        } else {
            narration = Slot.Idle
            lastFallback = null
            pause()
        }
    }

    fun refreshStatus() {
        modelStatus = store.status()
        if (modelStatus !is NarratorModelStore.Status.Ready) clearFingerprint()
    }

    /** Asks for the wording of [record]. A repeat call for a record already requested does nothing. */
    fun request(record: CheckRecord) {
        if (!isActive) return
        val key = record.atEpochMs
        val current = narration
        if ((current is Slot.Working && current.key == key) || (current is Slot.Done && current.key == key)) return
        narration = Slot.Working(key)
        val mine = epoch
        generation.execute {
            // The clock starts when the work does, not while an older job is still ahead in the queue.
            main.post { armTimeout(key, record, mine) }
            val result = narrate(record, mine)
            main.post {
                val waiting = narration
                if (waiting is Slot.Working && waiting.key == key) {
                    disarmTimeout()
                    narration = Slot.Done(key, result)
                    lastFallback = result.fellBackBecause
                    if (result.fellBackBecause != null) Log.i(TAG, "fixed text used: ${result.fellBackBecause}")
                    if (result.fellBackBecause?.startsWith("model-error") == true || result.fellBackBecause?.startsWith("service-error") == true) {
                        modelProblem = result.fellBackBecause
                    }
                }
            }
        }
    }

    /** Generation thread. The flag around the call is cleared only if the process survives it. */
    private fun narrate(record: CheckRecord, mine: Int): Narration {
        if (epoch != mine) return TemplateNarrator.narrate(record, "cancelled")
        prefs.edit().putBoolean(KEY_RUNNING, true).commit()
        try {
            val loaded = modelOrNew()
            (loaded as? Cancellable)?.begin { epoch != mine }
            return GuardedNarrator(loaded).narrate(record)
        } catch (e: Exception) {
            // Building the model object failed before the guard could run; the fixed text is always available.
            return TemplateNarrator.narrate(record, "service-error:${e.javaClass.simpleName}")
        } finally {
            prefs.edit().putBoolean(KEY_RUNNING, false).commit()
        }
    }

    private fun armTimeout(key: Long, record: CheckRecord, mine: Int) {
        val waiting = narration
        if (epoch != mine || waiting !is Slot.Working || waiting.key != key) return
        disarmTimeout()
        val expire = Runnable {
            val still = narration
            if (still is Slot.Working && still.key == key) {
                stopGeneration()
                narration = Slot.Done(key, TemplateNarrator.narrate(record, "timeout"))
                lastFallback = "timeout"
                // A model that needs a minute is not usable on this phone: do not make every later result wait again.
                modelProblem = "timeout"
            }
        }
        timeout = expire
        main.postDelayed(expire, GENERATION_TIMEOUT_MS)
    }

    private fun disarmTimeout() {
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
    }

    fun importModel(uri: Uri) {
        stopGeneration()
        importState = ImportState.Copying
        narration = Slot.Idle
        lastFallback = null
        modelProblem = null
        release()
        files.execute {
            val outcome = try {
                copyIn(uri)
            } catch (e: Exception) {
                NarratorModelStore.ImportResult.Failed("open:${e.javaClass.simpleName}")
            }
            if (outcome is NarratorModelStore.ImportResult.Ok) engineCache.deleteRecursively()
            main.post {
                modelStatus = store.status()
                importState = when (outcome) {
                    is NarratorModelStore.ImportResult.Ok -> {
                        saveFingerprint(outcome.sha256, outcome.bytes)
                        ImportState.Idle
                    }
                    is NarratorModelStore.ImportResult.Failed -> ImportState.Failed(outcome.reason)
                }
            }
        }
    }

    /** Files thread. Only a file whose name ends in .litertlm is taken, and its declared size is checked against the free space first. */
    private fun copyIn(uri: Uri): NarratorModelStore.ImportResult {
        var name: String? = null
        var size: Long? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getString(0)
                size = if (cursor.isNull(1)) null else cursor.getLong(1)
            }
        }
        if (name?.endsWith(".litertlm", ignoreCase = true) != true) return NarratorModelStore.ImportResult.Failed("not-litertlm")
        val stream = context.contentResolver.openInputStream(uri) ?: return NarratorModelStore.ImportResult.Failed("cannot-open")
        return stream.use { store.import(it, declaredBytes = size) }
    }

    fun removeModel() {
        stopGeneration()
        narration = Slot.Idle
        lastFallback = null
        modelProblem = null
        release()
        files.execute {
            store.remove()
            engineCache.deleteRecursively()
            main.post {
                modelStatus = store.status()
                importState = ImportState.Idle
                clearFingerprint()
            }
        }
    }

    /**
     * Stops a generation that is running and frees the model's memory (hundreds of MB). Called when the app leaves the
     * screen and when a check or a field recording starts, so the model never competes with the sensors; it loads again on
     * the next request.
     */
    fun pause() {
        stopGeneration()
        if (narration is Slot.Working) narration = Slot.Idle
        release()
    }

    /** Main thread. Older jobs are cancelled by the epoch; the native decoder is stopped from the files thread, never the main one. */
    private fun stopGeneration() {
        epoch++
        disarmTimeout()
        val running = model as? Cancellable ?: return
        files.execute { running.cancel() }
    }

    /** Does nothing, and starts no thread, when no model was ever loaded. */
    private fun release() {
        if (model == null) return
        generation.execute { closeModel() }
    }

    /** Generation thread only. */
    private fun modelOrNew(): TextModel =
        model ?: newModel(store.modelFile.path, engineCache.apply { mkdirs() }.path).also { model = it }

    /** Generation thread only. Closing is native code too, so it is covered by the same crash flag. */
    private fun closeModel() {
        val loaded = model ?: return
        model = null
        prefs.edit().putBoolean(KEY_RUNNING, true).commit()
        try {
            (loaded as? AutoCloseable)?.close()
        } catch (e: Exception) {
            Log.w(TAG, "closing the model failed: ${e.javaClass.simpleName}")
        } finally {
            prefs.edit().putBoolean(KEY_RUNNING, false).commit()
        }
    }

    private fun savedFingerprint(): String? {
        val bytes = prefs.getLong(KEY_FINGERPRINT_BYTES, -1L)
        val status = store.status()
        return if (status is NarratorModelStore.Status.Ready && status.bytes == bytes) prefs.getString(KEY_FINGERPRINT, null) else null
    }

    private fun saveFingerprint(sha256: String, bytes: Long) {
        val short = sha256.take(FINGERPRINT_CHARS)
        prefs.edit().putString(KEY_FINGERPRINT, short).putLong(KEY_FINGERPRINT_BYTES, bytes).apply()
        modelFingerprint = short
    }

    private fun clearFingerprint() {
        if (modelFingerprint == null) return
        prefs.edit().remove(KEY_FINGERPRINT).remove(KEY_FINGERPRINT_BYTES).apply()
        modelFingerprint = null
    }

    private companion object {
        const val TAG = "KaanNarrator"
        const val KEY_ENABLED = "narrator_enabled"
        const val KEY_RUNNING = "narrator_running"
        const val KEY_FINGERPRINT = "narrator_fingerprint"
        const val KEY_FINGERPRINT_BYTES = "narrator_fingerprint_bytes"
        const val FINGERPRINT_CHARS = 12

        /** Generation is expected to take seconds on a phone (not measured yet); a minute means something is wrong. */
        const val GENERATION_TIMEOUT_MS = 60_000L
    }
}
