package app.kaan.ui.theme

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeChoiceTest {
    @Test
    fun lightIsTheFirstLookAndNothingSavedMeansLight() {
        assertEquals(ThemeChoice.LIGHT, ThemeChoice.DEFAULT)
        assertEquals(ThemeChoice.LIGHT, ThemeChoice.fromSaved(null))
    }

    @Test
    fun aNameThisVersionDoesNotKnowFallsBackToLight() {
        assertEquals(ThemeChoice.LIGHT, ThemeChoice.fromSaved("SEPIA"))
        assertEquals(ThemeChoice.DARK, ThemeChoice.fromSaved("DARK"))
        assertEquals(ThemeChoice.SYSTEM, ThemeChoice.fromSaved("SYSTEM"))
    }

    @Test
    fun onlyThePhoneSettingFollowsThePhone() {
        for (systemIsDark in listOf(true, false)) {
            assertFalse(ThemeChoice.LIGHT.isDark(systemIsDark), "light stays light on a dark phone")
            assertTrue(ThemeChoice.DARK.isDark(systemIsDark), "dark stays dark on a light phone")
            assertEquals(systemIsDark, ThemeChoice.SYSTEM.isDark(systemIsDark))
        }
    }
}
