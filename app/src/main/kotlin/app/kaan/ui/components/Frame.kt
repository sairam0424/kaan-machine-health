package app.kaan.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kaan.domain.Language
import app.kaan.ui.Ui
import app.kaan.ui.theme.Dimens

/** One entry of the overflow menu. */
class MenuAction(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

/**
 * The frame every screen shares: a top bar (back, title, language switch, optional menu), a body
 * that scrolls, and an optional bar pinned to the bottom for the one action that matters, so the
 * main button is always under the thumb and never scrolls away.
 */
@Composable
fun ScreenFrame(
    title: String,
    lang: Language,
    onToggleLanguage: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    menu: List<MenuAction> = emptyList(),
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The pane title is what a screen reader announces when one screen replaces another inside this one Activity.
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).semantics { paneTitle = title }) {
        TopBar(title, lang, onToggleLanguage, onBack, backLabel, menu)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.screenPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
            content = content,
        )
        if (bottomBar != null) {
            Surface(tonalElevation = 3.dp, shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screenPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = bottomBar,
                )
            }
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    lang: Language,
    onToggleLanguage: (() -> Unit)?,
    onBack: (() -> Unit)?,
    backLabel: String,
    menu: List<MenuAction>,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 8.dp, end = Dimens.screenPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconTarget(onClick = onBack, description = backLabel) { BackArrow() }
        } else {
            Box(Modifier.width(12.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() },
        )
        if (onToggleLanguage != null) LanguageToggle(lang, onToggleLanguage)
        if (menu.isNotEmpty()) OverflowMenu(menu, lang)
    }
}

/** A round touch target of Dimens.touch for an icon drawn inside it. */
@Composable
fun IconTarget(onClick: () -> Unit, description: String, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(Dimens.touch)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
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

/**
 * Runs [content] with the system font scale limited to [max]. For text that sits inside something of a fixed size, such
 * as the number and label inside the progress ring: at 200% they spill over the ring. The same facts are also spoken
 * (the ring has its own description), and the text around the ring still follows the system size.
 */
@Composable
fun CappedFontScale(max: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(max)), content = content)
}

/** The switch stops growing at this system font scale: at 200% it would push the screen title out of the bar. */
private const val MAX_TOGGLE_FONT_SCALE = 1.3f

/** English and Hindi side by side, both always visible, so nobody has to find a hidden setting. */
@Composable
fun LanguageToggle(lang: Language, onToggle: () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_TOGGLE_FONT_SCALE))) {
        val shape = CircleShape
        Row(
            modifier = Modifier
                .border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                .padding(2.dp)
                .selectableGroup(),
        ) {
            for ((value, label, spoken) in listOf(Triple(Language.EN, "EN", "English"), Triple(Language.HI, "हिन्दी", "हिन्दी"))) {
                val selected = lang == value
                Box(
                    modifier = Modifier
                        .heightIn(min = TOGGLE_TARGET)
                        .background(if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, shape)
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { if (!selected) onToggle() })
                        .semantics { contentDescription = spoken }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Android's accessibility minimum for a touch target. */
private val TOGGLE_TARGET = 48.dp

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
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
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
