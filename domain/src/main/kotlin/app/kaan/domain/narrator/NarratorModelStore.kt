package app.kaan.domain.narrator

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Owns the one model file the narrator may load.
 *
 * The app never downloads it: the owner copies a `.litertlm` file onto the phone and imports it. This class only
 * copies the bytes into the app's private folder, hashes them while copying, and refuses anything that is far too
 * small or too large to be a model. A half-copied file is never left where the loader can see it, and a failed
 * import never replaces a model that already works.
 */
class NarratorModelStore(private val dir: File, private val minBytes: Long = MIN_BYTES) {
    val modelFile: File = File(dir, FILE_NAME)
    private val partFile: File = File(dir, "$FILE_NAME.part")

    sealed interface Status {
        data object NotInstalled : Status
        data class Invalid(val reason: String) : Status
        data class Ready(val bytes: Long) : Status
    }

    sealed interface ImportResult {
        data class Ok(val bytes: Long, val sha256: String) : ImportResult
        data class Failed(val reason: String) : ImportResult
    }

    fun status(): Status {
        if (!modelFile.isFile) return Status.NotInstalled
        val bytes = modelFile.length()
        return if (bytes < minBytes) Status.Invalid("too-small") else Status.Ready(bytes)
    }

    /** SHA-256 of the installed file as lower-case hex, or null when nothing is installed. */
    fun sha256(): String? {
        if (!modelFile.isFile) return null
        val digest = MessageDigest.getInstance("SHA-256")
        modelFile.inputStream().buffered().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.hex()
    }

    /**
     * Copies [source] in as the model. [declaredBytes] is the size the file picker reported, when it reported one: a size
     * above [maxBytes], or above the free space (the old model stays until the new one is complete, so both must fit),
     * is refused before a single byte is read.
     */
    fun import(source: InputStream, expectedSha256: String? = null, maxBytes: Long = MAX_BYTES, declaredBytes: Long? = null): ImportResult {
        if (declaredBytes != null) {
            if (declaredBytes > maxBytes) return ImportResult.Failed("too-large")
            dir.mkdirs()
            if (declaredBytes > dir.usableSpace - SPACE_MARGIN_BYTES) return ImportResult.Failed("no-space")
        }
        val copied = try {
            copyToPart(source, maxBytes)
        } catch (e: Exception) {
            partFile.delete()
            return ImportResult.Failed(failureOf(e))
        }
        return when (copied) {
            is Copied.TooLarge -> discard("too-large")
            is Copied.Done -> finish(copied, expectedSha256)
        }
    }

    /**
     * Removes a half-copied file left by a crash or a kill during an earlier import. Call it when no import is running
     * (at start-up): the installed model is never touched. True when something was removed.
     */
    fun discardLeftovers(): Boolean = partFile.isFile && partFile.delete()

    /** Deletes the model (and any leftover partial copy). True only when a model file was actually removed. */
    fun remove(): Boolean {
        partFile.delete()
        return modelFile.isFile && modelFile.delete()
    }

    private sealed interface Copied {
        data object TooLarge : Copied
        data class Done(val bytes: Long, val sha256: String) : Copied
    }

    private fun copyToPart(source: InputStream, maxBytes: Long): Copied {
        dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        FileOutputStream(partFile).use { raw ->
            val out = raw.buffered()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = source.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return Copied.TooLarge.also { partFile.delete() }
                digest.update(buffer, 0, read)
                out.write(buffer, 0, read)
            }
            out.flush()
            // On disk before the rename, so a power cut cannot leave a short file under the final name.
            raw.fd.sync()
        }
        return Copied.Done(total, digest.hex())
    }

    private fun finish(copied: Copied.Done, expectedSha256: String?): ImportResult {
        if (copied.bytes < minBytes) return discard("too-small")
        if (expectedSha256 != null && !expectedSha256.trim().equals(copied.sha256, ignoreCase = true)) {
            return discard("hash-mismatch")
        }
        return try {
            replaceModelWithPart()
            ImportResult.Ok(copied.bytes, copied.sha256)
        } catch (e: Exception) {
            partFile.delete()
            ImportResult.Failed(failureOf(e))
        }
    }

    /** A full disk is the one failure the owner can fix, so it gets its own reason. */
    private fun failureOf(e: Exception): String =
        if (e is IOException && e.message?.let { "No space left" in it || "ENOSPC" in it } == true) "no-space" else "io:${e.javaClass.simpleName}"

    private fun replaceModelWithPart() {
        try {
            Files.move(partFile.toPath(), modelFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(partFile.toPath(), modelFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun discard(reason: String): ImportResult {
        partFile.delete()
        return ImportResult.Failed(reason)
    }

    private fun MessageDigest.hex(): String = digest().joinToString("") { "%02x".format(it) }

    companion object {
        const val FILE_NAME = "narrator.litertlm"

        /** Smaller than this cannot be a language model; it is an empty, truncated or wrong file. */
        const val MIN_BYTES = 1_000_000L

        /** Generous ceiling (Gemma 4 E2B is about 2.5 GB); stops a wrong, huge file from filling the phone. */
        const val MAX_BYTES = 4L * 1024 * 1024 * 1024

        /** Room to leave free on top of the file itself. */
        const val SPACE_MARGIN_BYTES = 64L * 1024 * 1024

        private const val BUFFER_BYTES = 64 * 1024
    }
}
