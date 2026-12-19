package app.kaan.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

/** The same-colour edge that rounds the corners of the triangle and the diamond, as a fraction of the side. */
private const val SHAPE_EDGE_FRACTION = 0.08f

/** The exclamation dot is a little wider than the stem, as a factor of the mark stroke. */
private const val DOT_RADIUS_FACTOR = 0.62f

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
        Canvas(modifier.size(size)) { drawStatus(status, p.content, p.mark) }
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
        drawStatus(status, p.content, p.mark, markProgress = markProgress.value)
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
) {
    val box = GlyphBox(origin, side)
    val progress = markProgress.coerceIn(0f, 1f)
    when (status) {
        CheckStatus.NORMAL -> drawNormal(box, fill, mark, progress)
        CheckStatus.WATCH -> drawWatch(box, fill, mark, progress)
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
    drawCircle(fill, radius = box.side / 2f, center = box.point(0.5f, 0.5f))
    if (progress <= 0f) return
    val tick = Path().apply {
        moveTo(box.x(0.27f), box.y(0.52f))
        lineTo(box.x(0.43f), box.y(0.68f))
        lineTo(box.x(0.74f), box.y(0.34f))
    }
    val visible = if (progress >= 1f) tick else tick.trimmedTo(progress)
    drawPath(visible, mark, style = Stroke(width = box.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawWatch(box: GlyphBox, fill: Color, mark: Color, progress: Float) {
    val triangle = Path().apply {
        moveTo(box.x(0.5f), box.y(0.1f))
        lineTo(box.x(0.93f), box.y(0.86f))
        lineTo(box.x(0.07f), box.y(0.86f))
        close()
    }
    drawSoftShape(triangle, fill, box)
    drawExclamation(box, mark, top = 0.4f, bottom = 0.6f, dot = 0.74f, progress = progress)
}

private fun DrawScope.drawChanged(box: GlyphBox, fill: Color, mark: Color, progress: Float) {
    val diamond = Path().apply {
        moveTo(box.x(0.5f), box.y(0.04f))
        lineTo(box.x(0.96f), box.y(0.5f))
        lineTo(box.x(0.5f), box.y(0.96f))
        lineTo(box.x(0.04f), box.y(0.5f))
        close()
    }
    drawSoftShape(diamond, fill, box)
    drawExclamation(box, mark, top = 0.27f, bottom = 0.55f, dot = 0.72f, progress = progress)
}

private fun DrawScope.drawSignalLost(box: GlyphBox, fill: Color, progress: Float) {
    drawCircle(fill, radius = box.side / 2f - box.stroke / 2f, center = box.point(0.5f, 0.5f), style = Stroke(width = box.stroke))
    if (progress <= 0f) return
    val dashStart = box.point(0.3f, 0.5f)
    val dashEnd = lerp(dashStart, box.point(0.7f, 0.5f), progress)
    drawLine(fill, dashStart, dashEnd, strokeWidth = box.stroke, cap = StrokeCap.Round)
}

/** Fill plus a same-colour round stroke gives soft corners. */
private fun DrawScope.drawSoftShape(shape: Path, fill: Color, box: GlyphBox) {
    drawPath(shape, fill, style = Fill)
    drawPath(shape, fill, style = Stroke(width = box.side * SHAPE_EDGE_FRACTION, join = StrokeJoin.Round))
}

/** The stem draws top to bottom over the first part of [progress], then the dot grows in over the rest. */
private fun DrawScope.drawExclamation(box: GlyphBox, mark: Color, top: Float, bottom: Float, dot: Float, progress: Float) {
    val stemProgress = (progress / EXCLAMATION_STEM_SHARE).coerceAtMost(1f)
    val dotProgress = ((progress - EXCLAMATION_STEM_SHARE) / (1f - EXCLAMATION_STEM_SHARE)).coerceIn(0f, 1f)
    if (stemProgress > 0f) {
        val stemStart = box.point(0.5f, top)
        val stemEnd = lerp(stemStart, box.point(0.5f, bottom), stemProgress)
        drawLine(mark, stemStart, stemEnd, strokeWidth = box.stroke, cap = StrokeCap.Round)
    }
    if (dotProgress > 0f) {
        drawCircle(mark, radius = box.stroke * DOT_RADIUS_FACTOR * dotProgress, center = box.point(0.5f, dot))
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
