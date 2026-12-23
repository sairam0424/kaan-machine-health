package app.kaan.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kaan.domain.Language
import app.kaan.ui.Ui
import app.kaan.ui.asHeading
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.motionSpec
import app.kaan.ui.paneTitled
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.KaanFonts
import app.kaan.ui.theme.forScript

/**
 * At this text scale or above the language switch moves to its own row so the title gets the full width.
 * 1.3 is the largest setting on Android 11, so the test is ">=", not ">".
 */
private const val LARGE_TEXT_SCALE = 1.3f

/** True when the user's text size is large (1.3x or more): the screens that cannot fit rearrange themselves. */
@Composable
internal fun isLargeText(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE

/** Screens narrower than this (dp) also get the language switch on its own row: a 360 dp phone cannot fit both. */
private const val NARROW_SCREEN_WIDTH_DP = 380

/** With large text the pinned bottom bar takes at most this share of the screen height before it scrolls. */
private const val BOTTOM_BAR_MAX_HEIGHT_FRACTION = 0.45f
private const val TITLE_MAX_LINES = 2
private const val TITLE_MAX_LINES_LARGE_TEXT = 3
private val TOP_BAR_MIN_HEIGHT = 72.dp
private val TOP_BAR_MIN_HEIGHT_PLAIN = 56.dp

/** The hairline above the pinned bar, and the ring of the chosen language segment. */
private val BAR_EDGE = 1.5.dp
private val LANGUAGE_RING = 2.5.dp

/** How tall the fade is where the scrolling body meets the pinned bar. */
private val BODY_FADE_HEIGHT = 14.dp

/** Fades the bottom [height] of this layer to transparent, so scrolled content melts into the bar instead of being cut. */
private fun Modifier.fadeBottomEdge(height: androidx.compose.ui.unit.Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = height.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = size.height - fade,
                endY = size.height,
            ),
            topLeft = Offset(0f, size.height - fade),
            size = androidx.compose.ui.geometry.Size(size.width, fade),
            blendMode = BlendMode.DstIn,
        )
    }

/** One entry of the overflow menu. */
class MenuAction(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

/**
 * The frame every screen shares: a top bar (back, title, language switch, optional menu), a body
 * that scrolls, and an optional bar pinned to the bottom for the one action that matters, so the
 * main button is always under the thumb and never scrolls away.
 *
 * The title also names the screen for a screen reader (paneTitle) and is its one heading.
 * [backLabel] defaults to a localised "Back" when the caller passes nothing.
 * [scrollKey]: when it changes (for example the page number of a stepper that reuses one frame) the body
 * starts again at the top. Callers that pass nothing keep one scroll state for the life of the frame.
 *
 * With large text the pinned bottom bar is capped and scrolls on its own, so the first child (the primary
 * action) stays in view and the answer above it keeps room. At normal text sizes nothing changes.
 */
@Composable
fun ScreenFrame(
    title: String,
    lang: Language,
    onToggleLanguage: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String? = null,
    menu: List<MenuAction> = emptyList(),
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    scrollKey: Any? = null,
    isWordmark: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bodyScroll = key(scrollKey) { rememberScrollState() }
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .paneTitled(title),
    ) {
        TopBar(
            title = title,
            lang = lang,
            onToggleLanguage = onToggleLanguage,
            onBack = onBack,
            backLabel = backLabel ?: Ui.t(lang, "Back", "वापस"),
            menu = menu,
            isWordmark = isWordmark,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // Under a pinned bar the list fades out over its last few dp instead of ending in a hard cut.
                .then(if (bottomBar != null) Modifier.fadeBottomEdge(BODY_FADE_HEIGHT) else Modifier)
                .verticalScroll(bodyScroll)
                .padding(start = Dimens.screenPadding, end = Dimens.screenPadding, top = 8.dp, bottom = if (bottomBar != null) BODY_FADE_HEIGHT + 8.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
            content = content,
        )
        if (bottomBar != null) PinnedBottomBar(bottomBar)
    }
}

/**
 * The bar pinned under the body. At normal text it is as tall as its children. With large text it is capped
 * at [BOTTOM_BAR_MAX_HEIGHT_FRACTION] of the screen height and scrolls inside that cap, with the first
 * child (the primary button) at the top of it, so it never takes the whole screen.
 */
@Composable
private fun PinnedBottomBar(content: @Composable ColumnScope.() -> Unit) {
    val isLargeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val barScroll = rememberScrollState()
    val maxBarHeight = (LocalConfiguration.current.screenHeightDp * BOTTOM_BAR_MAX_HEIGHT_FRACTION).dp
    val sizeModifier = if (isLargeText) Modifier.heightIn(max = maxBarHeight).verticalScroll(barScroll) else Modifier
    // Flat: a hairline above it separates it from the page, with no shadow and no tint (nothing floats).
    val hairline = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = sizeModifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind { drawLine(hairline, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = BAR_EDGE.toPx()) }
            .padding(start = Dimens.screenPadding, end = Dimens.screenPadding, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * Title row, plus the language switch on a row of its own right under it when text is scaled up or the
 * screen is narrow (under [NARROW_SCREEN_WIDTH_DP]), so the title keeps the full width.
 */
@Composable
private fun TopBar(
    title: String,
    lang: Language,
    onToggleLanguage: (() -> Unit)?,
    onBack: (() -> Unit)?,
    backLabel: String,
    menu: List<MenuAction>,
    isWordmark: Boolean,
) {
    val isLargeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val isNarrow = LocalConfiguration.current.screenWidthDp < NARROW_SCREEN_WIDTH_DP
    val isToggleStacked = isLargeText || isNarrow
    Column(Modifier.fillMaxWidth()) {
        TitleRow(
            title = title,
            lang = lang,
            inlineToggle = if (isToggleStacked) null else onToggleLanguage,
            onBack = onBack,
            backLabel = backLabel,
            menu = menu,
            isLargeText = isLargeText,
            isWordmark = isWordmark,
        )
        if (isToggleStacked && onToggleLanguage != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = Dimens.screenPadding, bottom = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) { LanguageToggle(lang, onToggleLanguage) }
        }
    }
}

@Composable
private fun TitleRow(
    title: String,
    lang: Language,
    inlineToggle: (() -> Unit)?,
    onBack: (() -> Unit)?,
    backLabel: String,
    menu: List<MenuAction>,
    isLargeText: Boolean,
    isWordmark: Boolean,
) {
    // A bar with nothing to press (the check screen) is shorter, so the screen under it has more room.
    val hasControls = onBack != null || inlineToggle != null || menu.isNotEmpty()
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = if (hasControls) TOP_BAR_MIN_HEIGHT else TOP_BAR_MIN_HEIGHT_PLAIN).padding(start = 8.dp, end = Dimens.screenPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconTarget(onClick = onBack, description = backLabel, isOutlined = true) { BackArrow() }
        } else {
            Box(Modifier.width(12.dp))
        }
        Text(
            title,
            // The wordmark is the one 28 sp line; every other screen's title is a 20 sp name.
            style = (if (isWordmark) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium).forScript(title),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = if (isLargeText) TITLE_MAX_LINES_LARGE_TEXT else TITLE_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            // A little more air after the back button, so the title does not crowd its outline.
            modifier = Modifier.weight(1f).padding(start = if (onBack != null) 12.dp else 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp).asHeading(),
        )
        if (inlineToggle != null) LanguageToggle(lang, inlineToggle)
        if (menu.isNotEmpty()) OverflowMenu(menu, lang)
    }
}

/** A round touch target of Dimens.touch for an icon drawn inside it; [description] is its one spoken name. */
@Composable
fun IconTarget(onClick: () -> Unit, description: String, isOutlined: Boolean = false, content: @Composable () -> Unit) {
    val edge = if (isOutlined) Modifier.border(Dimens.cardEdge, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small) else Modifier
    Box(
        modifier = Modifier
            .size(Dimens.touch)
            .then(edge)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun BackArrow() {
    val color = MaterialTheme.colorScheme.onBackground
    Canvas(Modifier.size(24.dp)) {
        val s = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.62f, size.height * 0.16f)
            lineTo(size.width * 0.28f, size.height * 0.5f)
            lineTo(size.width * 0.62f, size.height * 0.84f)
        }
        drawPath(path, color, style = s)
        drawLine(color, Offset(size.width * 0.3f, size.height * 0.5f), Offset(size.width * 0.9f, size.height * 0.5f), strokeWidth = s.width, cap = StrokeCap.Round)
    }
}

/** One side of the language switch: what is drawn, and the longer name a screen reader says (it starts with the drawn text). */
private class LanguageOption(val value: Language, val label: String, val spokenName: String)

private val LANGUAGE_OPTIONS = listOf(
    LanguageOption(Language.EN, "EN", "English"),
    LanguageOption(Language.HI, "हिन्दी", "हिन्दी Hindi"),
)

/**
 * English and Hindi side by side, both always visible, so nobody has to find a hidden setting. The selected pill
 * is drawn once behind both halves and slides to the other half when the language changes.
 */
@Composable
fun LanguageToggle(lang: Language, onToggle: () -> Unit) {
    val groupName = Ui.t(lang, "Language", "भाषा")
    val selectedIndex = LANGUAGE_OPTIONS.indexOfFirst { it.value == lang }.coerceAtLeast(0)
    // 0f with the first half selected, 1f with the second. Read only while drawing, so the slide recomposes nothing.
    val slide = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = motionSpec(Motion.ENTER_MS, Motion.Settle),
        label = "languagePill",
    )
    var halves by remember { mutableStateOf(List(LANGUAGE_OPTIONS.size) { Rect.Zero }) }
    val pillFill = MaterialTheme.colorScheme.surfaceVariant
    val pillRing = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .border(Dimens.cardEdge, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(2.dp)
            .selectableGroup()
            .semantics { contentDescription = groupName }
            .drawBehind { drawLanguagePill(halves, slide.value, pillFill, pillRing) },
    ) {
        LANGUAGE_OPTIONS.forEachIndexed { index, option ->
            LanguageHalf(
                option = option,
                selected = index == selectedIndex,
                onMeasured = { bounds ->
                    if (halves[index] != bounds) halves = halves.mapIndexed { i, old -> if (i == index) bounds else old }
                },
                onSelect = onToggle,
            )
        }
    }
}

/** Draws the pill between the two measured halves; [position] is 0f on the first half and 1f on the second. */
private fun DrawScope.drawLanguagePill(halves: List<Rect>, position: Float, fill: Color, ring: Color) {
    val from = position.toInt().coerceIn(0, halves.lastIndex)
    val to = (from + 1).coerceAtMost(halves.lastIndex)
    val pill = lerp(halves[from], halves[to], (position - from).coerceIn(0f, 1f))
    if (pill.isEmpty) return
    val radius = CornerRadius(pill.height / 2f)
    drawRoundRect(fill, topLeft = pill.topLeft, size = pill.size, cornerRadius = radius)
    // The chosen half is an outlined segment, not a second black mass: it reads in grey and in sunlight.
    val ringWidth = LANGUAGE_RING.toPx()
    drawRoundRect(
        ring,
        topLeft = Offset(pill.left + ringWidth / 2f, pill.top + ringWidth / 2f),
        size = androidx.compose.ui.geometry.Size(pill.width - ringWidth, pill.height - ringWidth),
        cornerRadius = CornerRadius(pill.height / 2f - ringWidth / 2f),
        style = Stroke(ringWidth),
    )
}

/** One half of the switch. Both labels are ink: the outlined segment, not the colour, says which is chosen. */
@Composable
private fun LanguageHalf(
    option: LanguageOption,
    selected: Boolean,
    onMeasured: (Rect) -> Unit,
    onSelect: () -> Unit,
) {
    Box(
        modifier = Modifier
            .onGloballyPositioned { onMeasured(it.boundsInParent()) }
            .heightIn(min = Dimens.touch)
            .widthIn(min = Dimens.touch)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = { if (!selected) onSelect() })
            .semantics { contentDescription = option.spokenName }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Each label is set in its own language's face whatever the screen is in: "EN" would otherwise fall back to the
        // phone's font in Hindi mode, and "हिन्दी" in English mode.
        val face = if (option.value == Language.HI) KaanFonts.devanagari else KaanFonts.latin
        Text(option.label, style = MaterialTheme.typography.labelMedium.copy(fontFamily = face), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun OverflowMenu(items: List<MenuAction>, lang: Language) {
    var open by remember { mutableStateOf(false) }
    val dot = MaterialTheme.colorScheme.onBackground
    Box {
        IconTarget(onClick = { open = true }, description = Ui.t(lang, "More options", "और विकल्प")) {
            Canvas(Modifier.size(24.dp)) {
                for (i in 0..2) drawCircle(dot, radius = 2.4.dp.toPx(), center = Offset(size.width / 2, size.height * (0.2f + 0.3f * i)))
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(Dimens.cardEdge, MaterialTheme.colorScheme.outlineVariant),
        ) {
            for (item in items) {
                DropdownMenuItem(
                    modifier = Modifier.heightIn(min = Dimens.touch),
                    text = {
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (item.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    onClick = { open = false; item.onClick() },
                )
            }
        }
    }
}
