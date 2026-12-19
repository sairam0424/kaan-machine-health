package app.kaan.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kaan.ui.levelBar
import app.kaan.ui.spoken
import app.kaan.ui.theme.KaanTheme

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

private val STEP_DOT_MIN_SIZE = 40.dp
private val METER_HEIGHT = 14.dp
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

/** The app icon's five sound bars, the middle one amber: the logo, and the picture for empty states. */
@Composable
fun KaanMark(modifier: Modifier = Modifier, size: Dp = 96.dp, bars: Color = MaterialTheme.colorScheme.primary) {
    val accent = KaanTheme.colors.accent
    Canvas(modifier.size(size)) {
        val heights = floatArrayOf(0.32f, 0.58f, 0.86f, 0.52f, 0.26f)
        val stroke = this.size.width * 0.1f
        for (i in heights.indices) {
            val x = this.size.width * (0.12f + 0.19f * i)
            val half = this.size.height * heights[i] / 2f
            drawLine(
                color = if (i == 2) accent else bars,
                start = Offset(x, this.size.height / 2f - half),
                end = Offset(x, this.size.height / 2f + half),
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
                color, -90f, 360f * progress.coerceIn(0f, 1f), useCenter = false,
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

/** One step circle. It grows with large text instead of clipping it; a non-square box becomes a pill. */
@Composable
private fun StepDot(number: Int, isFilled: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .defaultMinSize(STEP_DOT_MIN_SIZE, STEP_DOT_MIN_SIZE)
            .clip(CircleShape)
            .background(if (isFilled) colors.primary else colors.surfaceVariant)
            .then(if (isFilled) Modifier else Modifier.border(TRACK_EDGE, colors.outline, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$number",
            style = MaterialTheme.typography.titleMedium,
            color = if (isFilled) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

/**
 * A horizontal level bar from 0 to 1, for the live signal while recording. Level 0 draws empty; any
 * level above 0 shows at least a small sliver. When [markAt] is given, a 2 dp tick at that position
 * (above and below the bar) shows where "enough" starts. The bar is one range-valued item for a screen
 * reader, with [stateDescription] as its spoken state, and is deliberately not a live region.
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
    val colors = MaterialTheme.colorScheme
    val trackColor = colors.surfaceVariant
    val edgeColor = colors.outline
    val tickColor = colors.onSurface
    val totalHeight = if (markAt == null) METER_HEIGHT else METER_HEIGHT + METER_TICK_OVERHANG * 2
    Box(modifier.fillMaxWidth().height(totalHeight).levelBar(shown, stateDescription)) {
        Canvas(Modifier.fillMaxSize()) {
            drawMeterBar(shown, fill = color, track = trackColor, edge = edgeColor)
            if (markAt != null) drawMeterTick(markAt, tickColor)
        }
    }
}

/** The track, the fill from the left and the track outline, vertically centred in the canvas. */
private fun DrawScope.drawMeterBar(level: Float, fill: Color, track: Color, edge: Color) {
    val barHeight = METER_HEIGHT.toPx()
    val top = (size.height - barHeight) / 2f
    val radius = CornerRadius(barHeight / 2f)
    drawRoundRect(track, Offset(0f, top), Size(size.width, barHeight), radius)
    if (level > 0f) {
        val fillWidth = minOf(size.width, maxOf(size.width * level, METER_MIN_VISIBLE_FILL.toPx()))
        drawRoundRect(fill, Offset(0f, top), Size(fillWidth, barHeight), radius)
    }
    val edgeWidth = TRACK_EDGE.toPx()
    val half = edgeWidth / 2f
    drawRoundRect(
        edge,
        Offset(half, top + half),
        Size(size.width - edgeWidth, barHeight - edgeWidth),
        CornerRadius(barHeight / 2f - half),
        style = Stroke(edgeWidth),
    )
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
