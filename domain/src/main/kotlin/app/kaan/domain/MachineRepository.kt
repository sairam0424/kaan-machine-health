package app.kaan.domain

import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Machines that loaded, plus the files that could not be read (so the UI can say so instead of hiding them). */
data class LoadedMachines(val machines: List<Machine>, val unreadableFiles: List<String>)

interface MachineRepository {
    fun loadAll(): LoadedMachines
    fun get(id: String): Machine?
    fun save(machine: Machine)
    fun delete(id: String)
}

/** One JSON file per machine, written atomically so a crash mid-write cannot corrupt a machine. */
class JsonFileMachineRepository(private val dir: File) : MachineRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        dir.mkdirs()
        check(dir.isDirectory) { "cannot use $dir as a machine folder" }
    }

    override fun loadAll(): LoadedMachines {
        sweepStaleTempFiles()
        val machines = ArrayList<Machine>()
        val unreadable = ArrayList<String>()
        for (file in dir.listFiles { f -> f.isFile && f.extension == "json" }.orEmpty()) {
            try {
                machines.add(json.decodeFromString(Machine.serializer(), file.readText()))
            } catch (e: Exception) {
                unreadable.add("${file.name}: ${e.message}")
            }
        }
        return LoadedMachines(machines.sortedBy { it.createdAtEpochMs }, unreadable)
    }

    /** Null when there is no such machine. Throws when the machine's file exists but cannot be read. */
    override fun get(id: String): Machine? {
        val file = fileFor(id)
        return if (file.isFile) json.decodeFromString(Machine.serializer(), file.readText()) else null
    }

    override fun save(machine: Machine) {
        val target = fileFor(machine.id)
        // A temp file of its own per save, so two overlapping saves of one machine cannot share it,
        // and the bytes reach the disk before the rename makes them the machine's file.
        // createTempFile needs a prefix of at least three characters; a machine id may be a single one.
        val temp = File.createTempFile("machine-${machine.id}-", ".json.tmp", dir)
        try {
            FileOutputStream(temp).use { out ->
                out.write(json.encodeToString(Machine.serializer(), machine).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    /** Throws when the file exists but cannot be removed, so the caller never reports a deletion that did not happen. */
    override fun delete(id: String) {
        Files.deleteIfExists(fileFor(id).toPath())
        // A crashed save can leave "machine-<id>-<digits>.json.tmp" with the machine's data in it: it goes with the machine.
        // The pattern is exact, so the temp file of machine "a-b" is never taken for machine "a"'s.
        val leftover = Regex("machine-${Regex.escape(id)}-\\d+\\.json\\.tmp")
        for (file in dir.listFiles { f -> f.isFile && leftover.matches(f.name) }.orEmpty()) Files.deleteIfExists(file.toPath())
    }

    /**
     * Removes temp files that an old crash left behind, so data the user deleted or replaced does not linger. A file
     * younger than [STALE_TEMP_MS] may be a save in progress and is left alone.
     */
    private fun sweepStaleTempFiles() {
        val cutoff = System.currentTimeMillis() - STALE_TEMP_MS
        val pattern = Regex("machine-.+-\\d+\\.json\\.tmp")
        for (file in dir.listFiles { f -> f.isFile && pattern.matches(f.name) && f.lastModified() < cutoff }.orEmpty()) {
            Files.deleteIfExists(file.toPath())
        }
    }

    private fun fileFor(id: String): File {
        require(Machine.ID_PATTERN.matches(id)) { "invalid machine id" }
        return File(dir, "$id.json")
    }

    private companion object {
        /** A save takes milliseconds; a temp file this old was left by a crash. */
        const val STALE_TEMP_MS = 10 * 60 * 1000L
    }
}
