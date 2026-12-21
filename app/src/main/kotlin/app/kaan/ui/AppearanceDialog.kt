package app.kaan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kaan.domain.Language
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.ThemeChoice

/**
 * The look of the app: light (the first look), dark, or whatever the phone is set to. Each is a big single-choice tile
 * with a drawn tick on the chosen one, so a screen reader says "Light, radio button, selected" and the choice is not
 * only a colour. A tap applies at once; Done only closes the question.
 */
@Composable
fun AppearanceDialog(lang: Language, current: ThemeChoice, onPick: (ThemeChoice) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Ui.t(lang, "Appearance", "दिखावट"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.asHeading()) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeChoice.entries.forEach { choice ->
                    ChoiceTile(
                        text = labelOf(choice, lang),
                        selected = choice == current,
                        onClick = { onPick(choice) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.touch),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Done", "हो गया"), style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

private fun labelOf(choice: ThemeChoice, lang: Language): String = when (choice) {
    ThemeChoice.LIGHT -> Ui.t(lang, "Light", "लाइट")
    ThemeChoice.DARK -> Ui.t(lang, "Dark", "डार्क")
    ThemeChoice.SYSTEM -> Ui.t(lang, "Same as the phone", "फ़ोन की सेटिंग जैसा")
}
