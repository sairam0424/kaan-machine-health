package app.kaan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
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
 * machine's baseline, not a health or severity gauge, and the caption says so.
 */
@Composable
fun TrendChart(records: List<CheckRecord>, lang: Language, modifier: Modifier = Modifier) {
    val shown = records.takeLast(MAX_POINTS)
    if (shown.size < 2) return

    // Every shown check is counted, so the spoken numbers always add up to the total.
    val latest = Explainer.statusLabel(shown.last().status, lang)
    val description = Ui.t(
        lang,
        "Trend of the last ${shown.size} checks: ${count(shown, CheckStatus.NORMAL)} normal, " +
            "${count(shown, CheckStatus.WATCH)} a little different, ${count(shown, CheckStatus.CHANGED)} clearly different, " +
            "${count(shown, CheckStatus.SIGNAL_LOST)} with no machine signal. Latest: $latest.",
        "पिछली ${shown.size} जाँचों का रुझान: ${count(shown, CheckStatus.NORMAL)} सामान्य, " +
            "${count(shown, CheckStatus.WATCH)} थोड़ी अलग, ${count(shown, CheckStatus.CHANGED)} साफ़ अलग, " +
            "${count(shown, CheckStatus.SIGNAL_LOST)} में मशीन का सिग्नल नहीं मिला। सबसे नई: $latest।",
    )
    val lineColor = MaterialTheme.colorScheme.outline
    val watchColor = Ui.statusColor(CheckStatus.WATCH)
    val changedColor = Ui.statusColor(CheckStatus.CHANGED)
    val yMax = max(MIN_Y_MAX, shown.maxOf { it.score }.coerceAtMost(CLIP_SCORE) * 1.1)

    Column(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .padding(8.dp)
                .semantics { contentDescription = description },
        ) {
            fun x(i: Int): Float = i * size.width / (shown.size - 1)
            fun y(score: Double): Float = size.height - (score.coerceIn(0.0, yMax) / yMax * size.height).toFloat()

            val dashes = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
            for ((value, color) in listOf(WATCH_LINE to watchColor, CHANGED_LINE to changedColor)) {
                drawLine(color.copy(alpha = 0.7f), Offset(0f, y(value)), Offset(size.width, y(value)), strokeWidth = 2f, pathEffect = dashes)
            }
            val path = Path()
            shown.forEachIndexed { i, r -> if (i == 0) path.moveTo(x(i), y(r.score)) else path.lineTo(x(i), y(r.score)) }
            drawPath(path, lineColor, style = Stroke(width = 3f))
            shown.forEachIndexed { i, r -> drawCircle(Ui.statusColor(r.status), radius = 8f, center = Offset(x(i), y(r.score))) }
        }
        Text(
            Ui.t(
                lang,
                "Distance from this machine's own normal, oldest to newest. Dashed lines: orange = a little different, red = clearly different.",
                "इस मशीन की अपनी सामान्य स्थिति से दूरी, पुरानी से नई। धारीदार रेखाएँ: नारंगी = थोड़ी अलग, लाल = साफ़ अलग।",
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun count(records: List<CheckRecord>, status: CheckStatus): Int = records.count { it.status == status }
