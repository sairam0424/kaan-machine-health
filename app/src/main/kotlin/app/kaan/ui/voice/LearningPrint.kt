package app.kaan.ui.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.ui.Ui
import app.kaan.ui.components.Text
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.rememberDrawIn
import app.kaan.ui.spoken
import app.kaan.ui.theme.KaanTheme
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The learning picture. Each normal check the owner records adds one line, stacked like ridges, and the lines are the
 * machine's own readings. A check still to come is a dashed ghost line where it will go. When the last one is in, the
 * usual band appears behind the lines: that band is what every later check will be compared with.
 *
 * Nothing here is a score and nothing counts down a streak: it fills as the work is done and that is all.
 */

private val DEFAULT_HEIGHT = 176.dp
private val TOP_PAD = 14.dp
private val BOTTOM_PAD = 8.dp
private val RIDGE_AMPLITUDE = 44.dp
private val RIDGE_WIDTH = 1.6.dp
private val NEWEST_WIDTH = 2.6.dp
private val GHOST_WIDTH = 1.8.dp
private val GHOST_DASH = 3.dp
private val GHOST_GAP = 5.dp
private val BAND_EDGE = 1.3.dp
private val HATCH_STEP = 6.dp
private val HATCH_WIDTH = 1.5.dp
private const val GHOST_ALPHA = 0.85f
private const val SAMPLES_PER_BAND = 4
private const val SEGMENT_GAP_SHARE = 0.04f

private class Ridge(val vibration: DoubleArray, val sound: DoubleArray)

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

/** The lines of the checks recorded so far, in time order, [total] slots in all. [description] is the one spoken sentence. */
@Composable
fun LearningPrint(
    machine: Machine?,
    done: Int,
    total: Int,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = DEFAULT_HEIGHT,
    lang: Language = Language.EN,
) {
    val ridges = rememberRidges(machine, done)
    val newest = rememberDrawIn(key = done, durationMs = Motion.DRAW_MS, easing = Motion.Effects)
    val ink = MaterialTheme.colorScheme.onSurface
    val ghost = MaterialTheme.colorScheme.outline
    val page = MaterialTheme.colorScheme.surface
    val hair = MaterialTheme.colorScheme.outlineVariant
    val edge = KaanTheme.colors.ink3
    val isReady = done >= total && ridges.isNotEmpty()
    // One spoken item: the picture and its two captions. The captions say which side is which, as on the status card.
    Column(modifier.fillMaxWidth().spoken(description), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val colors = LearningColors(ink, ghost, page, hair, edge)
            drawLearning(ridges, done, total, isReady, newest.value, colors)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Ui.t(lang, "Vibration", "कंपन"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Ui.t(lang, "Sound", "आवाज़"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun rememberRidges(machine: Machine?, done: Int): List<Ridge> =
    remember(machine, done) {
        machine?.let { VoiceShapes.checks(it) }.orEmpty().take(done).map { Ridge(it.vibration, it.sound) }
    }

private class LearningColors(val ink: Color, val ghost: Color, val page: Color, val hair: Color, val edge: Color)

private class Scale(val lo: Double, val range: Double) {
    fun level(db: Double): Double = ((db - lo) / range).coerceIn(0.0, 1.0)
}

private fun scaleOf(ridges: List<Ridge>): Scale {
    if (ridges.isEmpty()) return Scale(0.0, 1.0)
    var lo = Double.POSITIVE_INFINITY
    var hi = Double.NEGATIVE_INFINITY
    for (r in ridges) for (v in r.vibration + r.sound) {
        lo = min(lo, v)
        hi = max(hi, v)
    }
    val range = max(hi - lo, VoiceShape.MIN_RANGE_DB)
    return Scale(lo - (range - (hi - lo)) / 2.0, range)
}

private fun DrawScope.drawLearning(ridges: List<Ridge>, done: Int, total: Int, isReady: Boolean, newest: Float, c: LearningColors) {
    val slots = max(total, 1)
    val top = TOP_PAD.toPx()
    val step = (size.height - top - BOTTOM_PAD.toPx()) / slots
    fun base(i: Int) = top + (i + 1) * step
    val amp = RIDGE_AMPLITUDE.toPx()
    val scale = scaleOf(ridges)
    val vibBands = ridges.firstOrNull()?.vibration?.size ?: 12
    val sndBands = ridges.firstOrNull()?.sound?.size ?: 16
    val gap = size.width * SEGMENT_GAP_SHARE
    val usable = size.width - gap
    val vibWidth = usable * vibBands / (vibBands + sndBands)

    fun linePoints(vib: DoubleArray?, snd: DoubleArray?, baseY: Float): List<List<Offset>> {
        fun segment(values: DoubleArray?, bands: Int, left: Float, width: Float): List<Offset> {
            val n = (bands - 1) * SAMPLES_PER_BAND + 1
            return List(n) { j ->
                val level = if (values == null) 0.0 else scale.level(spline(values, j.toDouble() / SAMPLES_PER_BAND))
                Offset(left + width * j / (n - 1), baseY - amp * level.toFloat())
            }
        }
        return listOf(segment(vib, vibBands, 0f, vibWidth), segment(snd, sndBands, vibWidth + gap, usable - vibWidth))
    }

    // Where the next lines will go: dashed, on the average of what is recorded (a flat line while nothing is).
    val mean = meanRidge(ridges)
    for (i in slots - 1 downTo done) {
        val path = Path()
        for (seg in linePoints(mean?.vibration, mean?.sound, base(i))) {
            path.moveTo(seg.first().x, seg.first().y)
            seg.drop(1).forEach { path.lineTo(it.x, it.y) }
        }
        drawPath(
            path, c.ghost.copy(alpha = GHOST_ALPHA),
            style = Stroke(
                width = GHOST_WIDTH.toPx(), cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(GHOST_DASH.toPx(), GHOST_GAP.toPx())),
            ),
        )
    }

    // The recorded lines, first at the top; each hides what is behind it, so the stack reads as ridges.
    ridges.forEachIndexed { i, r ->
        val segs = linePoints(r.vibration, r.sound, base(i))
        val isNewest = i == ridges.lastIndex
        val width = if (isNewest) NEWEST_WIDTH.toPx() else RIDGE_WIDTH.toPx()
        for (seg in segs) {
            val line = Path().apply {
                moveTo(seg.first().x, seg.first().y)
                seg.drop(1).forEach { lineTo(it.x, it.y) }
            }
            val closed = Path().apply {
                addPath(line)
                lineTo(seg.last().x, base(i) + 10.dp.toPx())
                lineTo(seg.first().x, base(i) + 10.dp.toPx())
                close()
            }
            drawPath(closed, c.page, style = Fill)
            val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (isNewest && newest < 1f) {
                val measure = PathMeasure()
                measure.setPath(line, false)
                val part = Path()
                measure.getSegment(0f, measure.length * newest, part, true)
                drawPath(part, c.ink, style = stroke)
            } else {
                drawPath(line, c.ink, style = stroke)
            }
        }
    }
    // The usual band is drawn over the lines, not behind them: each line hides everything under it, and the band is what the
    // finished lines add up to, so it has to be seen on top of the last one.
    if (isReady && mean != null) drawBand(ridges, scale, base(slots - 1), amp, vibWidth, gap, usable, c)
}

private fun meanRidge(ridges: List<Ridge>): Ridge? {
    if (ridges.isEmpty()) return null
    fun avg(pick: (Ridge) -> DoubleArray) = DoubleArray(pick(ridges.first()).size) { b -> ridges.sumOf { pick(it)[b] } / ridges.size }
    return Ridge(avg { it.vibration }, avg { it.sound })
}

/** The usual band behind the finished stack: the mean of the normal checks, plus and minus their spread (never under the scorer's own floor). */
private fun DrawScope.drawBand(
    ridges: List<Ridge>, scale: Scale, baseY: Float, amp: Float, vibWidth: Float, gap: Float, usable: Float, c: LearningColors,
) {
    fun band(pick: (Ridge) -> DoubleArray, left: Float, width: Float) {
        val bands = pick(ridges.first()).size
        val mean = DoubleArray(bands) { b -> ridges.sumOf { pick(it)[b] } / ridges.size }
        val half = DoubleArray(bands) { b ->
            val spread = if (ridges.size < 2) 0.0 else sqrt(ridges.sumOf { (pick(it)[b] - mean[b]).let { d -> d * d } } / (ridges.size - 1))
            max(spread, VoiceShape.MIN_HALF_DB)
        }
        val n = (bands - 1) * SAMPLES_PER_BAND + 1
        val path = Path()
        val xs = FloatArray(n) { left + width * it / (n - 1) }
        fun yTop(j: Int): Float {
            val t = j.toDouble() / SAMPLES_PER_BAND
            val h = max(spline(half, t) / scale.range, VoiceShape.MIN_HALF_LEVEL)
            return baseY - amp * (scale.level(spline(mean, t)) + h).toFloat()
        }
        fun yBottom(j: Int): Float {
            val t = j.toDouble() / SAMPLES_PER_BAND
            val h = max(spline(half, t) / scale.range, VoiceShape.MIN_HALF_LEVEL)
            return baseY - amp * max(scale.level(spline(mean, t)) - h, 0.0).toFloat()
        }
        path.moveTo(xs[0], yTop(0))
        for (j in 1 until n) path.lineTo(xs[j], yTop(j))
        for (j in n - 1 downTo 0) path.lineTo(xs[j], yBottom(j))
        path.close()
        clipPath(path) {
            var x = -size.height
            while (x < size.width) {
                drawLine(c.hair, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = HATCH_WIDTH.toPx())
                x += HATCH_STEP.toPx()
            }
        }
        drawPath(path, c.edge, style = Stroke(width = BAND_EDGE.toPx(), join = StrokeJoin.Round))
    }
    band({ it.vibration }, 0f, vibWidth)
    band({ it.sound }, vibWidth + gap, usable - vibWidth)
}
