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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.ui.theme.KaanTheme
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.drawStatus
import app.kaan.ui.theme.statusPalette
import kotlin.math.max
import kotlin.math.min

/** The newest checks drawn; older ones are in the history list. */
private const val MAX_POINTS = 30

/** Where the scoring puts the WATCH and CHANGED lines (see DriftResult.score: 1.0 is the CHANGED line). */
private const val WATCH_LINE = 0.65
private const val CHANGED_LINE = 1.0
private const val MIN_Y_MAX = 1.5
private const val CLIP_SCORE = 3.0

/** The later half of the checks must differ from the earlier half by this much (in score units) to count as a trend. */
private const val TREND_MARGIN = 0.15

/** A status shape fills at most this share of the gap between two points, so neighbours do not overlap. */
private const val GLYPH_SPACING_SHARE = 0.9f
private const val RING_SHARE = 0.85f

private val CHART_HEIGHT = 168.dp
private val MAX_GLYPH_SIDE = 22.dp

/** Below this side a shape is a smudge, so the chart draws a plain dot instead. */
private val MIN_GLYPH_SIDE = 12.dp
private val DOT_RADIUS = 3.dp
private val DOT_RING_RADIUS = 8.dp
private val WATCH_STROKE = 2.dp
private val CHANGED_STROKE = 3.dp
private val TREND_STROKE = 3.dp
private val RING_STROKE = 2.dp
private val DASH_ON = 6.dp
private val DASH_OFF = 4.dp

private enum class Trend { FURTHER, CLOSER, BACK_NEAR_NORMAL, STEADY }

/** The colours the chart draws with, read once from the theme. */
private class ChartColors(val line: Color, val ring: Color, val watch: Color, val changed: Color, val band: Color)

/** Maps check numbers and scores to canvas positions. Pure arithmetic, so the tap handler and the drawing agree. */
private class ChartScale(private val width: Float, private val height: Float, private val count: Int, private val yMax: Double) {
    val step: Float get() = width / (count - 1)
    fun x(i: Int): Float = i * step
    fun y(score: Double): Float = height - (score.coerceIn(0.0, yMax) / yMax * height).toFloat()
}

/**
 * How far each check was from this machine's own normal, over time. It is a distance from the
 * machine's normal, not a health or severity gauge, and the caption says so. Each point is its
 * status shape where there is room for one (not only a colour), the two dashed and solid lines are
 * the "a little different" and "clearly different" levels, and tapping a point reads out that check
 * in words. For a screen reader the chart is one item that says which way the checks are moving and
 * offers Previous check and Next check actions, so no touch gesture is needed. The selected reading
 * under the chart is announced when it changes.
 */
@Composable
fun TrendChart(records: List<CheckRecord>, lang: Language, modifier: Modifier = Modifier) {
    val shown = records.takeLast(MAX_POINTS)
    if (shown.size < 2) return

    var selected by remember(shown.size) { mutableIntStateOf(shown.lastIndex) }
    val pick = selected.coerceIn(0, shown.lastIndex)
    val chosen = shown[pick]
    val statusWord = Explainer.shortStatusLabel(chosen.status, lang)
    val ago = Ui.ago(chosen.atEpochMs, lang)
    val spokenReading = Ui.t(
        lang,
        "Check ${pick + 1} of ${shown.size}: $statusWord, $ago",
        "जाँच ${pick + 1} / ${shown.size}: $statusWord, $ago",
    )

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TrendCanvas(shown = shown, pick = pick, lang = lang, spokenReading = spokenReading, onPick = { selected = it })
        SelectedReading(chosen.status, "$statusWord · $ago")
        Text(
            Ui.t(
                lang,
                "How far each check was from normal, oldest to newest. Tap a point to read it. Shaded zone: normal. Dashed line: a little different. Solid line: clearly different.",
                "हर जाँच सामान्य स्थिति से कितनी दूर थी, पुरानी से नई। किसी बिंदु को छूकर पढ़ें। भरी हुई पट्टी: सामान्य। धारीदार रेखा: थोड़ा अलग। ठोस रेखा: काफ़ी अलग।",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendCanvas(shown: List<CheckRecord>, pick: Int, lang: Language, spokenReading: String, onPick: (Int) -> Unit) {
    val palettes = CheckStatus.entries.associateWith { statusPalette(it) }
    val fills = palettes.mapValues { it.value.content }
    val marks = palettes.mapValues { it.value.mark }
    val colors = ChartColors(
        line = MaterialTheme.colorScheme.outline,
        ring = MaterialTheme.colorScheme.onSurface,
        watch = KaanTheme.colors.watch.content,
        changed = KaanTheme.colors.changed.content,
        band = palettes.getValue(CheckStatus.NORMAL).container.copy(alpha = 0.6f),
    )
    val yMax = max(MIN_Y_MAX, shown.maxOf { it.score }.coerceAtMost(CLIP_SCORE) * 1.1)
    val description = chartDescription(shown, lang)
    val previousLabel = Ui.t(lang, "Previous check", "पिछली जाँच")
    val nextLabel = Ui.t(lang, "Next check", "अगली जाँच")
    val last = shown.lastIndex

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics {
                contentDescription = description
                stateDescription = spokenReading
                customActions = listOf(
                    CustomAccessibilityAction(previousLabel) { moveSelection(pick, -1, last, onPick) },
                    CustomAccessibilityAction(nextLabel) { moveSelection(pick, 1, last, onPick) },
                )
            }
            .pointerInput(shown.size) {
                detectTapGestures { tap ->
                    val step = size.width / (shown.size - 1)
                    onPick(((tap.x / step) + 0.5f).toInt().coerceIn(0, last))
                }
            },
    ) {
        val scale = ChartScale(size.width, size.height, shown.size, yMax)
        drawGuides(scale, colors)
        drawTrendLine(shown, scale, colors.line)
        drawPoints(shown, pick, scale, fills, marks, colors.ring)
    }
}

/** Moves the selected check by [delta]; false at either end, so a screen reader hears that there is no more. */
private fun moveSelection(current: Int, delta: Int, last: Int, onPick: (Int) -> Unit): Boolean {
    val target = current + delta
    if (target !in 0..last) return false
    onPick(target)
    return true
}

/** The normal zone behind the data, and the two levels drawn as lines that differ by pattern as well as by colour. */
private fun DrawScope.drawGuides(scale: ChartScale, colors: ChartColors) {
    val watchY = scale.y(WATCH_LINE)
    drawRect(colors.band, topLeft = Offset(0f, watchY), size = Size(size.width, size.height - watchY))
    val dashes = PathEffect.dashPathEffect(floatArrayOf(DASH_ON.toPx(), DASH_OFF.toPx()))
    drawLine(colors.watch, Offset(0f, watchY), Offset(size.width, watchY), strokeWidth = WATCH_STROKE.toPx(), pathEffect = dashes)
    val changedY = scale.y(CHANGED_LINE)
    drawLine(colors.changed, Offset(0f, changedY), Offset(size.width, changedY), strokeWidth = CHANGED_STROKE.toPx())
}

private fun DrawScope.drawTrendLine(shown: List<CheckRecord>, scale: ChartScale, color: Color) {
    val path = Path()
    shown.forEachIndexed { i, r ->
        if (i == 0) path.moveTo(scale.x(i), scale.y(r.score)) else path.lineTo(scale.x(i), scale.y(r.score))
    }
    drawPath(path, color, style = Stroke(width = TREND_STROKE.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * One mark per check. Kaan's rule is that a status is a shape and a word, never a colour alone, but a
 * shape only counts where it can be read: when the points sit too close for a shape of at least
 * [MIN_GLYPH_SIDE], the chart falls back to small dots in the status colour, and the shape and the word
 * are carried by the selected reading under the chart and by the History list.
 */
private fun DrawScope.drawPoints(
    shown: List<CheckRecord>,
    pick: Int,
    scale: ChartScale,
    fills: Map<CheckStatus, Color>,
    marks: Map<CheckStatus, Color>,
    ringColor: Color,
) {
    val side = min(MAX_GLYPH_SIDE.toPx(), scale.step * GLYPH_SPACING_SHARE)
    val isShapeReadable = side >= MIN_GLYPH_SIDE.toPx()
    shown.forEachIndexed { i, r ->
        val center = Offset(scale.x(i), scale.y(r.score))
        val fill = fills.getValue(r.status)
        if (isShapeReadable) {
            drawStatus(r.status, fill, marks.getValue(r.status), origin = Offset(center.x - side / 2f, center.y - side / 2f), side = side)
        } else {
            drawCircle(fill, radius = DOT_RADIUS.toPx(), center = center)
        }
    }
    val ringRadius = if (isShapeReadable) side * RING_SHARE else DOT_RING_RADIUS.toPx()
    val ringCenter = Offset(scale.x(pick), scale.y(shown[pick].score))
    drawCircle(ringColor, radius = ringRadius, center = ringCenter, style = Stroke(width = RING_STROKE.toPx()))
}

/** The chosen check as shape plus words. A polite live region, so a screen reader says it when the choice moves. */
@Composable
private fun SelectedReading(status: CheckStatus, text: String) {
    Row(
        modifier = Modifier.mergedRow().announce(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusGlyph(status, size = 24.dp)
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Which way the distance from normal is moving: the later half of the checks against the earlier half.
 * Checks where the machine was not felt carry no distance, so they are left out; with fewer than two
 * real readings there is no trend to state.
 */
private fun trendOf(shown: List<CheckRecord>): Trend? {
    val scores = shown.filter { it.status != CheckStatus.SIGNAL_LOST }.map { it.score }
    if (scores.size < 2) return null
    val half = max(1, scores.size / 2)
    val change = scores.takeLast(half).average() - scores.take(half).average()
    return when {
        change > TREND_MARGIN -> Trend.FURTHER
        change < -TREND_MARGIN -> if (scores.last() < WATCH_LINE) Trend.BACK_NEAR_NORMAL else Trend.CLOSER
        else -> Trend.STEADY
    }
}

private fun trendSentence(shown: List<CheckRecord>, lang: Language): String? {
    val n = shown.size
    return when (trendOf(shown)) {
        null -> null
        Trend.FURTHER -> Ui.t(lang, "Getting further from normal over the last $n checks", "पिछली $n जाँचों में मशीन सामान्य स्थिति से दूर जा रही है")
        Trend.CLOSER -> Ui.t(lang, "Getting closer to normal over the last $n checks", "पिछली $n जाँचों में मशीन सामान्य स्थिति के पास आ रही है")
        Trend.BACK_NEAR_NORMAL -> Ui.t(lang, "Back near normal over the last $n checks", "पिछली $n जाँचों में मशीन फिर सामान्य स्थिति के पास है")
        Trend.STEADY -> Ui.t(lang, "Staying about the same over the last $n checks", "पिछली $n जाँचों में मशीन लगभग एक जैसी रही")
    }
}

/** What a screen reader says for the whole chart: the direction first, then the counts and the latest check. */
private fun chartDescription(shown: List<CheckRecord>, lang: Language): String {
    val counts = CheckStatus.entries.mapNotNull { status ->
        val n = shown.count { it.status == status }
        if (n == 0) null else "$n ${Explainer.shortStatusLabel(status, lang).lowercase()}"
    }.joinToString(", ")
    val latest = Explainer.statusLabel(shown.last().status, lang)
    val body = Ui.t(lang, "${shown.size} checks: $counts. Latest: $latest.", "${shown.size} जाँचें: ${counts}। सबसे नई: ${latest}।")
    val trend = trendSentence(shown, lang) ?: return body
    return Ui.t(lang, "$trend. $body", "${trend}। $body")
}
