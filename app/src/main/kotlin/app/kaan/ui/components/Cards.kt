package app.kaan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.KaanTheme
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.StatusPalette
import app.kaan.ui.voice.VoicePrint
import app.kaan.ui.voice.VoiceShape
import app.kaan.ui.theme.statusPalette

private val CARD_BORDER_WIDTH = Dimens.cardEdge

/**
 * A plain card on the default surface uses the outline colour at this strength: 3.4:1 or better against
 * both the card and the page, in light and dark (checked with the contrast script).
 */
private const val PLAIN_CARD_BORDER_ALPHA = 0.8f

private val HERO_GLYPH_SIZE = 68.dp
private val HERO_BORDER_WIDTH = Dimens.flaggedEdge
private val HERO_PRINT_HEIGHT = 72.dp
private val HERO_PRINT_EDGE = 1.5.dp
private val LEGEND_SWATCH_WIDTH = 20.dp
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

/**
 * The answer, first and biggest: a shape, the status word as the largest type on the screen, then (for a
 * change) what it is different from, the machine's voice print with the latest check over its usual band, and when
 * it was checked. The word is never repeated in a sentence.
 *
 * A 2 dp edge in the status colour keeps the card visible in sunlight even on a pale container. The edge uses the
 * status's line colour, which for the amber is a darker amber so the edge itself passes 3:1 on the page.
 *
 * The glyph plays its one-time reveal here, the signature moment of the screen; nothing else on the card moves
 * except the voice print's line drawing in beside it. The reveal only draws, so the whole card stays one announced
 * heading from the first frame: a screen reader says the word, the sentence and the detail together, once. The voice
 * print and its labels are drawing only: the evidence line says in words what they show.
 */
@Composable
fun StatusHero(
    status: CheckStatus,
    lang: Language,
    detail: String?,
    modifier: Modifier = Modifier,
    reveal: Boolean = true,
    voice: VoiceShape? = null,
) {
    val p = statusPalette(status)
    val isStacked = LocalDensity.current.fontScale >= HERO_STACK_FONT_SCALE
    KCard(
        modifier = modifier.mergedRow().asAnnouncedHeading(),
        container = p.container,
        border = BorderStroke(HERO_BORDER_WIDTH, p.line),
    ) {
        HeroWord(status, lang, p.onContainer, isStacked, reveal)
        Explainer.statusQualifier(status, lang)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = p.onContainer) }
        // "No machine signal" has nothing to compare: an empty frame and a key for a band and a line that are not there would only confuse.
        if (voice != null && status != CheckStatus.SIGNAL_LOST) HeroPrint(voice, status, lang, p, animate = reveal)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = p.onContainer)
    }
}

/** The voice print in a small card of its own, the two sensors named under it, and a key to the band and the line. */
@Composable
private fun HeroPrint(voice: VoiceShape, status: CheckStatus, lang: Language, p: StatusPalette, animate: Boolean) {
    Column(Modifier.clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        VoicePrint(
            voice, status,
            Modifier
                .fillMaxWidth()
                .height(HERO_PRINT_HEIGHT)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surface)
                .border(HERO_PRINT_EDGE, p.onContainer, MaterialTheme.shapes.small),
            animate = animate,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Ui.t(lang, "Vibration", "कंपन"), style = MaterialTheme.typography.bodySmall, color = p.onContainer)
            Text(Ui.t(lang, "Sound", "आवाज़"), style = MaterialTheme.typography.bodySmall, color = p.onContainer)
        }
        PrintKey(lang, p, status)
    }
}

/** "usual" with its hatched swatch and "latest check" with its line, drawn in the same colours as the print. */
@Composable
internal fun PrintKey(lang: Language, p: StatusPalette, status: CheckStatus) {
    val hatch = MaterialTheme.colorScheme.outlineVariant
    // The key shows the line as the print draws it: a normal check is ink, a change is in its status colour.
    val lineColor = if (status == CheckStatus.NORMAL) MaterialTheme.colorScheme.onSurface else p.line
    val edge = KaanTheme.colors.ink3
    // Wraps: at large text the three items do not fit one line, and a Row squeezed the last one to nothing.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        KeyItem(Ui.t(lang, "usual", "सामान्य"), p.onContainer) {
            Canvas(Modifier.size(LEGEND_SWATCH_WIDTH, 10.dp)) {
                clipRect {
                    var x = -size.height
                    while (x < size.width) {
                        drawLine(hatch, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 1.5.dp.toPx())
                        x += 4.dp.toPx()
                    }
                }
                drawRect(edge, style = Stroke(1.5.dp.toPx()))
            }
        }
        KeyItem(Ui.t(lang, "latest check", "सबसे नई जाँच"), p.onContainer) {
            Canvas(Modifier.size(LEGEND_SWATCH_WIDTH, 10.dp)) {
                drawLine(lineColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        // The filled gap is the change itself: say so in the key (a normal check has none).
        if (status != CheckStatus.NORMAL) {
            KeyItem(Ui.t(lang, "where it differs", "जहाँ अलग है"), p.onContainer) {
                Canvas(Modifier.size(LEGEND_SWATCH_WIDTH, 10.dp)) {
                    drawRect(p.content.copy(alpha = 0.75f))
                }
            }
        }
    }
}

@Composable
private fun KeyItem(label: String, color: Color, swatch: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        swatch()
        Text(label, style = MaterialTheme.typography.bodySmall, color = color)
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
