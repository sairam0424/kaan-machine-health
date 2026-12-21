package app.kaan.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kaan.domain.Language

/*
 * Kaan's look, "Ink and Signal": warm paper and ink for everything, colour only for status. High contrast for
 * sunlight (every text pair is at least 4.5:1 and every edge at least 3:1; app/src/test checks the numbers), type that
 * stays legible at large sizes, and a status that never relies on colour alone (see StatusGlyph). The palette is fixed,
 * not Android's dynamic colour, so the four status colours keep their meaning on every phone and wallpaper.
 *
 * Buttons and selected controls are ink, not a brand colour: there is no brand colour left to compete with the status.
 */

private fun Long.c(): Color = Color(this)

private fun scheme(set: PaletteSet, isDark: Boolean): ColorScheme {
    val n = set.neutral
    val bar = if (isDark) n.surface else n.dim
    // lightColorScheme only builds the holder; every colour the app uses is named below, so it serves both looks.
    return lightColorScheme(
        primary = n.ink.c(),
        onPrimary = n.paper.c(),
        primaryContainer = n.dim.c(),
        onPrimaryContainer = n.ink.c(),
        secondary = n.ink2.c(),
        onSecondary = n.paper.c(),
        secondaryContainer = n.dim.c(),
        onSecondaryContainer = n.ink.c(),
        tertiary = n.ink3.c(),
        onTertiary = n.paper.c(),
        background = n.paper.c(),
        onBackground = n.ink.c(),
        surface = n.surface.c(),
        onSurface = n.ink.c(),
        // No tint: a raised surface stays the same colour, a hairline does the separating.
        surfaceTint = Color.Transparent,
        surfaceVariant = n.dim.c(),
        onSurfaceVariant = n.ink2.c(),
        // Dialogs, menus and sheets read these: without them Material's default purple-grey shows through.
        surfaceContainerLowest = n.surface.c(),
        surfaceContainerLow = n.surface.c(),
        surfaceContainer = n.surface.c(),
        surfaceContainerHigh = n.surface.c(),
        surfaceContainerHighest = bar.c(),
        outline = n.outline.c(),
        outlineVariant = n.hairline.c(),
        error = set.changed.mark.c(),
        onError = set.changed.glyphMark.c(),
        // A failure of the app (no microphone, a file that cannot be read, storage full) is not a verdict on a machine, so it must not
        // wear the colour of "clearly different". It is a plain inset with ink text; its heading and place say what it is.
        errorContainer = n.dim.c(),
        onErrorContainer = n.ink.c(),
        surfaceBright = n.surface.c(),
        surfaceDim = n.paper.c(),
        scrim = Color.Black,
    )
}

/**
 * One status: [content] is the status colour (glyph fill, chart point), [container] the soft tint behind its word,
 * [onContainer] the text on that tint, [mark] the tick or exclamation drawn on the glyph, [line] the colour for a thin
 * line or a border, and [edge] a dark outline around the glyph (only the amber triangle has one).
 */
@Immutable
class StatusPalette(
    val content: Color,
    val container: Color,
    val onContainer: Color,
    val mark: Color,
    val line: Color = content,
    val edge: Color = Color.Transparent,
)

@Immutable
class KaanColors(
    val normal: StatusPalette,
    val watch: StatusPalette,
    val changed: StatusPalette,
    val lost: StatusPalette,
    /** The amber of the app icon; for small highlights only, never for text. */
    val accent: Color,
    /** Third-level text, and the edge of the "usual" band in a voice print. */
    val ink3: Color,
)

private fun status(s: StatusColors) = StatusPalette(
    content = s.mark.c(),
    container = s.tint.c(),
    onContainer = s.onTint.c(),
    mark = s.glyphMark.c(),
    line = s.line.c(),
    edge = s.edge?.c() ?: Color.Transparent,
)

private fun kaanColors(set: PaletteSet) = KaanColors(
    normal = status(set.normal),
    watch = status(set.watch),
    changed = status(set.changed),
    lost = status(set.lost),
    accent = set.accent.c(),
    ink3 = set.neutral.ink3.c(),
)

private val LightKaanColors = kaanColors(Palette.Light)
private val DarkKaanColors = kaanColors(Palette.Dark)
private val LightColors = scheme(Palette.Light, isDark = false)
private val DarkColors = scheme(Palette.Dark, isDark = true)

private val LocalKaanColors = staticCompositionLocalOf { LightKaanColors }

/** The language the screen is in, for the one place that needs it below the theme: setting English runs inside Hindi text. */
val LocalKaanLanguage = staticCompositionLocalOf { Language.EN }

/** Radii: 10 for things inside a card, 16 for cards and buttons. */
private val KaanShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Spacing and size tokens, so screens agree with each other. */
object Dimens {
    val screenPadding = 18.dp
    val gap = 12.dp
    val gapLarge = 20.dp

    /** Every tappable control is at least this tall: gloves and dirty hands need more than the 48 dp minimum. */
    val touch = 56.dp
    val primaryButton = 64.dp

    /** A card's edge, and the heavier edge of the card that needs a look. */
    val cardEdge = 1.5.dp
    val flaggedEdge = 2.dp
}

object KaanTheme {
    val colors: KaanColors
        @Composable @ReadOnlyComposable get() = LocalKaanColors.current

    /** The page colour of the chosen look, for the window behind the app (no white flash at launch). */
    fun windowColor(isDark: Boolean): Int = (if (isDark) Palette.Dark else Palette.Light).neutral.paper.toInt()
}

/**
 * Light is the first look; dark is the owner's choice, or follows the phone (see ThemeChoice). The text scale follows
 * [language]: the face and the sizes differ between English and Hindi.
 */
@Composable
fun KaanTheme(darkTheme: Boolean = false, language: Language = Language.EN, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalKaanColors provides if (darkTheme) DarkKaanColors else LightKaanColors,
        LocalKaanLanguage provides language,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = kaanTypography(language),
            shapes = KaanShapes,
            content = content,
        )
    }
}
