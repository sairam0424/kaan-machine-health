package app.kaan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kaan.domain.ChangeNote
import app.kaan.domain.Channel
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.ui.Ui
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.rememberDrawIn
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

private val BAR_HEIGHT = 12.dp

/**
 * What changed, one row per band. Each row leads with a plain sentence ("Slow rumble is a lot stronger"),
 * then the technical detail (channel, frequency range, dB) in small type. The direction is written, drawn
 * as an arrow and given as a number, so the bar length is never the only carrier. A screen reader hears the
 * plain sentence first, then the detail, as one item.
 */
@Composable
fun ChangeBars(notes: List<ChangeNote>, lang: Language, modifier: Modifier = Modifier, animate: Boolean = true) {
    if (notes.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        notes.forEachIndexed { index, n ->
            ChangeRow(n, lang, index, animate)
        }
    }
}

@Composable
private fun ChangeRow(n: ChangeNote, lang: Language, index: Int, animate: Boolean) {
    val up = n.deltaDb > 0.0
    val db = abs(n.deltaDb).roundToInt()
    val direction = if (up) Ui.t(lang, "higher", "ज़्यादा") else Ui.t(lang, "lower", "कम")
    val where = "${Explainer.channelName(n.channel, lang)}, ${n.lowHz.roundToInt()}-${n.highHz.roundToInt()} Hz"
    val detail = "$where, $db dB $direction"
    val sentence = plainSentence(n, db, lang)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$sentence. $detail" },
    ) {
        Text(
            (if (up) "▲ " else "▼ ") + sentence,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChangeBar((abs(n.deltaDb) / FULL_BAR_DB).coerceIn(MIN_BAR_FILL, 1.0).toFloat(), index, animate)
    }
}

/**
 * The bar: a pale track with a 3:1 outline (WCAG 1.4.11) and a fill from the left. The outline is drawn last, on
 * top. On first appearance the fill grows from empty to [fraction], one row after another; the layout already has
 * its final width, so only the draw phase changes and nothing around the bar moves.
 */
@Composable
private fun ChangeBar(fraction: Float, index: Int, animate: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill = colors.primary
    // Only a fresh answer grows its bars; the same bars on a screen the user comes back to are simply there.
    val growth = rememberDrawIn(
        durationMs = Motion.ENTER_MS,
        delayMs = minOf(index * Motion.STAGGER_STEP_MS, Motion.STAGGER_CAP_MS),
        easing = Motion.Settle,
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(CircleShape)
            .background(colors.surfaceVariant),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(BAR_HEIGHT)
                .drawBehind { drawGrowingPill(fill, if (animate) growth.value else 1f) },
        )
        Box(Modifier.matchParentSize().border(TRACK_EDGE, colors.outline, CircleShape))
    }
}

/** A fully rounded bar [progress] of the way across the draw area. Fully grown it is the same pill as a clipped box. */
private fun DrawScope.drawGrowingPill(color: Color, progress: Float) {
    val width = size.width * progress
    drawRoundRect(
        color = color,
        size = Size(width, size.height),
        cornerRadius = CornerRadius(minOf(width, size.height) / 2f),
    )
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
