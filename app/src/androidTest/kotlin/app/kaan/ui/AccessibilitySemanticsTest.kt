package app.kaan.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kaan.CheckPhase
import app.kaan.domain.CheckStatus
import app.kaan.domain.Language
import app.kaan.domain.SampleMachine
import app.kaan.ui.components.KCard
import app.kaan.ui.components.LanguageToggle
import app.kaan.ui.components.LevelMeter
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ProgressRing
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.TextAction
import app.kaan.ui.theme.KaanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What a screen reader can rely on, checked on a device or emulator. These assert the semantics the app sets
 * (names, roles, selected state, headings, live regions, range values) and the 56 dp touch size, not how anything
 * looks. They do NOT replace listening with TalkBack: they cannot say how a phrase sounds, in English or in Hindi.
 *
 * The automated Accessibility Test Framework checks (contrast, label, target size from the framework) need Android 14
 * or later, so they are not here: the only emulator image used for this app is Android 11.
 */
class AccessibilitySemanticsTest {

    @get:Rule
    val rule = createComposeRule()

    // The sizes the design promises (README section 11a), written out here on purpose: comparing with the app's own
    // constants would still pass if someone shrank them.
    private val MIN_TOUCH = 56.dp
    private val MIN_PRIMARY_BUTTON = 64.dp

    private val isPolite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
    private val isNotLive = SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion)
    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    /** 25 of 30 seconds in, with no vibration felt at all: the amber hint is showing. */
    private fun quietRecording() = CheckPhase.Recording(25_000L, 30_000L, vibration = 0f, sound = 0f)

    @Test
    fun theRecordingRingIsOneSpokenItemAndNeverALiveRegion() {
        val spoken = "Recording: 12 of 30 seconds"
        rule.setContent {
            KaanTheme { ProgressRing(progress = 0.4f, size = 200.dp, description = spoken) { Text("12"); Text("of 30 seconds") } }
        }
        rule.onNodeWithContentDescription(spoken).assertExists().assert(isNotLive)
        // The digit and caption inside are not read as separate items: it would say "12" and "of 30 seconds" again.
        rule.onNodeWithText("12").assertDoesNotExist()
        rule.onNodeWithText("of 30 seconds").assertDoesNotExist()
    }

    @Test
    fun aLevelMeterIsAValueWithAStateWordAndNeverALiveRegion() {
        rule.setContent { KaanTheme { LevelMeter(level = 0.62f, markAt = 0.4f, stateDescription = "62 percent, Enough") } }
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.62f, 0f..1f)))
            .assertExists()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "62 percent, Enough"))
            .assert(isNotLive)
    }

    @Test
    fun theRecordingMilestoneIsAPoliteLiveRegionThatFollowsTheSecond() {
        var seconds by mutableIntStateOf(0)
        rule.setContent { KaanTheme { MilestoneAnnouncement(seconds, totalSeconds = 30, lang = Language.EN) } }

        rule.onNodeWithContentDescription("30 seconds to go").assertExists().assert(isPolite)
        seconds = 10
        rule.onNodeWithContentDescription("10 seconds done, 20 to go").assertExists().assert(isPolite)
        seconds = 25
        rule.onNodeWithContentDescription("Last 5 seconds").assertExists().assert(isPolite)
    }

    @Test
    fun theRecordingMilestoneIsSpokenInHindiToo() {
        rule.setContent { KaanTheme { MilestoneAnnouncement(25, totalSeconds = 30, lang = Language.HI) } }
        rule.onNodeWithContentDescription("आख़िरी 5 सेकंड").assertExists().assert(isPolite)
    }

    @Test
    fun theRecordingScreenSpeaksItsProgressPolitelyAndKeepsTheRingSilent() {
        var elapsedMs by mutableLongStateOf(12_000L)
        // A strong vibration reading, so the "very little vibration" hint (also a live region) stays out of this test.
        rule.setContent {
            KaanTheme { CheckingFrame("Test pump", Language.EN, CheckPhase.Recording(elapsedMs, 30_000L, vibration = 0.9f, sound = 0.5f), onCancel = {}) }
        }
        rule.onNodeWithContentDescription("10 seconds done, 20 to go").assert(isPolite)
        elapsedMs = 25_000L
        // The progress line is a real 1 dp node, not a zero-size one a screen reader would skip.
        rule.onNodeWithContentDescription("Last 5 seconds").assert(isPolite).assertWidthIsAtLeast(1.dp).assertHeightIsAtLeast(1.dp)
        // The ring is spoken as one item and says the real second, but it is not a live region.
        rule.onNodeWithContentDescription("Recording: 25 of 30 seconds").assertExists().assert(isNotLive)
        // While vibration is felt, the only live regions on the whole screen are the phase headline and the progress
        // line. A ring, a meter or a card that became live would be read out every second.
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertCountEquals(2)
    }

    @Test
    fun theQuietVibrationHintIsTheThirdLiveRegionAndOnlyWhenItShows() {
        // No vibration at all after six seconds: the amber hint appears, and it is a live region too.
        rule.setContent {
            KaanTheme { CheckingFrame("Test pump", Language.EN, quietRecording(), onCancel = {}) }
        }
        rule.onNodeWithText("Very little vibration so far", substring = true).assert(isPolite)
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertCountEquals(3)
    }

    @Test
    fun theRecordingScreenSpeaksItsProgressInHindiWhenTheAppIsInHindi() {
        rule.setContent {
            KaanTheme { CheckingFrame("Test pump", Language.HI, CheckPhase.Recording(25_000L, 30_000L, vibration = 0.9f, sound = 0.5f), onCancel = {}) }
        }
        rule.onNodeWithContentDescription("आख़िरी 5 सेकंड").assert(isPolite)
        rule.onNodeWithContentDescription("रिकॉर्डिंग: 30 में से 25 सेकंड").assert(isNotLive)
    }

    private fun setContentWithScreen() = rule.setContent {
        KaanTheme {
            ScreenFrame(
                title = "Check result", lang = Language.EN, onToggleLanguage = {}, onBack = {},
                backLabel = "Back to the machine",
            ) { Text("Body") }
        }
    }

    @Test
    fun aScreenNamesItselfSoAScreenReaderSaysWhereYouHaveArrived() {
        setContentWithScreen()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Check result")).assertExists()
    }

    @Test
    fun aScreensTitleIsItsOneHeading() {
        setContentWithScreen()
        rule.onAllNodes(isHeading()).assertCountEquals(1)
        rule.onNode(isHeading()).assert(SemanticsMatcher("is the title") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Check result" } == true
        })
    }

    @Test
    fun theBackButtonIsNamedAndBigEnoughForAGlove() {
        setContentWithScreen()
        rule.onNodeWithContentDescription("Back to the machine")
            .assertHeightIsAtLeast(MIN_TOUCH).assertWidthIsAtLeast(MIN_TOUCH)
    }

    @Test
    fun everyButtonIsAtLeastTheTouchSizeAndThePrimaryOneIsTaller() {
        rule.setContent {
            KaanTheme {
                Column {
                    PrimaryButton("Primary action", onClick = {})
                    SecondaryButton("Secondary action", onClick = {})
                    TextAction("Quiet action", onClick = {})
                }
            }
        }
        rule.onNodeWithText("Primary action").assertHeightIsAtLeast(MIN_PRIMARY_BUTTON)
        rule.onNodeWithText("Secondary action").assertHeightIsAtLeast(MIN_TOUCH)
        rule.onNodeWithText("Quiet action").assertHeightIsAtLeast(MIN_TOUCH)
    }

    @Test
    fun theLanguageChoiceIsTwoBigRadioButtonsAndSaysWhichIsChosen() {
        rule.setContent { KaanTheme { LanguageToggle(Language.EN, onToggle = {}) } }
        val halves = rule.onAllNodes(hasRole(Role.RadioButton))
        halves.assertCountEquals(2)
        for (i in 0..1) halves[i].assertHeightIsAtLeast(MIN_TOUCH).assertWidthIsAtLeast(MIN_TOUCH)
        rule.onNodeWithContentDescription("English").assertIsSelected()
        rule.onNodeWithContentDescription("हिन्दी Hindi").assertIsNotSelected()
    }

    @Test
    fun theLanguageChoicesSpokenNameStartsWithWhatIsDrawn() {
        rule.setContent { KaanTheme { LanguageToggle(Language.EN, onToggle = {}) } }
        // A voice-control user says what they see ("EN", "हिन्दी"): the spoken name has to start with it (WCAG 2.5.3).
        // "हिन्दी Hindi" has two scripts in one phrase on purpose; changing it must be a decision, not an accident.
        val startsWithTheDrawnLabel = SemanticsMatcher("spoken name starts with the drawn label") { node ->
            val drawn = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
            val spoken = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
            !drawn.isNullOrEmpty() && spoken != null && spoken.startsWith(drawn, ignoreCase = true)
        }
        val halves = rule.onAllNodes(hasRole(Role.RadioButton))
        for (i in 0..1) halves[i].assert(startsWithTheDrawnLabel)
    }

    @Test
    fun theLanguageChoiceOnlyFiresForTheOtherLanguage() {
        var toggled = 0
        rule.setContent { KaanTheme { LanguageToggle(Language.EN, onToggle = { toggled++ }) } }
        rule.onNodeWithContentDescription("English").performClick()
        assertEquals("tapping the language already chosen does nothing", 0, toggled)
        rule.onNodeWithContentDescription("हिन्दी Hindi").performClick()
        assertEquals(1, toggled)
    }

    @Test
    fun aChoiceTileSaysRadioButtonAndSelectedNotJustAColour() {
        rule.setContent {
            KaanTheme {
                Column {
                    ChoiceTile("Pump", selected = true, onClick = {})
                    ChoiceTile("Motor", selected = false, onClick = {})
                }
            }
        }
        rule.onNodeWithText("Pump").assertIsSelected().assert(hasRole(Role.RadioButton)).assertHeightIsAtLeast(MIN_TOUCH)
        rule.onNodeWithText("Motor").assertIsNotSelected().assert(hasRole(Role.RadioButton)).assertHeightIsAtLeast(MIN_TOUCH)
    }

    @Test
    fun theBodyAndThePrimaryActionAreBothOnScreenAtDoubleTextSize() {
        rule.setContent {
            val density = LocalDensity.current
            // Enough actions to fill more than a whole screen, whatever the screen: an uncapped bar would push the answer out.
            val actions = LocalConfiguration.current.screenHeightDp / MIN_TOUCH.value.toInt() + 2
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                KaanTheme {
                    ScreenFrame(
                        title = "Check result", lang = Language.EN, onToggleLanguage = {},
                        bottomBar = {
                            PrimaryButton("Check again", onClick = {})
                            repeat(actions) { SecondaryButton("Action ${it + 1}", onClick = {}) }
                        },
                    ) { Text("Body") }
                }
            }
        }
        rule.onNodeWithText("Check again").assertIsDisplayed()
        // At large text the pinned bar is capped and scrolls on its own, so the answer above it keeps room.
        rule.onNodeWithText("Body").assertIsDisplayed()
    }

    @Test
    fun atLargeTextTheQuietHintStaysInViewBesideCancel() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                KaanTheme { CheckingFrame("Test pump", Language.EN, quietRecording(), onCancel = {}) }
            }
        }
        // A phone pressed on a machine cannot be scrolled. At double text size the body does not fit, so the hint sits in
        // the pinned bar next to Cancel instead of below the fold; it is still a live region there.
        rule.onNodeWithText("Very little vibration so far", substring = true).assertIsDisplayed().assert(isPolite)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        // In the pinned bar, under Cancel: the bar keeps its first child (Cancel) in view when it has to scroll.
        val hintTop = rule.onNodeWithText("Very little vibration so far", substring = true).getUnclippedBoundsInRoot().top
        val cancelBottom = rule.onNodeWithText("Cancel").getUnclippedBoundsInRoot().bottom
        assertTrue("the hint sits below Cancel in the bar ($hintTop vs $cancelBottom)", hintTop >= cancelBottom)
    }

    @Test
    fun atNormalTextTheQuietHintStaysInTheBodyAboveTheBar() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1f)) {
                KaanTheme { CheckingFrame("Test pump", Language.EN, quietRecording(), onCancel = {}) }
            }
        }
        rule.onNodeWithText("Very little vibration so far", substring = true).assertIsDisplayed().assert(isPolite)
        val hintBottom = rule.onNodeWithText("Very little vibration so far", substring = true).getUnclippedBoundsInRoot().bottom
        val cancelTop = rule.onNodeWithText("Cancel").getUnclippedBoundsInRoot().top
        assertTrue("at normal text nothing moved: the hint is above the bar ($hintBottom vs $cancelTop)", hintBottom <= cancelTop)
    }

    @Test
    fun aTipIsOneScreenReaderStopWithoutTheDrawnBullet() {
        rule.setContent { KaanTheme { Column { Tip("Press the phone flat on the body.") } } }
        rule.onNodeWithText("Press the phone flat on the body.").assertExists()
        rule.onNodeWithText("•").assertDoesNotExist()
    }

    @Test
    fun aTappableCardIsAButtonForAScreenReader() {
        rule.setContent { KaanTheme { KCard(onClick = {}) { Text("Pump A") } } }
        rule.onNodeWithText("Pump A").assertHasClickAction().assert(hasRole(Role.Button))
    }

    @Test
    fun aMachineWhoseNormalWasLearnedAgainIsNotFlaggedOrRankedForItsOldResult() {
        val example = SampleMachine.create(1_800_000_000_000L)
        val oldAnswer = example.checks.first().copy(atEpochMs = 100L, status = CheckStatus.CHANGED)
        val relearned = example.copy(id = "relearned", name = "relearned", isSample = false, checks = listOf(oldAnswer), baselineSinceEpochMs = 500L)
        val stillFlagged = relearned.copy(id = "flagged", name = "flagged", baselineSinceEpochMs = 0L)
        assertNull("the old result is history, not the answer", worstFlaggedStatus(listOf(relearned)))
        assertEquals(CheckStatus.CHANGED, worstFlaggedStatus(listOf(stillFlagged)))
        // A machine that really is flagged comes before one that is waiting for its first check.
        assertEquals("flagged", sortMachinesForHome(listOf(relearned, stillFlagged)).first().id)
    }
}
