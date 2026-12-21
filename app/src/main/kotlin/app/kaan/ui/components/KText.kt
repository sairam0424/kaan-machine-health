package app.kaan.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import app.kaan.domain.Language
import app.kaan.ui.theme.KaanFonts
import app.kaan.ui.theme.LocalKaanLanguage
import androidx.compose.material3.Text as MaterialText

/*
 * The app's one Text. It is Material's Text, with a single difference: in Hindi, a run of English letters inside Hindi
 * text (the name "Kaan", a machine called "Borewell pump", a unit like "dB") is set in the Latin face. The Devanagari face
 * has no Latin letters, so without this the phone would draw them in its own font, thinner and at another weight, next to
 * the bold Hindi around them.
 */

/** English letters, with the spaces, apostrophes and hyphens that join them into one name. */
private val LATIN_RUN = Regex("[A-Za-z]+(?:[ '’\\-][A-Za-z]+)*")

private fun hasDevanagari(text: String) = text.any { it in '\u0900'..'\u097F' }

/** [text] with every English run set in the Latin face, or null when there is nothing to fix (no mix of scripts). */
internal fun withLatinRuns(text: String): AnnotatedString? {
    if (!hasDevanagari(text)) return null
    val runs = LATIN_RUN.findAll(text).toList()
    if (runs.isEmpty()) return null
    return buildAnnotatedString {
        append(text)
        runs.forEach { addStyle(SpanStyle(fontFamily = KaanFonts.latin), it.range.first, it.range.last + 1) }
    }
}

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
) {
    val mixed = if (LocalKaanLanguage.current == Language.HI) remember(text) { withLatinRuns(text) } else null
    if (mixed == null) {
        MaterialText(
            text = text, modifier = modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, fontFamily = fontFamily,
            textDecoration = textDecoration, textAlign = textAlign, overflow = overflow, softWrap = softWrap, maxLines = maxLines, style = style,
        )
    } else {
        MaterialText(
            text = mixed, modifier = modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, fontFamily = fontFamily,
            textDecoration = textDecoration, textAlign = textAlign, overflow = overflow, softWrap = softWrap, maxLines = maxLines, style = style,
        )
    }
}
