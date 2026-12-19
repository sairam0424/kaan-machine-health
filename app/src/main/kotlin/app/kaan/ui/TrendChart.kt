package app.kaan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.ui.theme.KaanTheme
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.drawStatus
import app.kaan.ui.theme.statusPalette
import kotlin.math.abs
import kotlin.math.max

/** The newest checks drawn; older ones are in the history list. */
private const val MAX_POINTS = 30

/** Where the scoring puts the WATCH and CHANGED lines (see DriftResult.score: 1.0 is the CHANGED line). */
private const val WATCH_LINE = 0.65
private const val CHANGED_LINE = 1.0
private const val MIN_Y_MAX = 1.5
private const val CLIP_SCORE = 3.0

/**
 * How far each check was from this machine's own normal, over time. It is a distance from the
 * machine's baseline, not a health or severity gauge, and the caption says so. Each point is its
 * status shape (not only a colour), the two dashed lines are the "a little different" and "clearly
 * different" levels, and tapping a point reads out that check in words. The data is read inside the
 * draw lambda, so a tap redraws the chart without recomposing anything else.
 */
@Composable
fun TrendChart(records: List<CheckRecord>, lang: Language, modifier: Modifier = Modifier) {
    val shown = records.takeLast(MAX_POINTS)
    if (shown.size < 2) return

    var selected by remember(shown.size) { mutableIntStateOf(shown.lastIndex) }
    val pick = selected.coerceIn(0, shown.lastIndex)

    val counts = CheckStatus.entries.associateWith { s -> shown.count { it.status == s } }
    val description = Ui.t(
        lang,
        "Trend of the last ${shown.size} checks: ${counts[CheckStatus.NORMAL]} normal, ${counts[CheckStatus.WATCH]} a little different, " +
            "${counts[CheckStatus.CHANGED]} clearly different, ${counts[CheckStatus.SIGNAL_LOST]} with no machine signal. " +
            "Latest: ${Explainer.statusLabel(shown.last().status, lang)}.",
        "पिछली ${shown.size} जाँचों का रुझान: ${counts[CheckStatus.NORMAL]} सामान्य, ${counts[CheckStatus.WATCH]} थोड़ी अलग, " +
            "${counts[CheckStatus.CHANGED]} साफ़ अलग, ${counts[CheckStatus.SIGNAL_LOST]} में मशीन का सिग्नल नहीं मिला। " +
            "सबसे नई: ${Explainer.statusLabel(shown.last().status, lang)}।",
    )
    val lineColor = MaterialTheme.colorScheme.outline
    val ringColor = MaterialTheme.colorScheme.onSurface
    val watchColor = KaanTheme.colors.watch.content
    val changedColor = KaanTheme.colors.changed.content
    val palettes = CheckStatus.entries.associateWith { statusPalette(it) }
    val normalBand = palettes.getValue(CheckStatus.NORMAL).container.copy(alpha = 0.6f)
    val yMax = max(MIN_Y_MAX, shown.maxOf { it.score }.coerceAtMost(CLIP_SCORE) * 1.1)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .semantics { contentDescription = description }
                .pointerInput(shown) {
                    detectTapGestures { tap ->
                        val step = size.width / (shown.size - 1)
                        selected = ((tap.x / step) + 0.5f).toInt().coerceIn(0, shown.lastIndex)
                    }
                },
        ) {
            fun x(i: Int): Float = i * size.width / (shown.size - 1)
            fun y(score: Double): Float = size.height - (score.coerceIn(0.0, yMax) / yMax * size.height).toFloat()

            // The normal zone: a quiet band behind the data, so the line is read against what is normal for this machine.
            drawRect(normalBand, topLeft = Offset(0f, y(WATCH_LINE)), size = Size(size.width, size.height - y(WATCH_LINE)))
            // Dashed against solid, so the two levels differ by pattern as well as by colour.
            val dashes = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            drawLine(watchColor, Offset(0f, y(WATCH_LINE)), Offset(size.width, y(WATCH_LINE)), strokeWidth = 2.5f, pathEffect = dashes)
            drawLine(changedColor, Offset(0f, y(CHANGED_LINE)), Offset(size.width, y(CHANGED_LINE)), strokeWidth = 3.5f)

            val path = Path()
            shown.forEachIndexed { i, r -> if (i == 0) path.moveTo(x(i), y(r.score)) else path.lineTo(x(i), y(r.score)) }
            drawPath(path, lineColor, style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            val side = 22.dp.toPx()
            shown.forEachIndexed { i, r ->
                val p = palettes.getValue(r.status)
                drawStatus(r.status, p.content, p.mark, origin = Offset(x(i) - side / 2f, y(r.score) - side / 2f), side = side)
            }
            val s = shown[pick]
            drawCircle(ringColor, radius = side * 0.85f, center = Offset(x(pick), y(s.score)), style = Stroke(width = 3f))
        }

        val chosen = shown[pick]
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusGlyph(chosen.status, size = 24.dp)
            Text(
                Explainer.shortStatusLabel(chosen.status, lang) + " · " + Ui.ago(chosen.atEpochMs, lang),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            Ui.t(
                lang,
                "Distance from this machine's own normal, oldest to newest. Tap a point to read it. Shaded zone: normal. Dashed line: a little different. Solid line: clearly different.",
                "इस मशीन की अपनी सामान्य स्थिति से दूरी, पुरानी से नई। किसी बिंदु को छूकर पढ़ें। रंगीन पट्टी: सामान्य। धारीदार रेखा: थोड़ा अलग। ठोस रेखा: साफ़ अलग।",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
