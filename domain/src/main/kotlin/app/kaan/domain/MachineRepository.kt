package app.kaan.domain

import kotlinx.serialization.json.Json
import java.io.File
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

    override fun get(id: String): Machine? {
        val file = fileFor(id)
        return if (file.isFile) json.decodeFromString(Machine.serializer(), file.readText()) else null
    }

    override fun save(machine: Machine) {
        val target = fileFor(machine.id)
        val temp = File(dir, "${machine.id}.json.tmp")
        temp.writeText(json.encodeToString(Machine.serializer(), machine))
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun delete(id: String) {
        fileFor(id).delete()
    }

    private fun fileFor(id: String): File {
        require(Machine.ID_PATTERN.matches(id)) { "invalid machine id" }
        return File(dir, "$id.json")
    }
}
