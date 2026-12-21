package app.kaan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.ui.Ui
import app.kaan.ui.asAnnouncedHeading
import app.kaan.ui.asHeading
import app.kaan.ui.mergedRow
import app.kaan.ui.motion.pressScale
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.statusPalette

private val CARD_BORDER_WIDTH = 1.dp

/**
 * A plain card on the default surface uses the outline colour at this strength: 3.4:1 or better against
 * both the card and the page, in light and dark (checked with the contrast script).
 */
private const val PLAIN_CARD_BORDER_ALPHA = 0.8f

private val HERO_GLYPH_SIZE = 64.dp
private val HERO_BORDER_WIDTH = 2.dp
private val HERO_GAP = 16.dp

/**
 * At this text scale or above the hero stacks the glyph over the word, with a smaller glyph.
 * 1.3 is the largest setting on Android 11, so the test is ">=", not ">".
 */
private const val HERO_STACK_FONT_SCALE = 1.3f
private val HERO_GLYPH_SIZE_STACKED = 64.dp
private val HERO_GAP_STACKED = 8.dp

private val EXAMPLE_CHIP_BORDER_WIDTH = 2.dp

private val CHEVRON_SIZE = 24.dp
private val CHEVRON_STROKE_WIDTH = 2.6.dp
private const val CHEVRON_LEFT = 0.36f
private const val CHEVRON_RIGHT = 0.68f
private const val CHEVRON_TOP = 0.16f
private const val CHEVRON_MIDDLE = 0.5f
private const val CHEVRON_BOTTOM = 0.84f

/**
 * The card edge. A plain card on the default surface gets the outline colour at [PLAIN_CARD_BORDER_ALPHA].
 * A tappable card, or one on a coloured container, gets the full outline colour: a see-through line would
 * pick up the container colour and fall below 3:1 on some of them (the dark teal hint card, for one).
 */
@Composable
private fun defaultCardBorder(container: Color, isClickable: Boolean): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    val isPlainOnSurface = !isClickable && container == scheme.surface
    val color = if (isPlainOnSurface) scheme.outline.copy(alpha = PLAIN_CARD_BORDER_ALPHA) else scheme.outline
    return BorderStroke(CARD_BORDER_WIDTH, color)
}

/**
 * The standard surface: a soft card with an outline-coloured border (3:1 or better against the card and
 * the page), so cards stay visible in sunlight and in dark mode. Pass [border] to replace the default edge.
 * A tappable card (with [onClick]) shrinks to 97% while it is pressed; a plain card does not move.
 */
@Composable
fun KCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surface,
    onClick: (() -> Unit)? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = container)
    val stroke = border ?: defaultCardBorder(container, isClickable = onClick != null)
    val inner: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Card(
            onClick = onClick,
            // Material's card with onClick does not say it is a button, so a screen reader would read a tappable card as plain text.
            modifier = modifier.fillMaxWidth().pressScale(interactionSource).semantics { role = Role.Button },
            shape = MaterialTheme.shapes.medium,
            colors = colors,
            border = stroke,
            interactionSource = interactionSource,
            content = inner,
        )
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = colors, border = stroke, content = inner)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp).asHeading(),
    )
}

/** The status as a small pill: shape, then a short word. */
@Composable
fun StatusPill(status: CheckStatus, lang: Language, modifier: Modifier = Modifier) {
    val p = statusPalette(status)
    Row(
        modifier = modifier
            .background(p.container, CircleShape)
            .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusGlyph(status, size = 22.dp)
        Text(Explainer.shortStatusLabel(status, lang), style = MaterialTheme.typography.labelMedium, color = p.onContainer)
    }
}

/**
 * The answer, first and biggest: a shape, the status word as the largest type on the screen, then (for a
 * change) what it is different from, and when it was checked. The word is never repeated in a sentence.
 *
 * A 2 dp edge in the status colour keeps the card visible in sunlight even on a pale container. The edge was 3 dp
 * and is now 2 dp; that does not change the contrast reasoning: the colour is the same, so the ratio against the
 * container and the page is the same, and only the line is thinner.
 *
 * The glyph plays its one-time reveal here, the signature moment of the screen; nothing else on the card moves.
 * The reveal only draws, so the whole card stays one announced heading from the first frame: a screen reader says
 * the word, the sentence and the detail together, once.
 */
@Composable
fun StatusHero(status: CheckStatus, lang: Language, detail: String?, modifier: Modifier = Modifier, reveal: Boolean = true) {
    val p = statusPalette(status)
    val isStacked = LocalDensity.current.fontScale >= HERO_STACK_FONT_SCALE
    KCard(
        modifier = modifier.mergedRow().asAnnouncedHeading(),
        container = p.container,
        border = BorderStroke(HERO_BORDER_WIDTH, p.content),
    ) {
        HeroWord(status, lang, p.onContainer, isStacked, reveal)
        Explainer.statusQualifier(status, lang)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = p.onContainer) }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = p.onContainer)
    }
}

/**
 * The glyph and the status word. Beside each other at normal text size; with large text the glyph sits
 * above the word so the word gets the full card width and is never broken mid-word.
 */
@Composable
private fun HeroWord(status: CheckStatus, lang: Language, textColor: Color, isStacked: Boolean, reveal: Boolean) {
    val word = Explainer.heroWord(status, lang)
    val style = MaterialTheme.typography.headlineLarge
    if (isStacked) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HERO_GAP_STACKED)) {
            StatusGlyph(status, size = HERO_GLYPH_SIZE_STACKED, reveal = reveal)
            Text(word, style = style, color = textColor)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HERO_GAP),
        ) {
            StatusGlyph(status, size = HERO_GLYPH_SIZE, reveal = reveal)
            Text(word, style = style, color = textColor, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * A small neutral tag for sample data: an outlined pill with one word, no status colour and no shape, so
 * it can never be mistaken for a result.
 */
@Composable
fun ExampleChip(lang: Language, modifier: Modifier = Modifier) {
    Text(
        Ui.t(lang, "EXAMPLE", "उदाहरण"),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .border(BorderStroke(EXAMPLE_CHIP_BORDER_WIDTH, MaterialTheme.colorScheme.outline), CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** A right-pointing chevron that says "this opens". Decorative: it carries no semantics, the card's own text names it. */
@Composable
fun Chevron(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.size(CHEVRON_SIZE)) {
        val path = Path().apply {
            moveTo(size.width * CHEVRON_LEFT, size.height * CHEVRON_TOP)
            lineTo(size.width * CHEVRON_RIGHT, size.height * CHEVRON_MIDDLE)
            lineTo(size.width * CHEVRON_LEFT, size.height * CHEVRON_BOTTOM)
        }
        drawPath(path, color, style = Stroke(width = CHEVRON_STROKE_WIDTH.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
