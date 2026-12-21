package app.kaan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import app.kaan.ui.motion.pressScale
import app.kaan.ui.theme.Dimens

/*
 * Each button owns one interaction source and hands it to both the Material button and pressScale, so the press
 * the finger makes is the press that scales the button. The colours come from the theme: the primary button is ink
 * on paper (never a brand colour, so nothing competes with the status colours), the secondary one is an ink outline,
 * and the quiet one is underlined ink so it still reads as an action in grey and in sunlight.
 */

/** The one action a screen wants: full width, 64 dp tall, readable at arm's length with a gloved thumb. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = Dimens.primaryButton).pressScale(interactionSource),
        shape = MaterialTheme.shapes.large,
        interactionSource = interactionSource,
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = Dimens.touch).pressScale(interactionSource),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(Dimens.flaggedEdge, MaterialTheme.colorScheme.primary),
        interactionSource = interactionSource,
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** A quiet action such as "Learn normal again". Destructive ones are red, and always carry a text label. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, destructive: Boolean = false) {
    val interactionSource = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = Dimens.touch).pressScale(interactionSource),
        colors = if (destructive) {
            ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        } else {
            ButtonDefaults.textButtonColors()
        },
        interactionSource = interactionSource,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textDecoration = TextDecoration.Underline) }
}
