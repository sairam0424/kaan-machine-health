package app.kaan.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckStatus
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.rememberDrawIn

/** The stroke of the inner mark, as a fraction of the glyph side. */
private const val MARK_STROKE_FRACTION = 0.1f

/** The exclamation stem is a little thinner than the tick, so it fits inside the triangle and the diamond. */
private const val EXCLAMATION_STROKE_FRACTION = 0.085f

/** The same-colour edge that rounds the corners of the diamond, as a fraction of the side. */
private const val SHAPE_EDGE_FRACTION = 0.06f

/** The dark outline round the amber triangle, as a fraction of the side: it keeps the shape on a pale card. */
private const val WATCH_EDGE_FRACTION = 0.0625f

/** The circle of "normal" leaves a little air round it so it weighs the same as the triangle and the diamond. */
private const val NORMAL_RADIUS_FRACTION = 0.4375f

/** The ring and the dash of "no signal": the ring is broken into [LOST_RING_DASHES] long dashes. */
private const val LOST_RADIUS_FRACTION = 0.396f
private const val LOST_STROKE_FRACTION = 0.094f
private const val LOST_RING_DASHES = 8
private const val LOST_DASH_SHARE = 0.7f

/** The exclamation dot is a little wider than the stem: its radius is this share of the stem's width (so its diameter is 1.3 stems). */
private const val DOT_RADIUS_FACTOR = 0.65f

/** On reveal the shape starts a little small and settles to full size; it never grows past 1, so there is no overshoot. */
private const val REVEAL_START_SCALE = 0.88f

/** The mark starts after the shape has begun to settle, so the eye reads the shape first and the mark second. */
private const val REVEAL_MARK_DELAY_MS = 100

/** Share of the mark's progress spent drawing the exclamation stem; the rest grows the dot. */
private const val EXCLAMATION_STEM_SHARE = 0.8f

@Composable
fun statusPalette(status: CheckStatus): StatusPalette {
    val c = KaanTheme.colors
    return when (status) {
        CheckStatus.NORMAL -> c.normal
        CheckStatus.WATCH -> c.watch
        CheckStatus.CHANGED -> c.changed
        CheckStatus.SIGNAL_LOST -> c.lost
    }
}

/**
 * The status as a shape, not only a colour: a circle with a tick (normal), a triangle with an
 * exclamation mark (a little different), a diamond with an exclamation mark (clearly different),
 * and an open ring with a dash (no signal). A colour-blind user, or a phone in direct sunlight,
 * still reads the shape. The text label always sits next to it.
 *
 * With [reveal] the glyph plays once when it first appears (and again only if the status changes): the shape
 * settles from 88% to full size, then the mark draws in. Pills and rows leave it off and draw the final glyph at
 * once. With animations turned off the reveal starts finished. The reveal only draws; it adds no semantics.
 */
@Composable
fun StatusGlyph(status: CheckStatus, modifier: Modifier = Modifier, size: Dp = 32.dp, reveal: Boolean = false) {
    if (reveal) {
        RevealedStatusGlyph(status, modifier, size)
    } else {
        val p = statusPalette(status)
        Canvas(modifier.size(size)) { drawStatus(status, p.content, p.mark, edge = p.edge) }
    }
}

/** Both progress values are read inside the layer and draw blocks, so a frame redraws the glyph and recomposes nothing. */
@Composable
private fun RevealedStatusGlyph(status: CheckStatus, modifier: Modifier, size: Dp) {
    val p = statusPalette(status)
    val shapeProgress = rememberDrawIn(key = status, durationMs = Motion.ENTER_MS, easing = Motion.Enter)
    val markProgress = rememberDrawIn(
        key = status,
        durationMs = Motion.SLOW_MS,
        delayMs = REVEAL_MARK_DELAY_MS,
        easing = Motion.Enter,
    )
    Canvas(
        modifier
            .size(size)
            .graphicsLayer {
                val scale = REVEAL_START_SCALE + (1f - REVEAL_START_SCALE) * shapeProgress.value
                scaleX = scale
                scaleY = scale
            },
    ) {
        drawStatus(status, p.content, p.mark, markProgress = markProgress.value, edge = p.edge)
    }
}

/**
 * Draws the status shape inside a square of side [side] at [origin]. Shared by the glyph and the chart points.
 * [markProgress] (0 to 1) draws the inner mark in: the tick along its path, the exclamation stem top to bottom
 * and then its dot, the dash left to right. The shape and its silhouette are always complete. At 1, the default,
 * the whole mark is drawn exactly as a static glyph.
 */
fun DrawScope.drawStatus(
    status: CheckStatus,
    fill: Color,
    mark: Color,
    origin: Offset = Offset.Zero,
    side: Float = size.minDimension,
    markProgress: Float = 1f,
    edge: Color = Color.Transparent,
) {
    val box = GlyphBox(origin, side)
    val progress = markProgress.coerceIn(0f, 1f)
    when (status) {
        CheckStatus.NORMAL -> drawNormal(box, fill, mark, progress)
        CheckStatus.WATCH -> drawWatch(box, fill, mark, edge, progress)
        CheckStatus.CHANGED -> drawChanged(box, fill, mark, progress)
        CheckStatus.SIGNAL_LOST -> drawSignalLost(box, fill, progress)
    }
}

/** A square of side [side] at [origin]; points are given as fractions of it. */
private class GlyphBox(private val origin: Offset, val side: Float) {
    val stroke: Float = side * MARK_STROKE_FRACTION

    fun x(fraction: Float): Float = origin.x + fraction * side

    fun y(fraction: Float): Float = origin.y + fraction * side

    fun point(fractionX: Float, fractionY: Float): Offset = Offset(x(fractionX), y(fractionY))
}

private fun DrawScope.drawNormal(box: GlyphBox, fill: Color, mark: Color, progress: Float) {
    drawCircle(fill, radius = box.side * NORMAL_RADIUS_FRACTION, center = box.point(0.5f, 0.5f))
    if (progress <= 0f) return
    val tick = Path().apply {
        moveTo(box.x(0.27f), box.y(0.52f))
        lineTo(box.x(0.43f), box.y(0.68f))
        lineTo(box.x(0.74f), box.y(0.34f))
    }
    val visible = if (progress >= 1f) tick else tick.trimmedTo(progress)
    drawPath(visible, mark, style = Stroke(width = box.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawWatch(box: GlyphBox, fill: Color, mark: Color, edge: Color, progress: Float) {
    val triangle = Path().apply {
        moveTo(box.x(0.5f), box.y(0.1146f))
        lineTo(box.x(0.9167f), box.y(0.8438f))
        lineTo(box.x(0.0833f), box.y(0.8438f))
        close()
    }
    drawPath(triangle, fill, style = Fill)
    // The outline is what keeps the amber triangle a shape on a pale card; with no edge colour it rounds the corners instead.
    val outline = if (edge == Color.Transparent) fill else edge
    drawPath(triangle, outline, style = Stroke(width = box.side * WATCH_EDGE_FRACTION, join = StrokeJoin.Round))
    drawExclamation(box, mark, top = 0.385f, bottom = 0.573f, dot = 0.719f, progress = progress)
}

private fun DrawScope.drawChanged(box: GlyphBox, fill: Color, mark: Color, progress: Float) {
    val diamond = Path().apply {
        moveTo(box.x(0.5f), box.y(0.0521f))
        lineTo(box.x(0.9479f), box.y(0.5f))
        lineTo(box.x(0.5f), box.y(0.9479f))
        lineTo(box.x(0.0521f), box.y(0.5f))
        close()
    }
    drawSoftShape(diamond, fill, box)
    drawExclamation(box, mark, top = 0.302f, bottom = 0.531f, dot = 0.708f, progress = progress)
}

private fun DrawScope.drawSignalLost(box: GlyphBox, fill: Color, progress: Float) {
    val width = box.side * LOST_STROKE_FRACTION
    val radius = box.side * LOST_RADIUS_FRACTION
    // A broken ring and a dash: an open, unfinished shape, so it is told apart from the closed circle of "normal".
    val period = (2f * Math.PI.toFloat() * radius) / LOST_RING_DASHES
    drawCircle(
        fill, radius = radius, center = box.point(0.5f, 0.5f),
        style = Stroke(width = width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(period * LOST_DASH_SHARE, period * (1f - LOST_DASH_SHARE)))),
    )
    if (progress <= 0f) return
    val dashStart = box.point(0.3125f, 0.5f)
    val dashEnd = lerp(dashStart, box.point(0.6875f, 0.5f), progress)
    drawLine(fill, dashStart, dashEnd, strokeWidth = width, cap = StrokeCap.Round)
}

/** Fill plus a same-colour round stroke gives soft corners. */
private fun DrawScope.drawSoftShape(shape: Path, fill: Color, box: GlyphBox) {
    drawPath(shape, fill, style = Fill)
    drawPath(shape, fill, style = Stroke(width = box.side * SHAPE_EDGE_FRACTION, join = StrokeJoin.Round))
}

/** The stem draws top to bottom over the first part of [progress], then the dot grows in over the rest. */
private fun DrawScope.drawExclamation(box: GlyphBox, mark: Color, top: Float, bottom: Float, dot: Float, progress: Float) {
    val stemWidth = box.side * EXCLAMATION_STROKE_FRACTION
    val stemProgress = (progress / EXCLAMATION_STEM_SHARE).coerceAtMost(1f)
    val dotProgress = ((progress - EXCLAMATION_STEM_SHARE) / (1f - EXCLAMATION_STEM_SHARE)).coerceIn(0f, 1f)
    if (stemProgress > 0f) {
        val stemStart = box.point(0.5f, top)
        val stemEnd = lerp(stemStart, box.point(0.5f, bottom), stemProgress)
        drawLine(mark, stemStart, stemEnd, strokeWidth = stemWidth, cap = StrokeCap.Round)
    }
    if (dotProgress > 0f) {
        drawCircle(mark, radius = stemWidth * DOT_RADIUS_FACTOR * dotProgress, center = box.point(0.5f, dot))
    }
}

/** The first [fraction] of this path's length, measured along the path. */
private fun Path.trimmedTo(fraction: Float): Path {
    val measure = PathMeasure()
    measure.setPath(this, false)
    val trimmed = Path()
    measure.getSegment(0f, measure.length * fraction, trimmed, true)
    return trimmed
}
