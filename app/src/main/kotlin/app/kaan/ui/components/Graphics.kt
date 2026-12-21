package app.kaan.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import app.kaan.ui.levelBar
import app.kaan.ui.motion.LocalReduceMotion
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.motionSpec
import app.kaan.ui.motion.rememberDrawIn
import app.kaan.ui.spoken
import app.kaan.ui.theme.KaanTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Width of the outline drawn around every empty track (ring, step dot, meter, change bar). The pale track
 * fill alone is about 1.2 to 1.4:1 against the page, so the outline colour carries the 3:1 non-text contrast.
 */
internal val TRACK_EDGE: Dp = 1.5.dp

/**
 * The ring's digit and caption never grow with the system font: the ring has a fixed size (140 to 220 dp) and its
 * own spoken description, and at 1.3x the digit and caption were taller than the ring's inner circle on a short phone.
 */
private const val RING_MAX_FONT_SCALE = 1.0f

/** The ring's progress arrives about once a second; a short linear glide turns each jump into a sweep. */
private const val RING_SMOOTH_MS = 300

/** A step dot fills or empties at the speed of a small state change. */
private const val STEP_DOT_FILL_MS = Motion.PRESS_OUT_MS

/** A live meter rises almost at once (so a clap is seen) and falls slowly (so the eye can read the peak). */
private const val METER_ATTACK_MS = 60
private const val METER_RELEASE_MS = 260

private val STEP_DOT_MIN_SIZE = 40.dp
private val METER_HEIGHT = 22.dp
private const val METER_CELLS = 24
private val METER_CELL_GAP = 2.dp
private val METER_CELL_RADIUS = 3.dp
private val METER_CELL_EDGE = 1.dp
private val METER_TICK_OVERHANG = 5.dp
private val METER_TICK_WIDTH = 2.dp
private val METER_MIN_VISIBLE_FILL = 4.dp
private val METER_GLYPH_SIZE = 20.dp
private val METER_MARK_STROKE = 2.4.dp
private const val METER_CHECK_START_X = 0.18f
private const val METER_CHECK_START_Y = 0.54f
private const val METER_CHECK_BEND_X = 0.42f
private const val METER_CHECK_BEND_Y = 0.76f
private const val METER_CHECK_END_X = 0.82f
private const val METER_CHECK_END_Y = 0.26f

private val MARK_BAR_HEIGHTS = floatArrayOf(0.32f, 0.58f, 0.86f, 0.52f, 0.26f)
private const val MARK_CENTRE_BAR = 2
private const val MARK_STAGGER_MS = 60
private const val MARK_STROKE_FRACTION = 0.1f
private const val MARK_FIRST_BAR_X = 0.12f
private const val MARK_BAR_SPACING = 0.19f

/** One linear clock for the whole draw-in: the last bar starts two staggers late and then grows for [Motion.SLOW_MS]. */
private const val MARK_DRAW_IN_MS = Motion.SLOW_MS + MARK_CENTRE_BAR * MARK_STAGGER_MS

/** Stands in for a draw-in that is already finished, so a still mark needs no animation state. */
private val FinishedDrawIn: State<Float> = object : State<Float> {
    override val value: Float = 1f
}

/**
 * The app icon's five sound bars, the middle one amber: the logo, and the picture for empty states.
 * With [animateIn] the bars grow once from the centre bar outward (the centre first, then each pair 60 ms
 * later); with motion reduced, or by default, the mark is simply there.
 */
@Composable
fun KaanMark(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    bars: Color = MaterialTheme.colorScheme.primary,
    animateIn: Boolean = false,
) {
    val accent = KaanTheme.colors.accent
    val drawIn = if (animateIn) rememberDrawIn(durationMs = MARK_DRAW_IN_MS, easing = LinearEasing) else FinishedDrawIn
    Canvas(modifier.size(size)) {
        drawMarkBars(elapsedMs = drawIn.value * MARK_DRAW_IN_MS, bars = bars, accent = accent)
    }
}

/** Each bar is scaled vertically about the mid line by its own eased growth, so the round caps grow with it. */
private fun DrawScope.drawMarkBars(elapsedMs: Float, bars: Color, accent: Color) {
    val stroke = size.width * MARK_STROKE_FRACTION
    val midY = size.height / 2f
    for (i in MARK_BAR_HEIGHTS.indices) {
        val delayMs = abs(i - MARK_CENTRE_BAR) * MARK_STAGGER_MS
        val grown = Motion.Enter.transform(((elapsedMs - delayMs) / Motion.SLOW_MS).coerceIn(0f, 1f))
        if (grown <= 0f) continue
        val x = size.width * (MARK_FIRST_BAR_X + MARK_BAR_SPACING * i)
        val half = size.height * MARK_BAR_HEIGHTS[i] / 2f
        scale(scaleX = 1f, scaleY = grown, pivot = Offset(x, midY)) {
            drawLine(
                color = if (i == MARK_CENTRE_BAR) accent else bars,
                start = Offset(x, midY - half),
                end = Offset(x, midY + half),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * A ring that fills as [progress] goes from 0 to 1, with [content] in the middle.
 * With a [description] the whole ring is one spoken item (the digit and caption inside are not read
 * separately). It is deliberately not a live region: the per-second count would flood a screen reader.
 */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    strokeWidth: Dp = 16.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceVariant,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    val edge = MaterialTheme.colorScheme.outline
    val sweep = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = motionSpec<Float>(RING_SMOOTH_MS, LinearEasing),
        label = "ringProgress",
    )
    Box(
        modifier = modifier.size(size).then(if (description != null) Modifier.spoken(description) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = strokeWidth.toPx()
            val inset = w / 2f
            val arc = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(w))
            drawTrackEdges(edge, trackWidth = w)
            drawArc(
                color, -90f, 360f * sweep.value.coerceIn(0f, 1f), useCenter = false,
                topLeft = Offset(inset, inset), size = arc, style = Stroke(w, cap = StrokeCap.Round),
            )
        }
        CappedFontScale(content)
    }
}

/** Runs [content] with the font scale limited to [RING_MAX_FONT_SCALE]. For fixed-size art only, never a whole screen. */
@Composable
private fun CappedFontScale(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, minOf(density.fontScale, RING_MAX_FONT_SCALE)),
        content = content,
    )
}

/** Thin outline arcs on the inner and outer edge of the ring track, each drawn wholly inside the track band. */
private fun DrawScope.drawTrackEdges(color: Color, trackWidth: Float) {
    val edgeWidth = TRACK_EDGE.toPx()
    val outerRadius = size.minDimension / 2f
    val innerRadius = outerRadius - trackWidth
    drawCircle(color, radius = outerRadius - edgeWidth / 2f, style = Stroke(edgeWidth))
    if (innerRadius > edgeWidth) {
        drawCircle(color, radius = innerRadius + edgeWidth / 2f, style = Stroke(edgeWidth))
    }
}

private const val DIAL_MAJOR_EVERY = 10
private const val DIAL_LAST_MAJOR_FROM_END = 5
private const val DIAL_OUTER = 80f / 168f
private const val DIAL_INNER = 71f / 168f
private const val DIAL_INNER_MAJOR = 66f / 168f
private const val DIAL_TICK = 4f
private const val DIAL_TICK_NOW = 5.5f
private const val DIAL_RESTING_ALPHA = 0.8f
private const val DIAL_DIGIT_FRACTION = 60f / 168f
private const val DIAL_CAPTION_FRACTION = 16f / 168f
private const val DIAL_CAPTION_MIN_SP = 13f

/**
 * One tick per second, drawn round a clock face: a tick that has passed is solid ink, one still to come is a pale
 * outline, and the tick for the second now running is a little thicker. Every ten seconds and the fifth from the end
 * are longer, so "10, 20, last five" can be read without counting. It is not a continuous ring on purpose: a closing
 * ring is how Apple's Activity rings look, and a row of ticks says "seconds" more exactly.
 *
 * [description] makes the whole dial one spoken item (the numeral and caption inside are not read separately); it is
 * deliberately not a live region, because the count changes every second. A tick never eases: it simply turns on, and
 * that keeps running when animations are off.
 */
@Composable
fun TickDial(
    seconds: Int,
    total: Int,
    caption: String,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 168.dp,
) {
    val colors = MaterialTheme.colorScheme
    val on = colors.onSurface
    val resting = colors.outline.copy(alpha = DIAL_RESTING_ALPHA)
    val count = total.coerceAtLeast(1)
    Box(modifier.size(size).spoken(description), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val centre = Offset(this.size.width / 2f, this.size.height / 2f)
            val side = this.size.minDimension
            for (i in 0 until count) {
                val angle = (i.toFloat() / count) * 2f * Math.PI.toFloat() - Math.PI.toFloat() / 2f
                val isMajor = i % DIAL_MAJOR_EVERY == 0 || i == count - DIAL_LAST_MAJOR_FROM_END
                val inner = side * (if (isMajor) DIAL_INNER_MAJOR else DIAL_INNER)
                val outer = side * DIAL_OUTER
                val isNow = i == seconds - 1 && seconds < count
                drawLine(
                    color = if (i < seconds) on else resting,
                    start = Offset(centre.x + inner * cos(angle), centre.y + inner * sin(angle)),
                    end = Offset(centre.x + outer * cos(angle), centre.y + outer * sin(angle)),
                    strokeWidth = (if (isNow) DIAL_TICK_NOW else DIAL_TICK).dp.toPx() * (side / 168.dp.toPx()),
                    cap = StrokeCap.Round,
                )
            }
        }
        CappedFontScale {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "$seconds",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = with(LocalDensity.current) { (size * DIAL_DIGIT_FRACTION).toSp() },
                        lineHeight = with(LocalDensity.current) { (size * DIAL_DIGIT_FRACTION * 1.1f).toSp() },
                    ),
                    color = on,
                )
                Text(
                    caption,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = with(LocalDensity.current) { maxOf((size * DIAL_CAPTION_FRACTION).toSp().value, DIAL_CAPTION_MIN_SP).sp },
                    ),
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Numbered steps; done steps are filled, the rest are outlined. Used for "check 2 of 3" and the page dots.
 * The row is read as one item: [description] if given, otherwise "done / total".
 */
@Composable
fun StepDots(done: Int, total: Int, modifier: Modifier = Modifier, description: String? = null) {
    Row(
        modifier.spoken(description ?: "$done / $total"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 1..total) {
            StepDot(number = i, isFilled = i <= done)
        }
    }
}

/**
 * One step circle. It grows with large text instead of clipping it; a non-square box becomes a pill.
 * Fill, outline and digit ease between empty and filled; the fill and outline are painted in the draw phase.
 */
@Composable
private fun StepDot(number: Int, isFilled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val spec = motionSpec<Color>(STEP_DOT_FILL_MS)
    val fill = animateColorAsState(if (isFilled) colors.primary else colors.surfaceVariant, spec, label = "stepDotFill")
    // Filled, the outline is the fill colour, so it vanishes into it and the filled dot looks as it always did.
    val outline = animateColorAsState(if (isFilled) colors.primary else colors.outline, spec, label = "stepDotOutline")
    val digit = animateColorAsState(if (isFilled) colors.onPrimary else colors.onSurfaceVariant, spec, label = "stepDotDigit")
    Box(
        Modifier
            .defaultMinSize(STEP_DOT_MIN_SIZE, STEP_DOT_MIN_SIZE)
            .clip(CircleShape)
            .drawBehind {
                drawRect(fill.value)
                // A step dot's edge was a Modifier.border, which rounds its width up to whole pixels; keep that exact look.
                drawPillEdge(outline.value, top = 0f, width = size.width, height = size.height, edgeWidth = ceil(TRACK_EDGE.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        StepDotNumber(number, digit)
    }
}

/** The digit takes its colour in the draw phase, so a dot changing colour recomposes nothing. */
@Composable
private fun StepDotNumber(number: Int, color: State<Color>) {
    BasicText("$number", style = MaterialTheme.typography.titleMedium, color = ColorProducer { color.value })
}

/** A [TRACK_EDGE] outline hugging the inside of a pill (a circle when square) that starts at [top] and spans [width] by [height]. */
private fun DrawScope.drawPillEdge(
    color: Color,
    top: Float,
    width: Float,
    height: Float,
    edgeWidth: Float = TRACK_EDGE.toPx(),
) {
    val half = edgeWidth / 2f
    drawRoundRect(
        color,
        Offset(half, top + half),
        Size(width - edgeWidth, height - edgeWidth),
        CornerRadius(minOf(width, height) / 2f - half),
        style = Stroke(edgeWidth),
    )
}

/**
 * A horizontal level bar from 0 to 1, for the live signal while recording. Level 0 draws empty; any
 * level above 0 shows at least a small sliver. When [markAt] is given, a 2 dp tick at that position
 * (above and below the bar) shows where "enough" starts. The bar is one range-valued item for a screen
 * reader, with [stateDescription] as its spoken state, and is deliberately not a live region. The screen reader
 * always gets the real [level]; only the drawn fill is smoothed, rising fast and falling slowly like a real meter.
 */
@Composable
fun LevelMeter(
    level: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    markAt: Float? = null,
    stateDescription: String? = null,
) {
    val shown = level.coerceIn(0f, 1f)
    val drawn = rememberMeterLevel(shown)
    val colors = MaterialTheme.colorScheme
    val trackColor = colors.surfaceVariant
    val edgeColor = colors.outline
    val tickColor = colors.onSurface
    val totalHeight = if (markAt == null) METER_HEIGHT else METER_HEIGHT + METER_TICK_OVERHANG * 2
    Box(modifier.fillMaxWidth().height(totalHeight).levelBar(shown, stateDescription)) {
        Canvas(Modifier.fillMaxSize()) {
            drawMeterBar(drawn.value, fill = color, track = trackColor, edge = edgeColor)
            if (markAt != null) drawMeterTick(markAt, tickColor)
        }
    }
}

/** The level to draw: a fast attack when [target] is above it, a slower release when below, and a jump when motion is reduced. */
@Composable
private fun rememberMeterLevel(target: Float): State<Float> {
    val reduce = LocalReduceMotion.current
    val drawn = remember { Animatable(target) }
    LaunchedEffect(target, reduce) {
        when {
            reduce -> drawn.snapTo(target)
            target > drawn.value -> drawn.animateTo(target, tween(METER_ATTACK_MS, easing = LinearEasing))
            else -> drawn.animateTo(target, tween(METER_RELEASE_MS, easing = Motion.Settle))
        }
    }
    return drawn.asState()
}

/**
 * The meter as [METER_CELLS] separate cells, vertically centred in the canvas. A lit cell is solid ink, an empty one is an
 * outlined inset, so the level is a count of cells you can read in grey and in sunlight, not a colour. Any level above 0
 * lights at least the first cell.
 */
private fun DrawScope.drawMeterBar(level: Float, fill: Color, track: Color, edge: Color) {
    val barHeight = METER_HEIGHT.toPx()
    val top = (size.height - barHeight) / 2f
    val gap = METER_CELL_GAP.toPx()
    val cellWidth = (size.width - gap * (METER_CELLS - 1)) / METER_CELLS
    val radius = CornerRadius(METER_CELL_RADIUS.toPx())
    val lit = if (level <= 0f) 0 else maxOf(1, (level * METER_CELLS).roundToInt())
    val line = METER_CELL_EDGE.toPx()
    for (i in 0 until METER_CELLS) {
        val left = i * (cellWidth + gap)
        if (i < lit) {
            drawRoundRect(fill, Offset(left, top), Size(cellWidth, barHeight), radius)
        } else {
            drawRoundRect(track, Offset(left, top), Size(cellWidth, barHeight), radius)
            drawRoundRect(edge, Offset(left + line / 2f, top + line / 2f), Size(cellWidth - line, barHeight - line), radius, style = Stroke(line))
        }
    }
}

/** A full-height vertical tick at [at] (0 to 1 of the width), kept fully inside the canvas. */
private fun DrawScope.drawMeterTick(at: Float, color: Color) {
    val tickWidth = METER_TICK_WIDTH.toPx()
    val x = minOf(maxOf(size.width * at.coerceIn(0f, 1f), tickWidth / 2f), size.width - tickWidth / 2f)
    drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = tickWidth)
}

/**
 * The state of a live signal meter as shape plus word, never colour alone: a plain check mark when [good],
 * an open ring when not. The mark is neutral on purpose (no status colour, not the machine-status glyphs),
 * so a meter can never be read as a verdict on the machine. The caller supplies the [text] in the user's language.
 */
@Composable
fun MeterWord(good: Boolean, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MeterMark(good)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The neutral meter mark: a check in onSurface when [good], an open ring in onSurfaceVariant when not. */
@Composable
private fun MeterMark(good: Boolean) {
    val colors = MaterialTheme.colorScheme
    val markColor = if (good) colors.onSurface else colors.onSurfaceVariant
    Canvas(Modifier.size(METER_GLYPH_SIZE)) {
        val stroke = Stroke(width = METER_MARK_STROKE.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (good) {
            drawPath(meterCheckPath(size), markColor, style = stroke)
        } else {
            drawCircle(markColor, radius = size.minDimension / 2f - stroke.width / 2f, style = stroke)
        }
    }
}

/** A check mark with a short left stroke and a long right stroke, drawn inside [box]. */
private fun meterCheckPath(box: Size): Path = Path().apply {
    moveTo(box.width * METER_CHECK_START_X, box.height * METER_CHECK_START_Y)
    lineTo(box.width * METER_CHECK_BEND_X, box.height * METER_CHECK_BEND_Y)
    lineTo(box.width * METER_CHECK_END_X, box.height * METER_CHECK_END_Y)
}
