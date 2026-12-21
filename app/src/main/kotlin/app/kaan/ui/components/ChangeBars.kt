package app.kaan.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kaan.domain.ChangeNote
import app.kaan.domain.Channel
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.ui.Ui
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.rememberDrawIn
import app.kaan.ui.theme.statusPalette
import kotlin.math.abs
import kotlin.math.roundToInt

/** A change of this many dB fills the bar. Larger changes are shown as full, and the number still says the truth. */
private const val FULL_BAR_DB = 15.0

/** Smallest share of the bar that is filled, so even a small change leaves a visible sliver. */
private const val MIN_BAR_FILL = 0.04

/** Centre-frequency limits (Hz): below 50 slow rumble, below 300 low hum, up to 2000 buzz, above that high whine. */
private const val SLOW_RUMBLE_BELOW_HZ = 50.0
private const val LOW_HUM_BELOW_HZ = 300.0
private const val BUZZ_UP_TO_HZ = 2000.0

/** Size limits (whole dB, as shown): below 3 a bit, 3 up to 6 clearly, 6 or more a lot. */
private const val CLEARLY_FROM_DB = 3
private const val A_LOT_FROM_DB = 6

private val BAR_HEIGHT = 14.dp
private val ARROW_SIZE = 18.dp
private val USUAL_EDGE = 3.dp
private val HATCH_STEP = 5.dp
private val HATCH_WIDTH = 1.5.dp

/** The hatched "usual" cell takes this share of the bar's length; the coloured change starts after it. */
private const val USUAL_SHARE = 0.24f

/**
 * What changed, one row per band. Each row leads with a plain sentence ("Slow rumble is a lot stronger") and an arrow
 * for the direction, then the technical detail (channel, frequency range, dB) in small type, then a bar. The bar starts
 * with a hatched cell for "usual" and the change is filled after it in the status colour, so how far past usual it
 * reaches is a length, not only a colour. The direction is written, drawn as an arrow and given as a number, so the bar
 * is never the only carrier. A screen reader hears the plain sentence first, then the detail, as one item.
 */
@Composable
fun ChangeBars(notes: List<ChangeNote>, status: CheckStatus, lang: Language, modifier: Modifier = Modifier, animate: Boolean = true) {
    if (notes.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        notes.forEachIndexed { index, n ->
            ChangeRow(n, status, lang, index, animate)
        }
    }
}

@Composable
private fun ChangeRow(n: ChangeNote, status: CheckStatus, lang: Language, index: Int, animate: Boolean) {
    val up = n.deltaDb > 0.0
    val db = abs(n.deltaDb).roundToInt()
    val direction = if (up) Ui.t(lang, "higher", "ज़्यादा") else Ui.t(lang, "lower", "कम")
    val where = "${Explainer.channelName(n.channel, lang)}, ${n.lowHz.roundToInt()}-${n.highHz.roundToInt()} Hz"
    val detail = "$where, $db dB $direction"
    val sentence = plainSentence(n, db, lang)
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$sentence. $detail" },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DirectionArrow(up)
            Text(sentence, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChangeBar((abs(n.deltaDb) / FULL_BAR_DB).coerceIn(MIN_BAR_FILL, 1.0).toFloat(), status, index, animate)
        Text(Ui.t(lang, "usual", "सामान्य"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** An arrow in ink, up for stronger and down for weaker: the same direction the sentence and the number say. */
@Composable
private fun DirectionArrow(up: Boolean) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(ARROW_SIZE)) {
        val width = 2.6.dp.toPx()
        val tip = if (up) 0.15f else 0.85f
        val tail = if (up) 0.85f else 0.15f
        val wing = if (up) 0.3f else -0.3f
        drawLine(color, Offset(size.width * 0.5f, size.height * tail), Offset(size.width * 0.5f, size.height * tip), strokeWidth = width, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(size.width * 0.22f, size.height * (tip + wing))
            lineTo(size.width * 0.5f, size.height * tip)
            lineTo(size.width * 0.78f, size.height * (tip + wing))
        }
        drawPath(head, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * The bar: an inset track with a 3:1 outline (WCAG 1.4.11), a hatched cell for "usual" at the start with a heavy ink
 * edge, and the change filled after it. The outline is drawn last, on top. On first appearance the fill grows from the
 * usual cell to [fraction], one row after another; the layout already has its final width, so only the draw phase
 * changes and nothing around the bar moves.
 */
@Composable
private fun ChangeBar(fraction: Float, status: CheckStatus, index: Int, animate: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill = statusPalette(status).line
    val hatch = colors.outlineVariant
    val ink = colors.onSurface
    val track = colors.surfaceVariant
    val outline = colors.outline
    // Only a fresh answer grows its bars; the same bars on a screen the user comes back to are simply there.
    val growth = rememberDrawIn(
        durationMs = Motion.BAR_MS,
        delayMs = minOf(index * Motion.STAGGER_STEP_MS, Motion.STAGGER_CAP_MS),
        easing = Motion.Effects,
    )
    Canvas(Modifier.fillMaxWidth().height(BAR_HEIGHT)) {
        val radius = CornerRadius(size.height / 2f)
        val usualEnd = size.width * USUAL_SHARE
        val barShape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, radius)) }
        drawPath(barShape, track)
        clipPath(barShape) {
            val room = size.width - usualEnd
            val reach = room * fraction * (if (animate) growth.value else 1f)
            drawRect(fill, Offset(usualEnd, 0f), Size(reach, size.height))
            drawRect(track, Offset(0f, 0f), Size(usualEnd, size.height))
            clipRect(right = usualEnd) {
                var x = -size.height
                while (x < usualEnd) {
                    drawLine(hatch, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = HATCH_WIDTH.toPx())
                    x += HATCH_STEP.toPx()
                }
            }
            drawLine(ink, Offset(usualEnd - USUAL_EDGE.toPx() / 2f, 0f), Offset(usualEnd - USUAL_EDGE.toPx() / 2f, size.height), strokeWidth = USUAL_EDGE.toPx())
        }
        val edge = TRACK_EDGE.toPx()
        drawRoundRect(
            outline, Offset(edge / 2f, edge / 2f), Size(size.width - edge, size.height - edge),
            CornerRadius(size.height / 2f - edge / 2f), style = Stroke(edge),
        )
    }
}

/** What the sentence is about, and whether its Hindi noun is feminine (the Hindi verb and "a bit" agree with it). */
private data class Subject(val text: String, val isFeminine: Boolean)

/** "<what> is <how much> <direction>", for example "Slow rumble is a lot stronger". Never says why. */
private fun plainSentence(n: ChangeNote, db: Int, lang: Language): String {
    val subject = subjectOf(n, lang)
    val amount = amountWord(db, lang, subject.isFeminine)
    val change = changeWord(stronger = n.deltaDb > 0.0, lang, subject.isFeminine)
    return Ui.t(lang, "${subject.text} is $amount $change", "${subject.text} $amount $change")
}

/** The plain word for the band's centre frequency. A note that is not a frequency band falls back to its channel name. */
private fun subjectOf(n: ChangeNote, lang: Language): Subject {
    if (!isFrequencyBand(n)) {
        return Subject(Explainer.channelName(n.channel, lang), isFeminine = n.channel != Channel.VIBRATION)
    }
    val centre = (n.lowHz + n.highHz) / 2.0
    val text = when {
        centre < SLOW_RUMBLE_BELOW_HZ -> Ui.t(lang, "Slow rumble", "धीमी गड़गड़ाहट")
        centre < LOW_HUM_BELOW_HZ -> Ui.t(lang, "Low hum", "घूँ-घूँ की आवाज़")
        centre <= BUZZ_UP_TO_HZ -> Ui.t(lang, "Buzz", "भनभनाहट")
        else -> Ui.t(lang, "High whine", "सीटी जैसी आवाज़")
    }
    return Subject(text, isFeminine = true)
}

private fun isFrequencyBand(n: ChangeNote): Boolean =
    n.lowHz.isFinite() && n.highHz.isFinite() && n.lowHz >= 0.0 && n.highHz >= n.lowHz && n.highHz > 0.0

/** How much, from the whole-dB number shown beside it, so the word and the number never disagree. */
private fun amountWord(db: Int, lang: Language, isFeminine: Boolean): String = when {
    db < CLEARLY_FROM_DB -> Ui.t(lang, "a bit", if (isFeminine) "थोड़ी" else "थोड़ा")
    db < A_LOT_FROM_DB -> Ui.t(lang, "clearly", "साफ़ तौर पर")
    else -> Ui.t(lang, "a lot", "काफ़ी")
}

private fun changeWord(stronger: Boolean, lang: Language, isFeminine: Boolean): String {
    val happened = if (isFeminine) "हुई" else "हुआ"
    return if (stronger) Ui.t(lang, "stronger", "तेज़ $happened") else Ui.t(lang, "weaker", "कम $happened")
}
