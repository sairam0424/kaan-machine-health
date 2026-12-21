package app.kaan.ui.motion

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * One motion scale for the whole app, so nothing moves with its own private timing.
 *
 * Rules the numbers come from: things that open or appear take longer than things that close; a close is never
 * delayed; a press answers within 80 ms; list entrances step by 40 ms and stop adding delay after 240 ms in
 * total; only transform and opacity animate (no layout properties) except where a container changes size.
 * Nothing of ours loops: motion explains a change, it never decorates a still screen (the only loop left is
 * Material's own spinner while a recording is being analysed, a real wait).
 */
object Motion {
    const val PRESS_IN_MS = 80
    const val PRESS_OUT_MS = 150
    const val EXIT_MS = 150
    const val ENTER_MS = 250
    const val SLOW_MS = 400
    const val STAGGER_STEP_MS = 40
    const val STAGGER_CAP_MS = 240
    const val PRESS_SCALE = 0.97f
    val RISE_DISTANCE = 12.dp

    /** Material's emphasized decelerate: fast start, soft landing. For anything that appears. */
    val Enter: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Material's emphasized accelerate: for anything that leaves. */
    val Exit: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** An ease-out for state changes that stay on screen (a bar growing, a ring filling). */
    val Settle: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** A quick start and a long, soft landing: the curve for the signal pieces (a voice print drawing, a bar filling, a status changing). */
    val Effects: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** A voice print's line draws in from the left over this long. */
    const val DRAW_MS = 760

    /** A bar fills over this long. */
    const val BAR_MS = 500

    /** A status changes colour and tint over this long (its shape swaps in [EXIT_MS]). */
    const val MORPH_MS = 250

    /** The one pulse when the machine has learned its normal: a single breath of the ink dot, no confetti, no score. */
    const val PULSE_MS = 900
}

/**
 * True when the user turned animations off (Settings, Accessibility, "Remove animations", or developer
 * options with the animator scale at 0). Compose already makes its own animations instant at scale 0; this flag
 * is for the things Compose would still run: a draw-in that should start finished, a transition that should not
 * play at all.
 */
val LocalReduceMotion = compositionLocalOf { false }

private fun animationsAreOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** Provides [LocalReduceMotion] for [content] and keeps it current while the app is open. Call once at the top. */
@Composable
fun ProvideMotion(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var reduce by remember { mutableStateOf(animationsAreOff(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduce = animationsAreOff(context)
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        reduce = animationsAreOff(context)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    CompositionLocalProvider(LocalReduceMotion provides reduce, content = content)
}

/** A tween that is instant when motion is reduced. */
@Composable
fun <T> motionSpec(durationMs: Int, easing: Easing = Motion.Settle, delayMs: Int = 0): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) snap() else tween(durationMs, delayMs, easing)

/**
 * A value that runs from 0 to 1 once when this composable first appears (and again if [key] changes), and
 * starts at 1 when motion is reduced. For draw-ins: a path, a chart line, a bar.
 */
@Composable
fun rememberDrawIn(
    key: Any? = Unit,
    durationMs: Int = Motion.SLOW_MS,
    delayMs: Int = 0,
    easing: Easing = Motion.Enter,
): State<Float> {
    val reduce = LocalReduceMotion.current
    val progress = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key, reduce) {
        if (reduce) progress.snapTo(1f) else progress.animateTo(1f, tween(durationMs, delayMs, easing))
    }
    return progress.asState()
}

/**
 * Press feedback: the element shrinks to 97% in 80 ms and comes back in 150 ms. Pass the same
 * [interactionSource] to the clickable (a Card, a Button) so the press the user feels is the one that scales.
 */
@Composable
fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) Motion.PRESS_SCALE else 1f,
        animationSpec = tween(if (isPressed) Motion.PRESS_IN_MS else Motion.PRESS_OUT_MS, easing = Motion.Settle),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A short rise-and-fade when the item first appears, delayed by [index] steps of 40 ms (capped at 240 ms), so a
 * list builds from the top instead of arriving as one block. Plays once per [key]; instant when motion is reduced.
 */
@Composable
fun Modifier.enterRise(index: Int, key: Any? = Unit): Modifier {
    val delay = minOf(index * Motion.STAGGER_STEP_MS, Motion.STAGGER_CAP_MS)
    val progress by rememberDrawIn(key = key, durationMs = Motion.ENTER_MS, delayMs = delay)
    return graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * Motion.RISE_DISTANCE.toPx()
    }
}
