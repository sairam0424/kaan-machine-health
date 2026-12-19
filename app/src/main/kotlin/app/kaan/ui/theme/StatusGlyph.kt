package app.kaan.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckStatus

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
 */
@Composable
fun StatusGlyph(status: CheckStatus, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val p = statusPalette(status)
    Canvas(modifier.size(size)) { drawStatus(status, p.content, p.mark) }
}

/** Draws the status shape inside a square of side [side] at [origin]. Shared by the glyph and the chart points. */
fun DrawScope.drawStatus(status: CheckStatus, fill: Color, mark: Color, origin: Offset = Offset.Zero, side: Float = size.minDimension) {
    fun x(f: Float) = origin.x + f * side
    fun y(f: Float) = origin.y + f * side
    val stroke = side * 0.1f
    val round = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun exclamation(top: Float, bottom: Float, dot: Float) {
        drawLine(mark, Offset(x(0.5f), y(top)), Offset(x(0.5f), y(bottom)), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(mark, radius = stroke * 0.62f, center = Offset(x(0.5f), y(dot)))
    }

    when (status) {
        CheckStatus.NORMAL -> {
            drawCircle(fill, radius = side / 2f, center = Offset(x(0.5f), y(0.5f)))
            val tick = Path().apply {
                moveTo(x(0.27f), y(0.52f))
                lineTo(x(0.43f), y(0.68f))
                lineTo(x(0.74f), y(0.34f))
            }
            drawPath(tick, mark, style = round)
        }
        CheckStatus.WATCH -> {
            val triangle = Path().apply {
                moveTo(x(0.5f), y(0.1f))
                lineTo(x(0.93f), y(0.86f))
                lineTo(x(0.07f), y(0.86f))
                close()
            }
            // Fill plus a same-colour round stroke gives soft corners.
            drawPath(triangle, fill, style = Fill)
            drawPath(triangle, fill, style = Stroke(width = side * 0.08f, join = StrokeJoin.Round))
            exclamation(top = 0.4f, bottom = 0.6f, dot = 0.74f)
        }
        CheckStatus.CHANGED -> {
            val diamond = Path().apply {
                moveTo(x(0.5f), y(0.04f))
                lineTo(x(0.96f), y(0.5f))
                lineTo(x(0.5f), y(0.96f))
                lineTo(x(0.04f), y(0.5f))
                close()
            }
            drawPath(diamond, fill, style = Fill)
            drawPath(diamond, fill, style = Stroke(width = side * 0.08f, join = StrokeJoin.Round))
            exclamation(top = 0.27f, bottom = 0.55f, dot = 0.72f)
        }
        CheckStatus.SIGNAL_LOST -> {
            drawCircle(fill, radius = side / 2f - stroke / 2f, center = Offset(x(0.5f), y(0.5f)), style = Stroke(width = stroke))
            drawLine(fill, Offset(x(0.3f), y(0.5f)), Offset(x(0.7f), y(0.5f)), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}
