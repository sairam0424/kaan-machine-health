package app.kaan.domain

import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Storage behaviour that the happy-path repository tests do not reach. */
class MachineRepositoryHardeningTest {

    private fun machine(id: String, createdAt: Long, name: String = "Pump") =
        Machine(id = id, name = name, kind = MachineKind.PUMP, createdAtEpochMs = createdAt)

    private fun repoDir() = Files.createTempDirectory("kaan-repo").toFile().also { it.deleteOnExit() }

    @Test
    fun machinesListInTheOrderTheyWereCreatedNotInFileNameOrder() {
        val repo = JsonFileMachineRepository(repoDir())
        // The file names sort the opposite way round to the creation times.
        repo.save(machine("m-a", createdAt = 9L))
        repo.save(machine("m-b", createdAt = 1L))
        assertEquals(listOf("m-b", "m-a"), repo.loadAll().machines.map { it.id })
    }

    @Test
    fun aLeftoverTempFileFromACrashedSaveIsIgnored() {
        val dir = repoDir()
        val repo = JsonFileMachineRepository(dir)
        repo.save(machine("m-1", 1L))
        dir.resolve("m-1-123.json.tmp").writeText("{ half a machine")
        val loaded = repo.loadAll()
        assertEquals(1, loaded.machines.size)
        assertTrue(loaded.unreadableFiles.isEmpty(), loaded.unreadableFiles.toString())
    }

    @Test
    fun aCorruptMachineFileIsReportedByTheListAndRefusedByGet() {
        val dir = repoDir()
        val repo = JsonFileMachineRepository(dir)
        repo.save(machine("m-1", 1L))
        dir.resolve("m-2.json").writeText("not json")
        val loaded = repo.loadAll()
        assertEquals(listOf("m-1"), loaded.machines.map { it.id })
        assertEquals(1, loaded.unreadableFiles.size)
        assertFails { repo.get("m-2") }
        assertNotNull(repo.get("m-1"))
    }

    @Test
    fun overlappingSavesOfOneMachineNeverLeaveACorruptFile() {
        val dir = repoDir()
        val repo = JsonFileMachineRepository(dir)
        val pool = Executors.newFixedThreadPool(8)
        try {
            (1..200).map { i -> pool.submit { repo.save(machine("m-1", 1L, name = "Pump $i")) } }.forEach { it.get() }
        } finally {
            pool.shutdown()
        }
        val loaded = repo.loadAll()
        assertEquals(1, loaded.machines.size)
        assertTrue(loaded.unreadableFiles.isEmpty(), loaded.unreadableFiles.toString())
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") }, "temp files must not be left behind")
    }
}
