package app.kaan.ui

import app.kaan.ui.theme.statusPalette
import app.kaan.ui.components.PrintKey
import app.kaan.domain.CheckStatus
import androidx.compose.foundation.layout.width
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kaan.CheckPhase
import app.kaan.domain.Language
import app.kaan.ui.components.TickDial
import app.kaan.ui.theme.KaanTheme
import app.kaan.ui.theme.ThemeChoice
import app.kaan.ui.voice.LearningPrint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What a screen reader is given by the pieces of the "Ink and Signal" look, and whether the check screen still fits on a
 * small phone. Like the other instrumented tests these read the semantics tree and the layout, not how anything sounds.
 */
class DesignSemanticsTest {
    @get:Rule
    val rule = createComposeRule()

    private val hasRange = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    private val isLive = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun theTickDialIsOneSpokenItemWhoseNumberAndCaptionAreNotReadSeparatelyAndIsNeverLive() {
        val spoken = "Recording: 12 of 30 seconds"
        rule.setContent { KaanTheme { TickDial(seconds = 12, total = 30, caption = "of 30 seconds", description = spoken) } }
        rule.onNodeWithContentDescription(spoken).assertExists().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        rule.onNodeWithText("12").assertDoesNotExist()
        rule.onNodeWithText("of 30 seconds").assertDoesNotExist()
    }

    @Test
    fun theLearningPictureIsOneSpokenSentence() {
        val spoken = "2 of 3 normal checks done"
        rule.setContent { KaanTheme { LearningPrint(machine = null, done = 2, total = 3, description = spoken) } }
        rule.onNodeWithContentDescription(spoken).assertExists()
    }

    @Test
    fun theAppearanceChoicesAreThreeRadioButtonsAndSayWhichIsChosen() {
        var picked: ThemeChoice? = null
        rule.setContent {
            KaanTheme { AppearanceDialog(Language.EN, current = ThemeChoice.LIGHT, onPick = { picked = it }, onDismiss = {}) }
        }
        rule.onAllNodes(hasRole(Role.RadioButton)).assertCountEquals(3)
        rule.onNodeWithText("Light").assertIsSelected()
        rule.onNodeWithText("Dark").assertIsNotSelected().performClick()
        assertEquals(ThemeChoice.DARK, picked)
    }

    /** 360 x 568 dp is what is left of a 360 x 640 phone under its status and navigation bars. */
    private fun checkScreenOnASmallPhone(fontScale: Float, lang: Language, phase: CheckPhase) {
        rule.setContent {
            val density = LocalDensity.current
            val config = Configuration(LocalConfiguration.current).apply { screenWidthDp = 360; screenHeightDp = 640 }
            CompositionLocalProvider(LocalConfiguration provides config, LocalDensity provides Density(density.density, fontScale)) {
                KaanTheme(language = lang) {
                    Box(Modifier.size(360.dp, 568.dp)) { CheckingFrame("Test pump", lang, phase, onCancel = {}) }
                }
            }
        }
    }

    private val quiet = CheckPhase.Recording(9_000L, 30_000L, vibration = 0f, sound = 0f)

    @Test
    fun onASmallPhoneTheMetersTheHintAndCancelAreAllInViewAtNormalText() {
        checkScreenOnASmallPhone(1.0f, Language.EN, quiet)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Very little vibration so far", substring = true).assertIsDisplayed()
        val meters = rule.onAllNodes(hasRange)
        meters.assertCountEquals(2)
        // Wholly above the pinned bar, not only partly in view: "displayed" alone would pass a meter half under the fade.
        val barTop = rule.onNodeWithText("Cancel").getUnclippedBoundsInRoot().top
        for (i in 0..1) {
            meters[i].assertIsDisplayed()
            val bottom = meters[i].getUnclippedBoundsInRoot().bottom
            assertTrue("meter $i ends at $bottom, under the bar that starts at $barTop", bottom <= barTop)
        }
    }

    @Test
    fun onASmallPhoneTheMetersAreWhollyAboveTheBarInHindiToo() {
        checkScreenOnASmallPhone(1.0f, Language.HI, quiet)
        val meters = rule.onAllNodes(hasRange)
        meters.assertCountEquals(2)
        // The Hindi hint is a line longer than the English one, and Hindi lines are taller: the meters still have to clear the bar.
        val barTop = rule.onNodeWithText("रद्द करें").getUnclippedBoundsInRoot().top
        for (i in 0..1) {
            val bottom = meters[i].getUnclippedBoundsInRoot().bottom
            assertTrue("meter $i ends at $bottom, under the bar that starts at $barTop", bottom <= barTop)
        }
    }

    /**
     * The test above measures to the top of the Cancel button. The body really ends at the pinned bar's top edge, which is
     * the bar's 12 dp inner padding higher, and it fades over its last 14 dp (Frame.kt). A meter has to clear both to be read
     * at full strength, so this measures to the top of the fade.
     */
    private fun assertMetersClearTheFade(cancelLabel: String) {
        val meters = rule.onAllNodes(hasRange)
        meters.assertCountEquals(2)
        val cancelTop = rule.onNodeWithText(cancelLabel).getUnclippedBoundsInRoot().top
        val fadeTop = cancelTop - 12.dp - 14.dp
        for (i in 0..1) {
            val bottom = meters[i].getUnclippedBoundsInRoot().bottom
            assertTrue("meter $i ends at $bottom, inside the fade that starts at $fadeTop", bottom <= fadeTop)
        }
    }

    @Test
    fun onASmallPhoneBothMetersClearThePinnedBarsFadeAtNormalText() {
        checkScreenOnASmallPhone(1.0f, Language.EN, quiet)
        assertMetersClearTheFade("Cancel")
    }

    @Test
    fun onASmallPhoneBothMetersClearThePinnedBarsFadeInHindiToo() {
        checkScreenOnASmallPhone(1.0f, Language.HI, quiet)
        assertMetersClearTheFade("रद्द करें")
    }

    @Test
    fun onASmallPhoneAtTextSizeOnePointThreeTheVibrationMeterAndCancelStayInView() {
        checkScreenOnASmallPhone(1.3f, Language.EN, quiet)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        // At large text the hint is in the pinned bar, and the body drops the decorations so the dial and the meters come first.
        // The Vibration meter (is the phone pressed on a machine that shakes?) must be in view. The Sound meter, under it, is not on
        // a 360 x 640 phone at this size: that is a known limit (see the changelog), so this test pins the part that must hold.
        val meters = rule.onAllNodes(hasRange)
        meters.assertCountEquals(2)
        meters[0].assertIsDisplayed()
    }

    @Test
    fun theQuietHintIsStillTheOnlyExtraLiveRegionOnASmallPhone() {
        checkScreenOnASmallPhone(1.0f, Language.EN, quiet)
        // The headline, the progress line and the hint: three live regions, and the tip that the hint replaces is not one.
        rule.onAllNodes(isLive).assertCountEquals(3)
        rule.onNodeWithText("Very little vibration so far", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    /** 292 dp is what a 360 dp phone leaves inside the result card. At double text size the three key items cannot share a line. */
    private fun printKeyOnANarrowCardAtDoubleText(lang: Language) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2.0f)) {
                KaanTheme(language = lang) {
                    Box(Modifier.width(292.dp)) { PrintKey(lang, statusPalette(CheckStatus.CHANGED), CheckStatus.CHANGED) }
                }
            }
        }
    }

    @Test
    fun theVoicePrintKeyKeepsEveryLabelReadableAtDoubleText() {
        printKeyOnANarrowCardAtDoubleText(Language.EN)
        for (label in listOf("usual", "latest check", "where it differs")) {
            val bounds = rule.onNodeWithText(label).getUnclippedBoundsInRoot()
            val width = bounds.right - bounds.left
            assertTrue("\"$label\" is only $width wide", width >= 60.dp)
            assertTrue("\"$label\" ends at ${bounds.right}, outside the card", bounds.right <= 292.dp)
        }
    }
}

