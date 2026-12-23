package app.kaan.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import app.kaan.R
import app.kaan.domain.Language

/*
 * Type for hands-busy, sunlit use.
 *
 * English is set in Atkinson Hyperlegible Next, a face drawn so that look-alike letters (I, l, 1, O, 0) cannot be
 * confused, with fixed-width digits ("tnum") so a counter or a time does not jiggle. Hindi is set in Noto Sans
 * Devanagari, whose digits are also fixed-width and un-slashed, so a number reads the same in both languages.
 * Both are variable fonts, so three weights cost one file each. Both are under the SIL Open Font Licence 1.1.
 *
 * Only three weights exist: 800 for names and answers, 700 for instructions and labels, 400 for reading text.
 * English lines are tighter than the old 1.5x; Hindi keeps 1.5x or more because its marks rise above and hang below
 * the line, and Hindi sizes are one or two steps larger because Devanagari reads smaller than Latin at the same size.
 */

private const val TABULAR_FIGURES = "tnum"

private val WEIGHT_BODY = FontWeight(400)
private val WEIGHT_LABEL = FontWeight(700)
private val WEIGHT_ANSWER = FontWeight(800)

private fun variable(resId: Int, weight: FontWeight): Font =
    Font(resId, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val Atkinson = FontFamily(
    variable(R.font.atkinson_hyperlegible_next, WEIGHT_BODY),
    variable(R.font.atkinson_hyperlegible_next, WEIGHT_LABEL),
    variable(R.font.atkinson_hyperlegible_next, WEIGHT_ANSWER),
)

private val NotoDevanagari = FontFamily(
    variable(R.font.noto_sans_devanagari, WEIGHT_BODY),
    variable(R.font.noto_sans_devanagari, WEIGHT_LABEL),
    variable(R.font.noto_sans_devanagari, WEIGHT_ANSWER),
)

/** The two faces by name, for the few places that must pick one whatever the language (the language switch, English runs inside Hindi). */
object KaanFonts {
    val latin: FontFamily get() = Atkinson
    val devanagari: FontFamily get() = NotoDevanagari
}

/** Keeps the full line height on the first and last line, so a Devanagari mark above or below the line is not cut. */
private val DevanagariLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** One step of the ladder: the English size and line, then the Hindi size and line. */
private class Step(val enSize: Int, val enLine: Int, val hiSize: Int, val hiLine: Int, val weight: FontWeight)

private val Ladder = mapOf(
    // The countdown and the recording dial's seconds.
    "display" to Step(60, 64, 60, 76, WEIGHT_ANSWER),
    // The state word in the hero card, and the wordmark.
    "headlineLarge" to Step(28, 32, 30, 45, WEIGHT_ANSWER),
    // Machine name heading, empty-home headline.
    "headlineMedium" to Step(20, 24, 21, 32, WEIGHT_ANSWER),
    // Instruction lines ("Recording. Hold steady."), dialog titles.
    "headlineSmall" to Step(18, 24, 18, 29, WEIGHT_LABEL),
    // Names on a card, card titles.
    "titleLarge" to Step(20, 24, 21, 32, WEIGHT_ANSWER),
    // State words, labels, section labels.
    "titleMedium" to Step(16, 24, 16, 26, WEIGHT_LABEL),
    "titleSmall" to Step(16, 24, 16, 26, WEIGHT_LABEL),
    // Reading text.
    "bodyLarge" to Step(16, 24, 16, 26, WEIGHT_BODY),
    "bodyMedium" to Step(16, 24, 16, 26, WEIGHT_BODY),
    // Meta: when, where, how many.
    "bodySmall" to Step(14, 21, 16, 26, WEIGHT_BODY),
    // Buttons.
    "labelLarge" to Step(18, 24, 18, 29, WEIGHT_LABEL),
    "labelMedium" to Step(14, 21, 16, 26, WEIGHT_LABEL),
    // Chart labels.
    "labelSmall" to Step(14, 18, 15, 24, WEIGHT_BODY),
)

private fun styleOf(name: String, language: Language, family: FontFamily): TextStyle {
    val step = Ladder.getValue(name)
    val isHindi = language == Language.HI
    return TextStyle(
        fontFamily = family,
        fontSize = (if (isHindi) step.hiSize else step.enSize).sp,
        lineHeight = (if (isHindi) step.hiLine else step.enLine).sp,
        fontWeight = step.weight,
        fontFeatureSettings = TABULAR_FIGURES,
        lineHeightStyle = DevanagariLineHeight,
    )
}

/** The whole text scale in [language]. */
fun kaanTypography(language: Language): Typography {
    val family = if (language == Language.HI) NotoDevanagari else Atkinson
    fun s(name: String) = styleOf(name, language, family)
    return Typography(
        displayLarge = s("display"),
        headlineLarge = s("headlineLarge"),
        headlineMedium = s("headlineMedium"),
        headlineSmall = s("headlineSmall"),
        titleLarge = s("titleLarge"),
        titleMedium = s("titleMedium"),
        titleSmall = s("titleSmall"),
        bodyLarge = s("bodyLarge"),
        bodyMedium = s("bodyMedium"),
        bodySmall = s("bodySmall"),
        labelLarge = s("labelLarge"),
        labelMedium = s("labelMedium"),
        labelSmall = s("labelSmall"),
    )
}

/**
 * The same style set in the Latin face when [text] has letters but none from Devanagari. In Hindi mode the whole scale uses
 * the Devanagari face, which has no Latin letters, so a machine name typed in English (or the wordmark "Kaan") would fall back
 * to the phone's own font at the wrong weight. Mixed text keeps the Devanagari face, which carries its digits and punctuation.
 */
fun TextStyle.forScript(text: String): TextStyle {
    val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
    val hasLatin = text.any { it.isLetter() && it.code < 0x250 }
    return if (hasLatin && !hasDevanagari) copy(fontFamily = Atkinson) else this
}
