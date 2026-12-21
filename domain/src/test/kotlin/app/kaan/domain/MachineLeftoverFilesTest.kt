package app.kaan.domain

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * "Delete this machine" promises its history is removed from the phone. A save writes a temporary file first, and a crash
 * can leave that file behind with the machine's data in it: deleting the machine has to remove it too, and the leftovers of
 * crashes in the past are swept away when the machines are loaded.
 */
class MachineLeftoverFilesTest {

    private fun machine(id: String) = Machine(id = id, name = "Pump", kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun repoDir() = Files.createTempDirectory("kaan-leftovers").toFile().also { it.deleteOnExit() }

    @Test
    fun deletingAMachineAlsoRemovesALeftoverTempFileOfThatMachine() {
        val dir = repoDir()
        val repo = JsonFileMachineRepository(dir)
        repo.save(machine("m-1"))
        // Made the way save() makes its temp file, so a change to that naming breaks this test instead of slipping past it.
        val leftover = File.createTempFile("machine-m-1-", ".json.tmp", dir).also { it.writeText("{ half of the machine's history") }
        repo.delete("m-1")
        assertFalse(dir.resolve("m-1.json").exists(), "the machine file")
        assertFalse(leftover.exists(), "the leftover of a crashed save of this machine")
    }

    @Test
    fun deletingAMachineLeavesAnotherMachinesTempFileAlone() {
        val dir = repoDir()
        val repo = JsonFileMachineRepository(dir)
        repo.save(machine("a"))
        // Machine ids may contain '-', so "a-b" starts with "a-": its temp file must not be taken for machine "a"'s.
        val other = File.createTempFile("machine-a-b-", ".json.tmp", dir).also { it.writeText("save of a-b in progress") }
        repo.delete("a")
        assertTrue(other.exists(), "the temp file of machine a-b")
    }

    @Test
    fun loadingSweepsStaleTempFilesButNotOnesThatMayBeASaveInProgress() {
        val dir = repoDir()
        val stale = File.createTempFile("machine-x-", ".json.tmp", dir).also { it.writeText("old"); it.setLastModified(System.currentTimeMillis() - 3_600_000L) }
        val fresh = File.createTempFile("machine-y-", ".json.tmp", dir).also { it.writeText("new") }
        val unrelated = dir.resolve("notes.json.tmp").also { it.writeText("not ours"); it.setLastModified(System.currentTimeMillis() - 3_600_000L) }
        JsonFileMachineRepository(dir).loadAll()
        assertFalse(stale.exists(), "a leftover from a long-ago crash")
        assertTrue(fresh.exists(), "might be a save in progress")
        assertTrue(unrelated.exists(), "not a Kaan temp file")
    }
}
