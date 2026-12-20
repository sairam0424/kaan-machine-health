package app.kaan.domain

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * ENG-6 of the v0.5.0 review: a machine name had no length limit, so a long pasted name was saved and shown everywhere.
 * The v0.5.1 review added that the cut must fall between whole characters (a Devanagari conjunct, a vowel sign, an accent,
 * a joined emoji), that a typed trailing space survives the cut ([MachineNames.cut]) but not the saved name
 * ([MachineNames.capped]), and that a name saved before the limit is cut in the shared check record too.
 */
class MachineNameCapTest {

    private val max = MachineNames.MAX_CHARS

    /** A conjunct: क + virama + ष, three units that are one letter to a reader. */
    private val conjunct = "क्ष"

    /** न म स + virama + त + vowel sign: the virama joins स to त, and the vowel sign belongs to त. */
    private val namaste = "नमस्ते"

    private val smile = "\uD83D\uDE00"

    /** An e followed by a combining acute accent: two units, one visible letter. */
    private val eAcute = "e\u0301"

    /** Man, woman, girl joined by zero width joiners: eight units, one emoji. */
    private val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"

    private val markCategories = setOf(
        CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK,
    )

    private fun a(count: Int) = "a".repeat(count)

    @Test
    fun aShortNameIsOnlyTrimmed() {
        assertEquals("Pump", MachineNames.capped("  Pump  ", max))
    }

    @Test
    fun aNameOfExactlyTheLimitIsKeptWhole() {
        val name = a(max)
        assertEquals(name, MachineNames.capped(name, max))
        assertEquals(name, MachineNames.cut(name, max))
        assertEquals(name, MachineNames.cut(a(max + 1), max))
    }

    @Test
    fun aLongPastedNameIsCutToTheLimit() {
        val out = MachineNames.capped("x".repeat(500), max)
        assertEquals(max, out.length)
    }

    @Test
    fun theCutIsTrimmedAgainSoTheNameNeverEndsInASpace() {
        val name = a(39) + " " + "b".repeat(20)
        assertEquals(a(39), MachineNames.capped(name, max))
    }

    @Test
    fun cutKeepsASpaceAtTheEndOfTheCutSoTypingASpaceWorksButCappedDropsIt() {
        val name = a(39) + " " + "b".repeat(20)
        assertEquals(a(39) + " ", MachineNames.cut(name, max))
        assertEquals(a(39), MachineNames.capped(name, max))
        // Text that already fits is returned as it is, spaces and all: the person is still typing.
        assertEquals("  Pump  ", MachineNames.cut("  Pump  ", max))
        assertEquals("Pump ", MachineNames.cut("Pump ", max))
    }

    @Test
    fun theCutNeverSplitsAnEmojiInHalf() {
        val splitting = MachineNames.capped(a(39) + smile + "b", max)
        assertEquals(a(39), splitting)
        assertTrue(splitting.none { it.isSurrogate() }, "no half of an emoji is left")
        val fitting = MachineNames.capped(a(38) + smile + "b", max)
        assertEquals(a(38) + smile, fitting)
    }

    @Test
    fun anEmojiJoinedByZeroWidthJoinersIsKeptOrDroppedWhole() {
        assertEquals(a(35), MachineNames.cut(a(35) + family + "b", max))
        assertEquals(a(32) + family, MachineNames.cut(a(32) + family + "b".repeat(10), max))
    }

    @Test
    fun aDevanagariConjunctAtTheCutIsNeverSplitSoTheNameDoesNotEndInAHalfLetter() {
        // A plain take(40) would keep the क and drop the virama and ष (cut at 39), or keep क and the virama and drop ष (cut at 38).
        assertEquals(a(39), MachineNames.cut(a(39) + conjunct + "bcd", max))
        assertEquals(a(38), MachineNames.cut(a(38) + conjunct + "bcd", max))
        // When the whole conjunct fits, it stays.
        assertEquals(a(37) + conjunct, MachineNames.cut(a(37) + conjunct + "bcd", max))
    }

    @Test
    fun aVowelSignIsNeverCutOffItsLetter() {
        // क + े is one letter; take(40) would leave a bare क.
        assertEquals(a(39), MachineNames.cut(a(39) + "के" + "b", max))
        assertEquals(a(38) + "के", MachineNames.cut(a(38) + "के" + "b", max))
    }

    @Test
    fun aHindiWordWithAViramaAtTheCutKeepsOnlyWholeLetters() {
        // The same word at three alignments: every one ends after न म, never on the half letter स.
        for (prefix in 36..38) {
            assertEquals(a(prefix) + "नम", MachineNames.cut(a(prefix) + namaste, max), "prefix $prefix")
        }
    }

    @Test
    fun aCombiningAccentIsNeverCutOffItsLetter() {
        assertEquals(a(39), MachineNames.cut(a(39) + eAcute + "b", max))
        assertEquals(a(38) + eAcute, MachineNames.cut(a(38) + eAcute + "b", max))
    }

    @Test
    fun aNameOfExactlyTheLimitInHindiLettersIsKeptWhole() {
        val name = conjunct.repeat(13) + "क"
        assertEquals(max, name.length)
        assertEquals(name, MachineNames.capped(name, max))
        assertEquals(name, MachineNames.cut(name + "क", max))
    }

    @Test
    fun noAlignmentOfTheCutLeavesAHalfCharacterOrGoesOverTheLimit() {
        val unit = namaste + conjunct + "कि" + smile + eAcute + family + " "
        for (prefix in 0..45) {
            val text = a(prefix) + unit.repeat(3)
            val out = MachineNames.cut(text, max)
            assertTrue(out.length <= max, "prefix $prefix: ${out.length} units")
            assertTrue(text.startsWith(out), "prefix $prefix: the cut is the start of the text")
            if (out.length < text.length) {
                val last = out.lastOrNull()
                val next = text[out.length]
                assertFalse(last != null && (last == '\u094D' || last == '\u200D' || last.isHighSurrogate()), "prefix $prefix ends half-way: $out")
                assertFalse(next == '\u200D' || next == '\u200C' || next.category in markCategories, "prefix $prefix leaves a mark behind: $out")
            }
        }
    }

    @Test
    fun whenEvenTheFirstCharacterDoesNotFitTheResultIsEmpty() {
        assertEquals("", MachineNames.cut(smile + "b", 1))
        assertEquals("", MachineNames.capped(smile + "b", 1))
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
        assertFailsWith<IllegalArgumentException> { MachineNames.cut("x", 0) }
        assertFailsWith<IllegalArgumentException> { MachineNames.cut("", -1) }
    }

    private fun machineNamed(name: String) = Machine(id = "m1", name = name, kind = MachineKind.PUMP, createdAtEpochMs = 1L)

    private fun recordHeading(name: String, lang: Language): String =
        Explainer.reportLines(machineNamed(name), null, lang, ZoneId.of("UTC")).first()

    @Test
    fun aLongNameSavedBeforeTheLimitIsCutInTheSharedCheckRecord() {
        for (lang in Language.entries) {
            val prefix = recordHeading("Pump", lang).removeSuffix("Pump")
            assertTrue(prefix.isNotBlank(), "the heading words come before the name ($lang)")
            assertEquals(prefix + "x".repeat(max), recordHeading("x".repeat(300), lang), "$lang")
        }
    }

    @Test
    fun aShortNameIsShownTrimmedAndABlankNameIsLeftAsItIsInTheSharedCheckRecord() {
        assertEquals("Machine check record: Pump", recordHeading("  Pump ", Language.EN))
        for (lang in Language.entries) {
            val prefix = recordHeading("Pump", lang).removeSuffix("Pump")
            // The cap would make a blank name empty, so the record keeps the name as it is.
            assertEquals(prefix + "   ", recordHeading("   ", lang), "$lang")
        }
    }
}
