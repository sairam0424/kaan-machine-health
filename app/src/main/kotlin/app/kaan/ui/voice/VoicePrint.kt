package app.kaan.ui.voice

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckStatus
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.rememberDrawIn
import app.kaan.ui.theme.KaanTheme
import app.kaan.ui.theme.statusPalette
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * The voice print. A machine's sound and vibration drawn as a ridge: the hatched band is the machine's own usual
 * range, the line over it is the latest check, and where the line climbs above the band the gap is filled in the
 * status colour. It is the one picture that shows both how the machine is and by how much it differs, and the status
 * shape and word still carry the answer without it.
 *
 * Small pictures (a card thumbnail) draw the band as a flat tint and the line a little thinner; large ones hatch it.
 * The two sensors are drawn side by side with a small gap, vibration on the left (slow rumble) and sound on the right
 * (hum to whine). See [VoiceShape] for what is measured and what is not.
 */

/** Below this height the picture is a thumbnail: flat band, no hatch. */
private val SMALL_BELOW = 60.dp

private const val SAMPLES_PER_BAND = 8
private const val SEGMENT_GAP_SHARE = 0.04f
private val BASE_PAD = 3.dp
private val SIDE_PAD = 6.dp
private val THUMB_SIDE_PAD = 2.dp
private val TOP_PAD = 4.dp
private val BAND_EDGE = 1.3.dp
private val HATCH_STEP = 6.dp
private val HATCH_WIDTH = 1.5.dp
private val LINE_WIDTH = 2.6.dp
private val LINE_WIDTH_SMALL = 1.8.dp
private val LOST_WIDTH = 2.8.dp
private val LOST_DASH = 3.dp
private val LOST_GAP = 4.dp
private const val SMALL_BAND_ALPHA = 0.4f
private const val SMALL_EXCESS_ALPHA = 0.85f
private const val LARGE_EXCESS_ALPHA = 0.75f

/** Stands in for a draw-in that is already finished. */
private val FinishedDrawIn: State<Float> = object : State<Float> {
    override val value: Float = 1f
}

/** What one segment looks like once placed: all in pixels. */
private class SegmentGeometry(
    val band: Path,
    val latest: Path?,
    val excess: Path,
)

private class PrintGeometry(val segments: List<SegmentGeometry>, val baseY: Float, val startX: Float, val endX: Float, val small: Boolean)

/** A cubic that passes through every point of [a] (Catmull-Rom), so a coarse set of bands reads as one smooth ridge. */
private fun spline(a: DoubleArray, t: Double): Double {
    if (a.size == 1) return a[0]
    val i = floor(t).toInt().coerceIn(0, a.size - 2)
    val u = t - i
    val p0 = a[max(i - 1, 0)]
    val p1 = a[i]
    val p2 = a[i + 1]
    val p3 = a[min(i + 2, a.size - 1)]
    return 0.5 * (2 * p1 + (-p0 + p2) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u * u + (-p0 + 3 * p1 - 3 * p2 + p3) * u * u * u)
}

private fun geometryOf(shape: VoiceShape, width: Float, height: Float, density: Float): PrintGeometry {
    val small = height < SMALL_BELOW.value * density
    val baseY = height - BASE_PAD.value * density
    val usableHeight = height - (BASE_PAD.value + TOP_PAD.value) * density
    // A thumbnail needs a thicker band than the large picture, or the line lies over all of it and the band reads as a shadow.
    val minHalf = shape.drawnMinHalf(if (small) SMALL_MIN_HALF_LEVEL else VoiceShape.MIN_HALF_LEVEL)
    val amp = usableHeight / max(shape.peak(minHalf), MIN_PEAK).toFloat()
    val total = shape.segments.sumOf { it.size }
    // A little air at each side, so the first and last point never touch the frame the picture sits in.
    val side = (if (small) THUMB_SIDE_PAD else SIDE_PAD).value * density
    val gapPx = width * SEGMENT_GAP_SHARE
    val usable = width - 2f * side - gapPx * (shape.segments.size - 1)
    var left = side
    val segments = shape.segments.map { seg ->
        val segWidth = usable * seg.size / total
        val g = segmentGeometry(shape, seg, left, segWidth, baseY, amp, minHalf)
        left += segWidth + gapPx
        g
    }
    return PrintGeometry(segments, baseY, side, width - side, small)
}

private fun segmentGeometry(shape: VoiceShape, seg: VoiceSegment, left: Float, width: Float, baseY: Float, amp: Float, minHalf: Double): SegmentGeometry {
    val n = (seg.size - 1) * SAMPLES_PER_BAND + 1
    val xs = FloatArray(n) { left + width * it / max(n - 1, 1) }
    val topY = FloatArray(n)
    val botY = FloatArray(n)
    val latestY = seg.latest?.let { FloatArray(n) }
    for (j in 0 until n) {
        val t = j.toDouble() / SAMPLES_PER_BAND
        val usual = spline(seg.usual, t)
        val level = shape.level(usual)
        val half = shape.halfLevel(max(spline(seg.half, t), VoiceShape.MIN_HALF_DB), minHalf)
        topY[j] = baseY - amp * (level + half).toFloat()
        botY[j] = baseY - amp * max(level - half, 0.0).toFloat()
        if (latestY != null) latestY[j] = baseY - amp * shape.level(spline(seg.latest!!, t)).toFloat()
    }
    val band = Path().apply {
        moveTo(xs[0], topY[0])
        for (j in 1 until n) lineTo(xs[j], topY[j])
        for (j in n - 1 downTo 0) lineTo(xs[j], botY[j])
        close()
    }
    val line = latestY?.let { y ->
        Path().apply {
            moveTo(xs[0], y[0])
            for (j in 1 until n) lineTo(xs[j], y[j])
        }
    }
    val excess = Path()
    if (latestY != null) {
        addExcess(excess, xs, topY, latestY)
        addDeficit(excess, xs, botY, latestY)
    }
    return SegmentGeometry(band, line, excess)
}

/** Fills each stretch where the latest line is above the usual band's top edge: that gap is the change, in the status colour. */
private fun addExcess(into: Path, xs: FloatArray, topY: FloatArray, latestY: FloatArray) {
    var start = -1
    for (j in 0..xs.size) {
        val above = j < xs.size && latestY[j] < topY[j] - EXCESS_MIN_PX
        if (above && start < 0) start = j
        if (!above && start >= 0) {
            val end = j - 1
            if (end > start) {
                into.moveTo(xs[start], latestY[start])
                for (k in start + 1..end) into.lineTo(xs[k], latestY[k])
                for (k in end downTo start) into.lineTo(xs[k], topY[k])
                into.close()
            }
            start = -1
        }
    }
}

/** The same for a check that is weaker than usual: where the line drops below the band's bottom edge, that gap is the change. */
private fun addDeficit(into: Path, xs: FloatArray, botY: FloatArray, latestY: FloatArray) {
    var start = -1
    for (j in 0..xs.size) {
        val below = j < xs.size && latestY[j] > botY[j] + EXCESS_MIN_PX
        if (below && start < 0) start = j
        if (!below && start >= 0) {
            val end = j - 1
            if (end > start) {
                into.moveTo(xs[start], latestY[start])
                for (k in start + 1..end) into.lineTo(xs[k], latestY[k])
                for (k in end downTo start) into.lineTo(xs[k], botY[k])
                into.close()
            }
            start = -1
        }
    }
}

private const val EXCESS_MIN_PX = 0.5f
private const val SMALL_MIN_HALF_LEVEL = 0.1
private const val MIN_PEAK = 0.05

/** The colours a print draws with, read from the theme. */
private class PrintColors(
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val hair: Color,
    val line: Color,
    val excess: Color,
    val lost: Color,
)

/**
 * The usual band of [shape] with, when [status] is given, the latest check drawn over it. [status] SIGNAL_LOST draws
 * only a flat dashed line (no band: nothing was felt, so there is nothing to compare). The line draws in from the left
 * once when the picture first appears, and is simply there with animations off. Decorative: callers describe it.
 */
@Composable
fun VoicePrint(shape: VoiceShape, status: CheckStatus?, modifier: Modifier = Modifier, animate: Boolean = true) {
    // Only a fresh answer draws itself in; the same picture on a screen the user comes back to is simply there.
    val drawIn = rememberDrawIn(key = status, durationMs = Motion.DRAW_MS, easing = Motion.Effects)
    val progress = if (animate) drawIn else FinishedDrawIn
    val p = if (status != null) statusPalette(status) else null
    val colors = PrintColors(
        ink = MaterialTheme.colorScheme.onSurface,
        ink2 = MaterialTheme.colorScheme.onSurfaceVariant,
        ink3 = KaanTheme.colors.ink3,
        hair = MaterialTheme.colorScheme.outlineVariant,
        line = p?.line ?: MaterialTheme.colorScheme.onSurface,
        excess = p?.content ?: Color.Transparent,
        lost = KaanTheme.colors.lost.content,
    )
    PrintCanvas(shape, status, colors, progress, modifier)
}

@Composable
private fun PrintCanvas(shape: VoiceShape, status: CheckStatus?, colors: PrintColors, progress: State<Float>, modifier: Modifier) {
    Canvas(
        modifier.drawWithCache {
            val geometry = geometryOf(shape, size.width, size.height, density)
            onDrawBehind { drawPrint(geometry, status, colors, progress.value, density) }
        },
    ) {}
}

private fun DrawScope.drawPrint(g: PrintGeometry, status: CheckStatus?, c: PrintColors, progress: Float, density: Float) {
    if (status == CheckStatus.SIGNAL_LOST) {
        drawLostLine(g, c.lost, density)
        return
    }
    g.segments.forEach { drawBand(it, g.small, c, density) }
    if (status == null) return
    // A normal check is drawn in ink, quietly: only a change earns the status colour.
    val lineColor = when (status) {
        CheckStatus.NORMAL -> if (g.small) c.ink2 else c.ink
        else -> c.line
    }
    // A thumbnail's line is always the thinner one, so the band stays visible on both sides of it.
    val width = (if (g.small) LINE_WIDTH_SMALL else LINE_WIDTH).toPx()
    val excessAlpha = if (g.small) SMALL_EXCESS_ALPHA else LARGE_EXCESS_ALPHA
    g.segments.forEach { seg ->
        if (status != CheckStatus.NORMAL) drawPath(seg.excess, c.excess.copy(alpha = excessAlpha * progress), style = Fill)
        seg.latest?.let { drawTrimmed(it, progress, lineColor, width) }
    }
}

private fun DrawScope.drawBand(seg: SegmentGeometry, small: Boolean, c: PrintColors, density: Float) {
    if (small) {
        drawPath(seg.band, c.ink3.copy(alpha = SMALL_BAND_ALPHA), style = Fill)
    } else {
        clipPath(seg.band) {
            val step = HATCH_STEP.toPx()
            val h = size.height
            var x = -h
            while (x < size.width) {
                drawLine(c.hair, Offset(x, h), Offset(x + h, 0f), strokeWidth = HATCH_WIDTH.toPx())
                x += step
            }
        }
    }
    drawPath(seg.band, c.ink3, style = Stroke(width = BAND_EDGE.toPx(), join = StrokeJoin.Round))
}

private fun DrawScope.drawTrimmed(path: Path, progress: Float, color: Color, width: Float) {
    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (progress >= 1f) {
        drawPath(path, color, style = stroke)
        return
    }
    val measure = PathMeasure()
    measure.setPath(path, false)
    val part = Path()
    measure.getSegment(0f, measure.length * progress, part, true)
    drawPath(part, color, style = stroke)
}

private fun DrawScope.drawLostLine(g: PrintGeometry, color: Color, density: Float) {
    val y = g.baseY - 2f * density
    drawLine(
        color, Offset(g.startX, y), Offset(g.endX, y),
        strokeWidth = LOST_WIDTH.toPx(), cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(LOST_DASH.toPx(), LOST_GAP.toPx())),
    )
}
