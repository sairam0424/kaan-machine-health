package app.kaan.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Kaan's look: a workshop tool, not a lifestyle app. High contrast for sunlight (every text and
 * status colour pair is at least 4.5:1, checked), large type with generous line height because
 * Devanagari needs more vertical room than Latin, and status that never relies on colour alone
 * (see StatusGlyph). Brand colour is fixed, not Android's dynamic colour, so the status colours
 * keep their meaning on every phone and wallpaper.
 */

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF0B5A55),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFEDE8),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF8F5700),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F9F8),
    onBackground = Color(0xFF11201E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF11201E),
    surfaceTint = Color(0xFF0B5A55),
    // Dialogs, menus and sheets read these: without them Material's default purple-grey shows through.
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F8F7),
    surfaceContainer = Color(0xFFECF3F2),
    surfaceContainerHigh = Color(0xFFE6EFED),
    surfaceContainerHighest = Color(0xFFDFE9E7),
    surfaceVariant = Color(0xFFE3EBE9),
    onSurfaceVariant = Color(0xFF41524F),
    outline = Color(0xFF5B6B68),
    outlineVariant = Color(0xFFC3D0CD),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF5C0A06),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF7AD6CB),
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF00504A),
    onPrimaryContainer = Color(0xFFCFEDE8),
    secondary = Color(0xFFFFC857),
    onSecondary = Color(0xFF2B1B00),
    background = Color(0xFF0E1514),
    onBackground = Color(0xFFE1EAE8),
    surface = Color(0xFF16201E),
    onSurface = Color(0xFFE1EAE8),
    surfaceTint = Color(0xFF7AD6CB),
    surfaceContainerLowest = Color(0xFF0A100F),
    surfaceContainerLow = Color(0xFF121A19),
    surfaceContainer = Color(0xFF18221F),
    surfaceContainerHigh = Color(0xFF1F2B29),
    surfaceContainerHighest = Color(0xFF283533),
    surfaceVariant = Color(0xFF263230),
    onSurfaceVariant = Color(0xFFB4C4C1),
    outline = Color(0xFF8A9B98),
    outlineVariant = Color(0xFF3A4947),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF3B0B08),
    errorContainer = Color(0xFF5E1712),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** One status: the strong colour (glyphs, chart points), a soft container, text on that container, and the mark drawn on the glyph. */
@Immutable
class StatusPalette(
    val content: Color,
    val container: Color,
    val onContainer: Color,
    val mark: Color,
)

@Immutable
class KaanColors(
    val normal: StatusPalette,
    val watch: StatusPalette,
    val changed: StatusPalette,
    val lost: StatusPalette,
    /** The amber of the app icon; for small highlights only, never for text. */
    val accent: Color,
)

private val LightKaanColors = KaanColors(
    normal = StatusPalette(Color(0xFF1B6E36), Color(0xFFD9F2E0), Color(0xFF0B3A1B), Color(0xFFFFFFFF)),
    watch = StatusPalette(Color(0xFF8F5700), Color(0xFFFFE8BF), Color(0xFF4A2D00), Color(0xFFFFFFFF)),
    changed = StatusPalette(Color(0xFFB3261E), Color(0xFFFFDAD6), Color(0xFF5C0A06), Color(0xFFFFFFFF)),
    lost = StatusPalette(Color(0xFF4A5A66), Color(0xFFE0E8EE), Color(0xFF1B2830), Color(0xFFFFFFFF)),
    accent = Color(0xFFFFB300),
)

private val DarkKaanColors = KaanColors(
    normal = StatusPalette(Color(0xFF7FD99A), Color(0xFF123D22), Color(0xFFC9F2D4), Color(0xFF08210F)),
    watch = StatusPalette(Color(0xFFFFC857), Color(0xFF4A3300), Color(0xFFFFE5A8), Color(0xFF2B1B00)),
    changed = StatusPalette(Color(0xFFFFB4AB), Color(0xFF5E1712), Color(0xFFFFDAD6), Color(0xFF3B0B08)),
    lost = StatusPalette(Color(0xFFB7C9D6), Color(0xFF2A3640), Color(0xFFDDE7EE), Color(0xFF101A21)),
    accent = Color(0xFFFFC857),
)

private val LocalKaanColors = staticCompositionLocalOf { LightKaanColors }

/**
 * Keeps the full line height on the first and last line instead of trimming it, so the marks that rise
 * above the headline and hang below the baseline in Devanagari are not cut.
 */
private val DevanagariLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * OpenType tabular figures: every digit gets the same width, so a counter, timer or percentage that changes does
 * not shift the text around it. A font without the feature, and every non-digit, ignores it.
 */
private const val TABULAR_FIGURES = "tnum"

/**
 * Type scale sized for hands-busy, sunlit use. Every headline, title and label line height is at least
 * 1.5x its font size because Devanagari headroom and conjuncts need it, so none of them is tightened. The
 * display style is digits only (the countdown), so it keeps a tighter line. The styles that can carry a
 * changing number (display, headline medium and small, title large and medium, body large and medium)
 * use tabular figures.
 */
private val KaanTypography = Typography(
    displayLarge = TextStyle(fontSize = 88.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = TABULAR_FIGURES),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, lineHeightStyle = DevanagariLineHeight),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = DevanagariLineHeight, fontFeatureSettings = TABULAR_FIGURES),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = DevanagariLineHeight, fontFeatureSettings = TABULAR_FIGURES),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 33.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = DevanagariLineHeight, fontFeatureSettings = TABULAR_FIGURES),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = DevanagariLineHeight, fontFeatureSettings = TABULAR_FIGURES),
    titleSmall = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = DevanagariLineHeight),
    bodyLarge = TextStyle(fontSize = 18.sp, lineHeight = 28.sp, fontFeatureSettings = TABULAR_FIGURES),
    bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 25.sp, fontFeatureSettings = TABULAR_FIGURES),
    bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontSize = 18.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = DevanagariLineHeight),
    labelMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, lineHeightStyle = DevanagariLineHeight),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
)

private val KaanShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Spacing and size tokens, so screens agree with each other. */
object Dimens {
    val screenPadding = 20.dp
    val gap = 12.dp
    val gapLarge = 20.dp

    /** Every tappable control is at least this tall: gloves and dirty hands need more than the 48 dp minimum. */
    val touch = 56.dp
    val primaryButton = 64.dp
}

object KaanTheme {
    val colors: KaanColors
        @Composable @ReadOnlyComposable get() = LocalKaanColors.current
}

@Composable
fun KaanTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalKaanColors provides if (darkTheme) DarkKaanColors else LightKaanColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = KaanTypography,
            shapes = KaanShapes,
            content = content,
        )
    }
}
