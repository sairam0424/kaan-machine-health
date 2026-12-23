package app.kaan.ui.components

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Test

/** In Hindi, English words inside Hindi text are set in the Latin face (the Devanagari face has no Latin letters). */
class KTextTest {
    private fun runs(text: String): List<String> {
        val annotated = assertNotNull(withLatinRuns(text))
        return annotated.spanStyles.map { text.substring(it.start, it.end) }
    }

    @Test
    fun theBrandNameInsideAHindiSentenceIsOneLatinRun() {
        assertEquals(listOf("Kaan"), runs("Kaan अभी क्या महसूस और सुन रहा है"))
    }

    @Test
    fun aTwoWordEnglishNameIsOneRunAndIsNotSplitAtItsSpace() {
        assertEquals(listOf("Borewell pump"), runs("Borewell pump हटाएँ?"))
    }

    @Test
    fun unitsAndNamesAreSeparateRunsAndDigitsStayInTheDevanagariFace() {
        assertEquals(listOf("Hz", "dB"), runs("22-31 Hz, 10 dB ज़्यादा"))
    }

    @Test
    fun textWithOnlyOneScriptNeedsNoRuns() {
        assertNull(withLatinRuns("Kaan"))
        assertNull(withLatinRuns("सामान्य स्थिति"))
        assertNull(withLatinRuns("22 9"))
    }
}
