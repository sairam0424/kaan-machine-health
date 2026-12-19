package app.kaan.domain

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse

/**
 * Raw microphone recordings are the most sensitive thing Kaan can write, so "deleted" must be true,
 * and a finished 30-second recording must never be lost to an over-long label.
 */
class CaptureHandlingTest {

    private fun folderWithAFile(root: File, name: String): File =
        File(root, name).also { it.mkdirs(); File(it, "audio.pcm").writeText("x") }

    @Test
    fun deletingEveryFolderIsCountedFolderByFolder() {
        val root = Files.createTempDirectory("kaan-del").toFile()
        try {
            val folders = listOf(folderWithAFile(root, "a"), folderWithAFile(root, "b"))
            assertEquals(CaptureFiles.Removal(removed = 2, failed = 0), CaptureFiles.deleteFolders(folders))
            assertTrue(folders.none { it.exists() })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun aFolderThatCannotBeRemovedIsReportedAsFailedNotAsDeleted() {
        val root = Files.createTempDirectory("kaan-del").toFile()
        val stuck = folderWithAFile(root, "stuck")
        val fine = folderWithAFile(root, "fine")
        try {
            // A read-only folder: the file inside cannot be unlinked, so deleteRecursively() returns false and does not throw.
            stuck.setWritable(false)
            assumeFalse(stuck.canWrite(), "running as a user who can write anywhere (for example root)")
            val removal = CaptureFiles.deleteFolders(listOf(fine, stuck))
            assertEquals(CaptureFiles.Removal(removed = 1, failed = 1), removal)
            assertTrue(stuck.exists(), "the recording is still on disk, so it must not be reported as deleted")
        } finally {
            stuck.setWritable(true)
            root.deleteRecursively()
        }
    }

    @Test
    fun aFolderThatIsAlreadyGoneCountsAsRemoved() {
        val gone = File(Files.createTempDirectory("kaan-del").toFile(), "never-existed")
        assertEquals(CaptureFiles.Removal(1, 0), CaptureFiles.deleteFolders(listOf(gone)))
    }

    @Test
    fun aLongLabelCannotMakeTheFolderNameTooLongToSave() {
        val name = CaptureFiles.folderName("20261219_203000", "x".repeat(400))
        assertTrue(name.length <= "20261219_203000_".length + CaptureFiles.MAX_LABEL_CHARS, "was ${name.length} characters")
        // The longest file name most file systems accept is 255 bytes.
        assertTrue(name.toByteArray().size < 255)
    }

    @Test
    fun theLabelIsReducedToSafeCharactersAndABlankOneBecomesCapture() {
        assertEquals("20261219_203000_idle_table_1", CaptureFiles.folderName("20261219_203000", " idle table/1 "))
        assertEquals("20261219_203000_capture", CaptureFiles.folderName("20261219_203000", "   "))
        assertFalse(CaptureFiles.folderName("20261219_203000", "../../etc").contains('/'))
    }

    @Test
    fun aMachineWithAOneOrTwoCharacterIdCanBeSavedAndReadBack() {
        val repo = JsonFileMachineRepository(Files.createTempDirectory("kaan-ids").toFile())
        for (id in listOf("a", "ab", "7", "abc")) {
            repo.save(Machine(id, "machine $id", MachineKind.PUMP, 1L))
            assertNotNull(repo.get(id), "machine '$id' must be saved")
        }
    }
}
