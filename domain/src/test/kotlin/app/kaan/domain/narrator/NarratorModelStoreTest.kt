package app.kaan.domain.narrator

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NarratorModelStoreTest {
    private fun dir(): File = Files.createTempDirectory("kaan-model").toFile()
    private fun bytes(n: Int, seed: Long = 1): ByteArray = ByteArray(n).also { Random(seed).nextBytes(it) }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Test
    fun anEmptyFolderHasNoModel() {
        assertEquals(NarratorModelStore.Status.NotInstalled, NarratorModelStore(dir()).status())
    }

    @Test
    fun aFileThatIsFarTooSmallToBeAModelIsInvalid() {
        val d = dir()
        File(d, NarratorModelStore.FILE_NAME).writeBytes(ByteArray(10))
        assertEquals(NarratorModelStore.Status.Invalid("too-small"), NarratorModelStore(d).status())
    }

    @Test
    fun importingCopiesTheFileAndReportsItsSizeAndHash() {
        val d = dir()
        val data = bytes(2_000_000)
        val store = NarratorModelStore(d)
        val r = assertIs<NarratorModelStore.ImportResult.Ok>(store.import(ByteArrayInputStream(data)))
        assertEquals(2_000_000L, r.bytes)
        assertEquals(sha(data), r.sha256)
        assertEquals(NarratorModelStore.Status.Ready(2_000_000L), store.status())
        assertEquals(sha(data), store.sha256())
        assertTrue(d.listFiles()!!.none { it.name.endsWith(".part") }, "no half-copied file is left behind")
    }

    @Test
    fun anExpectedHashIsCheckedWhateverItsCaseAndAMismatchInstallsNothing() {
        val data = bytes(1_500_000)
        val ok = NarratorModelStore(dir()).import(ByteArrayInputStream(data), expectedSha256 = sha(data).uppercase())
        assertIs<NarratorModelStore.ImportResult.Ok>(ok)

        val d = dir()
        val store = NarratorModelStore(d)
        val bad = store.import(ByteArrayInputStream(data), expectedSha256 = "0".repeat(64))
        assertEquals(NarratorModelStore.ImportResult.Failed("hash-mismatch"), bad)
        assertEquals(NarratorModelStore.Status.NotInstalled, store.status())
        assertTrue(d.listFiles()!!.isEmpty())
    }

    @Test
    fun aFailedImportNeverReplacesTheModelThatWorks() {
        val d = dir()
        val store = NarratorModelStore(d)
        val good = bytes(1_200_000, seed = 5)
        assertIs<NarratorModelStore.ImportResult.Ok>(store.import(ByteArrayInputStream(good)))

        val result = store.import(ByteArrayInputStream(bytes(1_300_000, seed = 6)), expectedSha256 = "f".repeat(64))
        assertIs<NarratorModelStore.ImportResult.Failed>(result)
        assertEquals(sha(good), store.sha256(), "the earlier model is still the installed one")
        assertTrue(d.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun aReadThatFailsHalfWayLeavesNothingBehind() {
        val d = dir()
        val store = NarratorModelStore(d)
        val flaky = object : InputStream() {
            var served = 0
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (served >= 500_000) throw IOException("storage went away")
                val n = minOf(len, 100_000)
                served += n
                return n
            }
        }
        val r = assertIs<NarratorModelStore.ImportResult.Failed>(store.import(flaky))
        assertTrue(r.reason.startsWith("io:"), r.reason)
        assertEquals(NarratorModelStore.Status.NotInstalled, store.status())
        assertTrue(d.listFiles()!!.isEmpty())
    }

    @Test
    fun aFileThatIsTooSmallOrTooBigIsRefused() {
        val d = dir()
        val store = NarratorModelStore(d)
        assertEquals(NarratorModelStore.ImportResult.Failed("too-small"), store.import(ByteArrayInputStream(ByteArray(100))))
        assertEquals(NarratorModelStore.ImportResult.Failed("too-large"), store.import(ByteArrayInputStream(bytes(2_000_000)), maxBytes = 1_500_000))
        assertTrue(d.listFiles()!!.isEmpty())
    }

    @Test
    fun removingDeletesTheModelAndSaysSo() {
        val store = NarratorModelStore(dir())
        assertFalse(store.remove(), "nothing to remove")
        store.import(ByteArrayInputStream(bytes(1_100_000)))
        assertTrue(store.remove())
        assertEquals(NarratorModelStore.Status.NotInstalled, store.status())
    }
    @Test
    fun aDeclaredSizeThatIsAlreadyTooLargeIsRefusedWithoutReadingAByte() {
        val neverRead = object : InputStream() {
            override fun read(): Int = throw AssertionError("the file must not be read")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw AssertionError("the file must not be read")
        }
        val d = dir()
        val r = NarratorModelStore(d).import(neverRead, maxBytes = 1_000_000, declaredBytes = 5_000_000)
        assertEquals(NarratorModelStore.ImportResult.Failed("too-large"), r)
        assertTrue(d.listFiles()!!.isEmpty())
    }

    @Test
    fun aDeclaredSizeBiggerThanTheFreeSpaceIsRefusedBeforeCopying() {
        val d = dir()
        val r = NarratorModelStore(d).import(ByteArrayInputStream(bytes(1_500_000)), maxBytes = Long.MAX_VALUE, declaredBytes = Long.MAX_VALUE)
        assertEquals(NarratorModelStore.ImportResult.Failed("no-space"), r)
        assertTrue(d.listFiles()!!.isEmpty())
    }

    @Test
    fun aDeclaredSizeThatFitsDoesNotGetInTheWay() {
        val data = bytes(1_500_000)
        val r = NarratorModelStore(dir()).import(ByteArrayInputStream(data), declaredBytes = data.size.toLong())
        assertIs<NarratorModelStore.ImportResult.Ok>(r)
    }

    @Test
    fun aPartialCopyLeftByACrashIsDiscardedAndTheInstalledModelIsKept() {
        val d = dir()
        val store = NarratorModelStore(d)
        store.import(ByteArrayInputStream(bytes(1_200_000, seed = 9)))
        val before = store.sha256()
        File(d, NarratorModelStore.FILE_NAME + ".part").writeBytes(ByteArray(4_000_000))
        assertTrue(store.discardLeftovers(), "something was removed")
        assertEquals(listOf(NarratorModelStore.FILE_NAME), d.listFiles()!!.map { it.name })
        assertEquals(before, store.sha256())
        assertFalse(store.discardLeftovers(), "nothing left to remove the second time")
    }
    @Test
    fun aFullDiskDuringTheCopyIsReportedAsNoSpace() {
        val d = dir()
        val full = object : InputStream() {
            var served = 0
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (served >= 300_000) throw IOException("write failed: ENOSPC (No space left on device)")
                val n = minOf(len, 100_000)
                served += n
                return n
            }
        }
        assertEquals(NarratorModelStore.ImportResult.Failed("no-space"), NarratorModelStore(d).import(full))
        assertTrue(d.listFiles()!!.isEmpty())
    }

    @Test
    fun aSecondSuccessfulImportReplacesTheFirstAndTheHashFollows() {
        val d = dir()
        val store = NarratorModelStore(d)
        val first = bytes(1_100_000, seed = 1)
        val second = bytes(1_300_000, seed = 2)
        assertIs<NarratorModelStore.ImportResult.Ok>(store.import(ByteArrayInputStream(first)))
        assertEquals(sha(first), store.sha256())
        assertIs<NarratorModelStore.ImportResult.Ok>(store.import(ByteArrayInputStream(second)))
        assertEquals(sha(second), store.sha256())
        assertEquals(NarratorModelStore.Status.Ready(1_300_000L), store.status())
        assertEquals(listOf(NarratorModelStore.FILE_NAME), d.listFiles()!!.map { it.name })
    }
}
