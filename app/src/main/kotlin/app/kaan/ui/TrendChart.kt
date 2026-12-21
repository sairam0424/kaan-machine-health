package app.kaan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import app.kaan.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.rememberDrawIn
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.KaanTheme
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.drawStatus
import app.kaan.ui.theme.statusPalette
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/**
 * The newest checks drawn; older ones are in the history list. Few enough that every status shape is
 * at least about 16 dp wide on a 360 dp phone, so no check is ever drawn as a colour-only dot.
 */
private const val CHART_MAX_POINTS = 15

/** Where the scoring puts the WATCH and CHANGED lines (see DriftResult.score: 1.0 is the CHANGED line). */
private const val WATCH_LINE = 0.65
private const val CHANGED_LINE = 1.0
private const val MIN_Y_MAX = 1.5
private const val CLIP_SCORE = 3.0

/** The later half of the checks must differ from the earlier half by this much (in score units) to count as a trend. */
private const val TREND_MARGIN = 0.15

/** Fewer real readings than this say nothing about direction: two halves of one or two checks are just noise. */
private const val MIN_TREND_READINGS = 4

/** Space between the two buttons that step through the checks. */
private val STEP_BUTTON_GAP = 8.dp

/** A status shape fills at most this share of the gap between two points, so neighbours do not overlap. */
private const val GLYPH_SPACING_SHARE = 0.9f
private const val RING_SHARE = 0.85f

private val CHART_HEIGHT = 212.dp
private val MAX_GLYPH_SIDE = 22.dp

/** Space kept free inside the canvas around the plot, so the end points' shapes are drawn and tapped in full. */
private val PLOT_INSET_X = 14.dp
private val PLOT_INSET_Y = 12.dp
private val PLOT_BOTTOM_INSET = 26.dp
private val BAND_EDGE = 1.5.dp
private val CHANGED_STROKE = 2.dp
private val TREND_STROKE = 2.4.dp
private val HATCH_STEP = 6.dp
private val HATCH_WIDTH = 1.5.dp
private val LABEL_GAP = 6.dp
private val TODAY_CLEARANCE = 22.dp
private val PLATE_INSET_X = 3.dp
private val PLATE_INSET_Y = 1.dp
private val LEGEND_GLYPH = 18.dp
private val RING_STROKE = 2.dp
private val DASH_ON = 6.dp
private val DASH_OFF = 4.dp

/** The line sweeps in from the left over this long. */
private const val LINE_DRAW_MS = Motion.SLOW_MS

/** A status shape pops in from this share of its size, and the selection ring grows in from this share of its radius. */
private const val POP_START_SCALE = 0.6f
private const val RING_START_SCALE = 0.7f

private enum class Trend { FURTHER, CLOSER, BACK_NEAR_NORMAL, STEADY }

/** The colours the chart draws with, read once from the theme. */
private class ChartColors(val line: Color, val ring: Color, val changed: Color, val hatch: Color, val edge: Color, val label: Color, val labelStrong: Color, val halo: Color)

/**
 * How far the chart has drawn in, each value 0 to 1. They are read only while drawing, so a frame of the
 * animation redraws the canvas and never recomposes the screen. [line] is the share of the line revealed,
 * [points] has one pop per check in order, [ring] is the selection ring.
 */
private class ChartReveal(val line: State<Float>, val points: List<State<Float>>, val ring: State<Float>)

/**
 * Maps check numbers and scores to canvas positions inside an [inset] margin. Pure arithmetic, so the
 * tap handler and the drawing agree: both use the full canvas width and the same margin.
 */
private class ChartScale(
    private val width: Float,
    private val height: Float,
    private val inset: Offset,
    private val count: Int,
    private val yMax: Double,
    /** Room under the plot for the zone's name, which is drawn below the floor line. */
    private val bottomInset: Float,
) {
    private val plotHeight: Float get() = height - inset.y - bottomInset
    val left: Float get() = inset.x
    val right: Float get() = width - inset.x
    val step: Float get() = (width - 2f * inset.x) / (count - 1)
    fun x(i: Int): Float = inset.x + i * step
    fun y(score: Double): Float = inset.y + plotHeight - (score.coerceIn(0.0, yMax) / yMax * plotHeight).toFloat()

    /** The check nearest to a tap at [tapX], measured on the full canvas, so the end points are fully tappable. */
    fun indexAt(tapX: Float, last: Int): Int = (((tapX - inset.x) / step) + 0.5f).toInt().coerceIn(0, last)
}

/**
 * How far each check was from this machine's own normal, over time. It is a distance from the
 * machine's normal, not a health or severity gauge, and the caption says so. Only the newest
 * [CHART_MAX_POINTS] checks are drawn, so every point can be its status shape (never only a colour);
 * the hatched zone is the machine's usual (up to the "a little different" level) and the dashed line is the "clearly different" level, and
 * tapping a point reads out that check in words. A point is a thin tap target, so two full-size buttons
 * under the chart step to the earlier or later check. For a screen reader the chart is one item that says
 * which way the checks are moving and offers the same two steps as actions, so no touch gesture is
 * needed. The selected reading under the chart is announced when it changes; the buttons are not.
 */
@Composable
fun TrendChart(records: List<CheckRecord>, lang: Language, modifier: Modifier = Modifier) {
    val shown = records.takeLast(CHART_MAX_POINTS)
    if (shown.size < 2) return

    var selected by remember(shown.size) { mutableIntStateOf(shown.lastIndex) }
    val pick = selected.coerceIn(0, shown.lastIndex)
    val chosen = shown[pick]
    val statusWord = Explainer.shortStatusLabel(chosen.status, lang)
    val ago = Ui.ago(chosen.atEpochMs, lang)
    // The number is the check's place among all checks, not among the drawn ones.
    val checkNumber = records.size - shown.size + pick + 1
    val spokenReading = Ui.t(
        lang,
        "Check $checkNumber of ${records.size}: $statusWord, $ago",
        "जाँच $checkNumber / ${records.size}: $statusWord, $ago",
    )

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TrendCanvas(
            shown = shown,
            total = records.size,
            pick = pick,
            lang = lang,
            spokenReading = spokenReading,
            onPick = { selected = it },
        )
        StatusLegend(lang)
        SelectedReading(chosen.status, "$statusWord · $ago")
        StepButtons(pick = pick, last = shown.lastIndex, lang = lang, onPick = { selected = it })
        // The direction in words comes first: the chart is a picture of this sentence, not the other way round.
        trendSentence(shown, lang)?.let { Text("$it.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface) }
        Text(
            captionText(lang, hasOlder = records.size > shown.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A key to the three shapes the points use, drawn with the same shapes and the words the rest of the app uses. */
@Composable
private fun StatusLegend(lang: Language) {
    // Wraps onto a second line when the words are long (Hindi, large text) instead of squeezing the last one.
    FlowRow(
        Modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(CheckStatus.NORMAL, CheckStatus.WATCH, CheckStatus.CHANGED).forEach { status ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusGlyph(status, size = LEGEND_GLYPH)
                Text(Explainer.shortStatusLabel(status, lang).lowercase(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/**
 * The caption under the chart. It explains the lines and the held point, and when older checks are not drawn it says
 * so and points to History.
 */
private fun captionText(lang: Language, hasOlder: Boolean): String {
    val base = Ui.t(
        lang,
        "How far each check was from this machine's own normal, oldest to newest. Tap a point to read it. Hatched zone: usual for this machine. Dashed line: clearly different above it.",
        "हर जाँच इस मशीन की अपनी सामान्य स्थिति से कितनी दूर थी, पुरानी से नई। किसी बिंदु को छूकर पढ़ें। धारीदार हिस्सा: इस मशीन के लिए सामान्य। टूटी रेखा: उसके ऊपर साफ़ अलग।",
    )
    // The chart draws the raw distance, but the word is held back until a repeat (see Confirmation), so a point can sit above the dashed line and still be marked "a little different".
    val held = Ui.t(
        lang,
        "A point above the dashed line can still read 'A little different': Kaan says 'Clearly different' only when the check just before it also stood out.",
        "टूटी रेखा के ऊपर का बिंदु भी 'थोड़ा अलग' पढ़ा जा सकता है: Kaan 'साफ़ अलग' तभी कहता है जब उससे ठीक पहले की जाँच भी अलग दिखी हो।",
    )
    if (!hasOlder) return "$base $held"
    val older = Ui.t(
        lang,
        "Showing the last $CHART_MAX_POINTS checks. See History below.",
        "सबसे नई $CHART_MAX_POINTS जाँचें दिख रही हैं। नीचे इतिहास भी देखें।",
    )
    return "$base $held $older"
}

@Composable
private fun TrendCanvas(shown: List<CheckRecord>, total: Int, pick: Int, lang: Language, spokenReading: String, onPick: (Int) -> Unit) {
    val palettes = CheckStatus.entries.associateWith { statusPalette(it) }
    val fills = palettes.mapValues { it.value.content }
    val marks = palettes.mapValues { it.value.mark }
    val edges = palettes.mapValues { it.value.edge }
    val colors = ChartColors(
        line = MaterialTheme.colorScheme.onSurface,
        ring = MaterialTheme.colorScheme.onSurface,
        changed = KaanTheme.colors.changed.line,
        hatch = MaterialTheme.colorScheme.outlineVariant,
        edge = KaanTheme.colors.ink3,
        label = MaterialTheme.colorScheme.onSurfaceVariant,
        labelStrong = MaterialTheme.colorScheme.onSurface,
        halo = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    )
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val labelBold = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
    val clearlyLabel = Ui.t(lang, "Clearly different above this line", "इस रेखा के ऊपर साफ़ अलग")
    val usualLabel = Ui.t(lang, "Usual for this machine", "इस मशीन के लिए सामान्य")
    val newestAt = shown.last().atEpochMs
    val todayLabel = remember(newestAt, lang) { newestPointWord(newestAt, System.currentTimeMillis(), ZoneId.systemDefault(), lang) }
    val yMax = max(MIN_Y_MAX, shown.maxOf { it.score }.coerceAtMost(CLIP_SCORE) * 1.1)
    val description = chartDescription(shown, total, lang)
    val previousLabel = earlierCheckLabel(lang)
    val nextLabel = laterCheckLabel(lang)
    val last = shown.lastIndex
    val reveal = rememberChartReveal(count = shown.size, pick = pick)

    // No padding modifier: the margin lives inside the drawing (see ChartScale), so the semantics and the
    // tap area cover the whole canvas and the first and last points can be tapped on their outer half too.
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .semantics {
                contentDescription = description
                stateDescription = spokenReading
                customActions = listOf(
                    CustomAccessibilityAction(previousLabel) { moveSelection(pick, -1, last, onPick) },
                    CustomAccessibilityAction(nextLabel) { moveSelection(pick, 1, last, onPick) },
                )
            }
            .pointerInput(shown.size, yMax) {
                detectTapGestures { tap ->
                    val margin = Offset(PLOT_INSET_X.toPx(), PLOT_INSET_Y.toPx())
                    val scale = ChartScale(size.width.toFloat(), size.height.toFloat(), margin, shown.size, yMax, PLOT_BOTTOM_INSET.toPx())
                    onPick(scale.indexAt(tap.x, last))
                }
            },
    ) {
        val margin = Offset(PLOT_INSET_X.toPx(), PLOT_INSET_Y.toPx())
        val scale = ChartScale(size.width, size.height, margin, shown.size, yMax, PLOT_BOTTOM_INSET.toPx())
        drawGuides(scale, colors, measurer, labelStyle, clearlyLabel, usualLabel)
        drawTrendLine(shown, scale, colors.line, reveal.line.value)
        drawPoints(shown, pick, scale, fills, marks, edges, colors.ring, reveal)
        if (reveal.points.last().value >= 1f) drawTodayLabel(shown, pick, scale, measurer, todayLabel, labelBold.copy(color = colors.labelStrong), colors.halo)
    }
}

/**
 * Plays the chart in once when it first appears, and again when a check is added: the line sweeps in over
 * [LINE_DRAW_MS], and each check pops in a little after the one before it, the whole run spread over at most
 * [Motion.STAGGER_CAP_MS], so the shapes follow the line from left to right. The selection ring grows in over
 * [Motion.EXIT_MS] each time the selected check changes. With animations off everything starts complete.
 */
@Composable
private fun rememberChartReveal(count: Int, pick: Int): ChartReveal {
    val line = rememberDrawIn(key = count, durationMs = LINE_DRAW_MS, easing = Motion.Settle)
    val step = minOf(Motion.STAGGER_STEP_MS, Motion.STAGGER_CAP_MS / maxOf(count - 1, 1))
    val points = List(count) { i -> rememberDrawIn(key = count, durationMs = Motion.ENTER_MS, delayMs = i * step) }
    val ring = rememberDrawIn(key = pick, durationMs = Motion.EXIT_MS, easing = Motion.Settle)
    return ChartReveal(line, points, ring)
}

/** One name for each step, shared by the visible buttons and the screen-reader actions. */
private fun earlierCheckLabel(lang: Language): String = Ui.t(lang, "Earlier check", "पिछली जाँच")

private fun laterCheckLabel(lang: Language): String = Ui.t(lang, "Later check", "अगली जाँच")

/**
 * Two equal, full-size text buttons that step the selection, for people who cannot hit the thin point
 * columns. At either end the button that cannot move is disabled, so it looks and acts unavailable.
 * Not a live region: the reading above them is the one that is announced.
 */
@Composable
private fun StepButtons(pick: Int, last: Int, lang: Language, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(STEP_BUTTON_GAP)) {
        StepButton(earlierCheckLabel(lang), isEnabled = pick > 0, modifier = Modifier.weight(1f)) {
            moveSelection(pick, -1, last, onPick)
        }
        StepButton(laterCheckLabel(lang), isEnabled = pick < last, modifier = Modifier.weight(1f)) {
            moveSelection(pick, 1, last, onPick)
        }
    }
}

@Composable
private fun StepButton(label: String, isEnabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = isEnabled, modifier = modifier.heightIn(min = Dimens.touch)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Moves the selected check by [delta]; false at either end, so a screen reader hears that there is no more. */
private fun moveSelection(current: Int, delta: Int, last: Int, onPick: (Int) -> Unit): Boolean {
    val target = current + delta
    if (target !in 0..last) return false
    onPick(target)
    return true
}

/**
 * The usual zone behind the data, hatched with an ink edge on top and named; above it the one line that matters,
 * dashed and named, "clearly different above this line". The zone and the line differ by pattern as well as by colour.
 */
private fun DrawScope.drawGuides(
    scale: ChartScale,
    colors: ChartColors,
    measurer: TextMeasurer,
    style: TextStyle,
    clearlyLabel: String,
    usualLabel: String,
) {
    val watchY = scale.y(WATCH_LINE)
    val floorY = scale.y(0.0)
    val zone = Path().apply { addRect(Rect(scale.left, watchY, scale.right, floorY)) }
    clipPath(zone) {
        val step = HATCH_STEP.toPx()
        val h = floorY - watchY
        var x = scale.left - h
        while (x < scale.right) {
            drawLine(colors.hatch, Offset(x, floorY), Offset(x + h, watchY), strokeWidth = HATCH_WIDTH.toPx())
            x += step
        }
    }
    drawLine(colors.edge, Offset(scale.left, watchY), Offset(scale.right, watchY), strokeWidth = BAND_EDGE.toPx())
    val changedY = scale.y(CHANGED_LINE)
    val dashes = PathEffect.dashPathEffect(floatArrayOf(DASH_ON.toPx(), DASH_OFF.toPx()))
    drawLine(colors.changed, Offset(scale.left, changedY), Offset(scale.right, changedY), strokeWidth = CHANGED_STROKE.toPx(), pathEffect = dashes)
    // Labels measure inside the plot's width and end in an ellipsis rather than run off it (large text, long Hindi).
    val room = Constraints(maxWidth = (scale.right - scale.left - 8.dp.toPx()).toInt().coerceAtLeast(1))
    val lineLabel = measurer.measure(clearlyLabel, style.copy(color = colors.label), overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = room)
    drawText(lineLabel, topLeft = Offset(scale.left + 4.dp.toPx(), changedY - lineLabel.size.height - 2.dp.toPx()))
    val zoneLabel = measurer.measure(usualLabel, style.copy(color = colors.label), overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = room)
    drawText(zoneLabel, topLeft = Offset(scale.left, floorY + 4.dp.toPx()))
}

/**
 * "Today" (or "Latest" when that check is not from today) beside the newest point, on the side the line is not on: when the checks are rising the line comes in from below, so
 * the word goes above and to the left; when they are falling it goes below. A faint page-coloured plate keeps it readable if it
 * still crosses a guide.
 */
private fun DrawScope.drawTodayLabel(
    shown: List<CheckRecord>,
    pick: Int,
    scale: ChartScale,
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    halo: Color,
) {
    val points = shown.mapIndexed { i, r -> Offset(scale.x(i), scale.y(r.score)) }
    val last = points.last()
    val previous = points[points.lastIndex - 1]
    val label = measurer.measure(text, style, overflow = TextOverflow.Clip, maxLines = 1)
    val gap = LABEL_GAP.toPx()
    val w = label.size.width.toFloat()
    val h = label.size.height.toFloat()
    // Clear of the ring drawn round the selected point (it reaches about 19 dp from the centre).
    val clear = TODAY_CLEARANCE.toPx()
    val side = glyphSide(scale)
    val ringHalf = side * RING_SHARE + RING_STROKE.toPx() / 2f
    val above = previous.y >= last.y
    val usual = Offset((last.x - w - clear).coerceAtLeast(scale.left), if (above) last.y - h - gap else last.y + gap)
    val changedY = scale.y(CHANGED_LINE)
    val candidates = listOf(
        usual,
        Offset(last.x - w / 2f, last.y + ringHalf + gap),
        Offset(last.x - w / 2f, last.y - ringHalf - gap - h),
        // Under the dashed line, when the newest check sits just above it.
        Offset(last.x - w / 2f, changedY + CHANGED_STROKE.toPx() / 2f + gap),
        Offset(size.width, last.y - ringHalf - gap - h),
        Offset(size.width, last.y + ringHalf + gap),
        Offset(last.x - ringHalf - gap - w, last.y - h / 2f),
    )
    val half = side / 2f
    val ringCenter = points[pick]
    val shapes = points.map { Rect(it.x - half, it.y - half, it.x + half, it.y + half) } +
        Rect(ringCenter.x - ringHalf, ringCenter.y - ringHalf, ringCenter.x + ringHalf, ringCenter.y + ringHalf)
    val guideHalf = max(BAND_EDGE.toPx(), CHANGED_STROKE.toPx()) / 2f
    val guides = listOf(scale.y(WATCH_LINE), changedY).map { Rect(scale.left, it - guideHalf, scale.right, it + guideHalf) }
    val inset = Offset(PLATE_INSET_X.toPx(), PLATE_INSET_Y.toPx())
    val spot = pickTodayLabelSpot(candidates, Size(w, h), inset, Rect(scale.left, 0f, size.width, size.height), TodayLabelObstacles(shapes, points, guides))
    drawRoundRect(halo, Offset(spot.x - inset.x, spot.y - inset.y), Size(w + 2f * inset.x, h + 2f * inset.y), CornerRadius(4.dp.toPx()))
    drawText(label, topLeft = spot)
}

/** One status shape's side: at most [MAX_GLYPH_SIDE], and never wider than the spacing between checks allows. */
private fun DrawScope.glyphSide(scale: ChartScale): Float = min(MAX_GLYPH_SIDE.toPx(), scale.step * GLYPH_SPACING_SHARE)

/** The line, revealed from the left up to [reveal] (0 to 1). Fully revealed it is drawn with no clip, exactly as at rest. */
private fun DrawScope.drawTrendLine(shown: List<CheckRecord>, scale: ChartScale, color: Color, reveal: Float) {
    val path = Path()
    shown.forEachIndexed { i, r ->
        if (i == 0) path.moveTo(scale.x(i), scale.y(r.score)) else path.lineTo(scale.x(i), scale.y(r.score))
    }
    val stroke = Stroke(width = TREND_STROKE.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (reveal >= 1f) {
        drawPath(path, color, style = stroke)
    } else {
        clipRect(right = scale.left + (size.width - scale.left) * reveal) { drawPath(path, color, style = stroke) }
    }
}

/**
 * One mark per check. Kaan's rule is that a status is a shape and a word, never a colour alone, so every
 * check is drawn as its status shape. The chart shows at most [CHART_MAX_POINTS] checks, which keeps each
 * shape wide enough to read on a small phone; there is no colour-only dot.
 */
private fun DrawScope.drawPoints(
    shown: List<CheckRecord>,
    pick: Int,
    scale: ChartScale,
    fills: Map<CheckStatus, Color>,
    marks: Map<CheckStatus, Color>,
    edges: Map<CheckStatus, Color>,
    ringColor: Color,
    reveal: ChartReveal,
) {
    val side = glyphSide(scale)
    shown.forEachIndexed { i, r ->
        val center = Offset(scale.x(i), scale.y(r.score))
        drawPoint(r.status, fills.getValue(r.status), marks.getValue(r.status), edges.getValue(r.status), center, side, reveal.points[i].value)
    }
    // The ring belongs to its check: it never shows before that check has started to pop in.
    val ringReveal = reveal.ring.value * reveal.points[pick].value
    if (ringReveal <= 0f) return
    val ringCenter = Offset(scale.x(pick), scale.y(shown[pick].score))
    val ringRadius = side * RING_SHARE * grownScale(RING_START_SCALE, ringReveal)
    drawCircle(
        ringColor.copy(alpha = ringColor.alpha * ringReveal),
        radius = ringRadius,
        center = ringCenter,
        style = Stroke(width = RING_STROKE.toPx()),
    )
}

/** One status shape popping in: [pop] 0 draws nothing, 1 is the full shape. It grows from the centre and fades up as it goes. */
private fun DrawScope.drawPoint(status: CheckStatus, fill: Color, mark: Color, edge: Color, center: Offset, side: Float, pop: Float) {
    if (pop <= 0f) return
    val popSide = side * grownScale(POP_START_SCALE, pop)
    val origin = Offset(center.x - popSide / 2f, center.y - popSide / 2f)
    drawStatus(status, fill.copy(alpha = fill.alpha * pop), mark.copy(alpha = mark.alpha * pop), origin = origin, side = popSide, edge = edge.copy(alpha = edge.alpha * pop))
}

/** From [start] at progress 0 to exactly 1 at progress 1, so a finished chart is drawn at its true size. */
private fun grownScale(start: Float, progress: Float): Float = start + (1f - start) * progress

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
 * Checks where the machine was not felt carry no distance, so they are left out; with fewer than
 * [MIN_TREND_READINGS] real readings there is no trend to state.
 */
private fun trendOf(shown: List<CheckRecord>): Trend? {
    val scores = shown.filter { it.status != CheckStatus.SIGNAL_LOST }.map { it.score }
    if (scores.size < MIN_TREND_READINGS) return null
    val half = max(1, scores.size / 2)
    val change = scores.takeLast(half).average() - scores.take(half).average()
    return when {
        change > TREND_MARGIN -> Trend.FURTHER
        change < -TREND_MARGIN -> if (scores.last() < WATCH_LINE) Trend.BACK_NEAR_NORMAL else Trend.CLOSER
        else -> Trend.STEADY
    }
}

/** No direction under [MIN_TREND_READINGS] checks: the sentence says so instead of guessing. No full stop; the caller adds it. */
private fun trendSentence(shown: List<CheckRecord>, lang: Language): String? {
    val n = shown.size
    if (n < MIN_TREND_READINGS) {
        return Ui.t(lang, "Only $n checks so far, too few to see a direction", "अभी सिर्फ़ $n जाँचें हुई हैं, दिशा समझने के लिए बहुत कम")
    }
    return when (trendOf(shown)) {
        null -> null
        Trend.FURTHER -> Ui.t(lang, "Getting further from this machine's normal over the last $n checks", "पिछली $n जाँचों में मशीन सामान्य स्थिति से दूर जा रही है")
        Trend.CLOSER -> Ui.t(lang, "Getting closer to this machine's normal over the last $n checks", "पिछली $n जाँचों में मशीन सामान्य स्थिति के पास आ रही है")
        Trend.BACK_NEAR_NORMAL -> Ui.t(lang, "Back near this machine's normal over the last $n checks", "पिछली $n जाँचों में मशीन फिर सामान्य स्थिति के पास है")
        // Says the checks resemble each other, not that things are fine: a run of clearly different checks is steady too.
        Trend.STEADY -> Ui.t(lang, "The latest checks are similar to each other", "हाल की जाँचें एक-दूसरे जैसी हैं")
    }
}

/**
 * What a screen reader says for the whole chart: the direction first, then the counts (against this
 * machine's own normal) and the latest check. [total] is every check on file, [shown] the drawn ones.
 */
private fun chartDescription(shown: List<CheckRecord>, total: Int, lang: Language): String {
    val counts = CheckStatus.entries.mapNotNull { status ->
        val n = shown.count { it.status == status }
        if (n == 0) null else "$n ${Explainer.shortStatusLabel(status, lang).lowercase()}"
    }.joinToString(", ")
    val latest = Explainer.statusLabel(shown.last().status, lang)
    val scope = if (total > shown.size) {
        Ui.t(lang, "Last ${shown.size} of $total checks", "$total में से आख़िरी ${shown.size} जाँचें")
    } else {
        Ui.t(lang, "${shown.size} checks", "${shown.size} जाँचें")
    }
    val body = Ui.t(
        lang,
        "$scope, against this machine's own normal: $counts. Latest: $latest.",
        "$scope, इस मशीन की अपनी सामान्य स्थिति से तुलना में: ${counts}। सबसे नई: ${latest}।",
    )
    val trend = trendSentence(shown, lang) ?: return body
    return Ui.t(lang, "$trend. $body", "${trend}। $body")
}
