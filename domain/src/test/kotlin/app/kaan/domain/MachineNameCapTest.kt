package app.kaan.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** ENG-6 of the v0.5.0 review: a machine name had no length limit, so a long pasted name was saved and shown everywhere. */
class MachineNameCapTest {

    private val max = 40

    @Test
    fun aShortNameIsOnlyTrimmed() {
        assertEquals("Pump", MachineNames.capped("  Pump  ", max))
    }

    @Test
    fun aNameOfExactlyTheLimitIsKeptWhole() {
        val name = "a".repeat(max)
        assertEquals(name, MachineNames.capped(name, max))
    }

    @Test
    fun aLongPastedNameIsCutToTheLimit() {
        val out = MachineNames.capped("x".repeat(500), max)
        assertEquals(max, out.length)
    }

    @Test
    fun theCutIsTrimmedAgainSoTheNameNeverEndsInASpace() {
        val name = "a".repeat(39) + " " + "b".repeat(20)
        assertEquals("a".repeat(39), MachineNames.capped(name, max))
    }

    @Test
    fun theCutNeverSplitsAnEmojiInHalf() {
        val smile = "\uD83D\uDE00"
        val splitting = MachineNames.capped("a".repeat(39) + smile + "b", max)
        assertEquals("a".repeat(39), splitting)
        assertTrue(splitting.none { it.isSurrogate() }, "no half of an emoji is left")
        val fitting = MachineNames.capped("a".repeat(38) + smile + "b", max)
        assertEquals("a".repeat(38) + smile, fitting)
    }

    @Test
    fun aHindiNameIsCountedInCharactersAndTrimmedAfterTheCut() {
        val name = "मशीन ".repeat(20)
        val out = MachineNames.capped(name, max)
        assertEquals("मशीन ".repeat(8).trim(), out)
        assertTrue(out.length <= max)
    }

    @Test
    fun aNameOfOnlySpacesBecomesEmptySoTheCallerUsesItsDefaultName() {
        assertEquals("", MachineNames.capped("   ", max))
        assertEquals("", MachineNames.capped("", max))
    }

    @Test
    fun aLimitBelowOneIsRefused() {
        assertFailsWith<IllegalArgumentException> { MachineNames.capped("x", 0) }
    }
}
