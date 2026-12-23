package app.kaan

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.kaan.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.kaan.ui.AboutScreen
import app.kaan.ui.CheckingScreen
import app.kaan.ui.LabScreen
import app.kaan.ui.MachineListScreen
import app.kaan.ui.MachineScreen
import app.kaan.ui.OnboardingScreen
import app.kaan.ui.ResultScreen
import app.kaan.ui.Ui
import app.kaan.ui.asHeading
import app.kaan.ui.motion.LocalReduceMotion
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.ProvideMotion
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.KaanTheme
import kotlin.reflect.KClass

/** How far a new screen travels along the horizontal axis while it fades in. */
private val SCREEN_SLIDE_DISTANCE = 24.dp

/** Screens are laid out edge to edge, so nothing may clip the slide; the size never changes anyway. */
private val SCREEN_SIZE_TRANSFORM = SizeTransform(clip = false)

/** The scrim behind a three-button navigation bar, the same two values Android's own edge-to-edge default uses. */
private val NAV_SCRIM_LIGHT = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val NAV_SCRIM_DARK = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

/** The onboarding pages share one slot: finishing them is a plain crossfade into the app. */
private val ONBOARDING_KEY = ScreenKey(kind = null, machineId = null)

class MainActivity : ComponentActivity() {
    private val controller: AppController
        get() = (application as KaanApp).controller

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind the system bars on every Android version (Android 15 forces it). The look is known before the first frame
        // (the choice is saved on the phone), so the app's own window and bar icons are right from that frame. The system's
        // starting window is drawn before this runs, from the XML theme, so with Dark chosen it can still show light paper briefly.
        val systemIsDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        applyLook(controller.themeChoice.isDark(systemIsDark))
        setContent {
            val c = controller
            // Light unless the user chose otherwise (Appearance in the menu); "Phone setting" follows the system.
            val isDark = c.themeChoice.isDark(isSystemInDarkTheme())
            SystemBarsFollow(isDark)
            KaanTheme(darkTheme = isDark, language = c.language) {
                ProvideMotion {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                            KaanRoot(c)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        controller.onActivityResumed()
    }

    override fun onStop() {
        super.onStop()
        // The accelerometer delivers nothing to a background app, so a running recording would be silent.
        controller.onActivityStopped()
    }
}

/**
 * Keeps the system-bar icons and the window behind the app in step with the look in use. This Activity handles
 * dark-mode changes itself (it must not restart mid-recording), and the look can now differ from the phone's own
 * setting, so the bar icons are chosen again whenever the look changes: dark icons on paper, light icons on ink.
 */
@Composable
private fun SystemBarsFollow(isDark: Boolean) {
    val activity = LocalContext.current as ComponentActivity
    DisposableEffect(isDark) {
        activity.applyLook(isDark)
        onDispose {}
    }
}

/** The system-bar icons (dark on paper, light on ink) and the window colour behind the app, for the look in use. */
private fun ComponentActivity.applyLook(isDark: Boolean) {
    val statusBar = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT, detectDarkMode = { isDark })
    val navigationBar = SystemBarStyle.auto(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK, detectDarkMode = { isDark })
    enableEdgeToEdge(statusBarStyle = statusBar, navigationBarStyle = navigationBar)
    window.setBackgroundDrawable(ColorDrawable(KaanTheme.windowColor(isDark)))
}

@Composable
fun KaanRoot(c: AppController) {
    val view = LocalView.current
    val recording = c.screen is Screen.Checking || c.labBusy
    // The screen stays on while recording, because sensors stop when the phone locks.
    DisposableEffect(recording) {
        view.keepScreenOn = recording
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = c.screen != Screen.MachineList) {
        when (val s = c.screen) {
            is Screen.Checking -> c.requestCancel()
            is Screen.MachineDetail -> c.open(Screen.MachineList)
            is Screen.Result -> c.open(Screen.MachineDetail(s.id))
            Screen.Lab -> if (c.labBusy) c.requestCancel() else c.open(Screen.MachineList)
            Screen.About -> c.closeAbout()
            Screen.MachineList -> Unit
        }
    }

    ScreenHost(c)

    if (c.cancelPrompt) {
        val lang = c.language
        AlertDialog(
            onDismissRequest = c::keepRecording,
            title = {
                Text(
                    Ui.t(lang, "Stop this recording?", "यह रिकॉर्डिंग रोकें?"),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.asHeading(),
                )
            },
            text = { Text(Ui.t(lang, "Nothing will be saved.", "कुछ भी सहेजा नहीं जाएगा।"), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton(onClick = c::cancelScan, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Stop", "रोकें"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = c::keepRecording, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Keep recording", "रिकॉर्डिंग जारी रखें"), style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    // A failed save or delete must be seen, whichever screen the user is on.
    c.notice?.let { message ->
        val lang = c.language
        AlertDialog(
            onDismissRequest = c::dismissNotice,
            title = {
                Text(
                    Ui.t(lang, "Please note", "ध्यान दें"),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.asHeading(),
                )
            },
            text = { Text(message, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton(onClick = c::dismissNotice, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "OK", "ठीक है"), style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

/**
 * Shows the current screen and moves between screens with a short shared-axis transition: going deeper slides the
 * new screen in from the end, going back from the start, and a change at the same depth is a crossfade.
 *
 * The state is the [Screen], or null while onboarding. [screenKey] decides what counts as a different screen:
 * [AppController] replaces [Screen.Checking] with a new object on every phase change, and that must not replay
 * the transition.
 */
@Composable
private fun ScreenHost(c: AppController) {
    val reduceMotion = LocalReduceMotion.current
    val endwardSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val towardsEndPx = with(LocalDensity.current) { SCREEN_SLIDE_DISTANCE.roundToPx() } * endwardSign
    AnimatedContent(
        targetState = shownScreen(c),
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { screenTransition(travelDirection(initialState, targetState), reduceMotion, towardsEndPx) },
        label = "screen",
        contentKey = ::screenKey,
    ) { screen ->
        // A slot is leaving only if it is on its way out AND is not the screen being shown now (read live, not captured).
        val isLeaving = transition.targetState == EnterExitState.PostExit && screenKey(screen) != screenKey(shownScreen(c))
        ScreenSlot(c, screen, isLeaving)
    }
}

/** The screen to show: null stands for onboarding. */
private fun shownScreen(c: AppController): Screen? = if (c.onboarded) c.screen else null

/**
 * One screen inside the transition. A screen on its way out is cleared from the accessibility tree, so a screen
 * reader reads only the one arriving; the arriving one is in the tree from its first frame.
 */
@Composable
private fun ScreenSlot(c: AppController, screen: Screen?, isLeaving: Boolean) {
    val hiddenFromReaders = if (isLeaving) Modifier.clearAndSetSemantics {} else Modifier
    Box(Modifier.fillMaxSize().then(hiddenFromReaders)) {
        when (screen) {
            null -> OnboardingScreen(c)
            Screen.MachineList -> MachineListScreen(c)
            is Screen.MachineDetail -> MachineScreen(c, screen.id)
            is Screen.Checking -> CheckingScreen(c, screen.id, livePhase(c, screen))
            is Screen.Result -> ResultScreen(c, screen.id, screen.result)
            Screen.Lab -> LabScreen(c)
            Screen.About -> AboutScreen(c)
        }
    }
}

/** The phase of the check on screen now; a slot kept for the same check may still hold an older phase object. */
private fun livePhase(c: AppController, slot: Screen.Checking): CheckPhase =
    (c.screen as? Screen.Checking)?.takeIf { it.id == slot.id }?.phase ?: slot.phase

/** Which way the user moved through the flow; decides which side the new screen arrives from. */
private enum class TravelDirection { Forward, Back, Stay }

/**
 * How deep a screen sits in the flow: the list, then a machine (or the lab, or About), then a check. A check
 * and its result share a depth: the answer arrives where the recording was (it fades through, it does not slide),
 * and "Check again" from a result is not a step backwards.
 */
private fun screenDepth(screen: Screen): Int = when (screen) {
    Screen.MachineList -> 0
    is Screen.MachineDetail, Screen.Lab, Screen.About -> 1
    is Screen.Checking, is Screen.Result -> 2
}

private fun travelDirection(from: Screen?, to: Screen?): TravelDirection {
    if (from == null || to == null) return TravelDirection.Stay
    return when {
        screenDepth(to) > screenDepth(from) -> TravelDirection.Forward
        screenDepth(to) < screenDepth(from) -> TravelDirection.Back
        else -> TravelDirection.Stay
    }
}

/** What identifies a screen for animation: its kind and its machine, never its changing state. */
private data class ScreenKey(val kind: KClass<out Screen>?, val machineId: String?)

private fun screenKey(screen: Screen?): ScreenKey {
    if (screen == null) return ONBOARDING_KEY
    val machineId = when (screen) {
        is Screen.MachineDetail -> screen.id
        is Screen.Checking -> screen.id
        is Screen.Result -> screen.id
        Screen.MachineList, Screen.Lab, Screen.About -> null
    }
    return ScreenKey(screen::class, machineId)
}

/** The arriving screen fades in over [Motion.ENTER_MS] (sliding in from the travel side), the leaving one fades out over [Motion.EXIT_MS]. */
private fun screenTransition(direction: TravelDirection, reduceMotion: Boolean, towardsEndPx: Int): ContentTransform {
    if (reduceMotion) return ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = SCREEN_SIZE_TRANSFORM)
    val appear = fadeIn(animationSpec = tween(Motion.ENTER_MS, easing = Motion.Enter))
    val enter = when (direction) {
        TravelDirection.Forward -> slideInFrom(towardsEndPx) + appear
        TravelDirection.Back -> slideInFrom(-towardsEndPx) + appear
        TravelDirection.Stay -> appear
    }
    // The leaving screen goes quickly (an ease-out fade), so the arriving screen is not read over a ghost of it.
    val leave = fadeOut(animationSpec = tween(Motion.EXIT_MS, easing = Motion.Settle))
    return ContentTransform(enter, leave, sizeTransform = SCREEN_SIZE_TRANSFORM)
}

private fun slideInFrom(offsetPx: Int): EnterTransition =
    slideInHorizontally(animationSpec = tween(Motion.ENTER_MS, easing = Motion.Enter)) { offsetPx }
