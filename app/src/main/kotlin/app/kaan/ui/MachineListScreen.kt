package app.kaan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind

@Composable
fun MachineListScreen(c: AppController) {
    val lang = c.language
    var adding by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Kaan", style = MaterialTheme.typography.headlineMedium)
            Row {
                TextButton(onClick = { c.toggleLanguage() }) { Text(if (lang == Language.EN) "हिन्दी" else "English") }
                TextButton(onClick = { c.open(Screen.Lab) }) { Text("Lab") }
            }
        }
        Text(
            Ui.t(lang, "Hold your phone to a machine for 30 seconds. Kaan learns its normal and tells you when it changes.",
                "फ़ोन को मशीन पर 30 सेकंड रखें। Kaan उसकी सामान्य स्थिति सीखता है और बदलाव होने पर बताता है।"),
            style = MaterialTheme.typography.bodyMedium,
        )

        if (c.unreadableFiles.isNotEmpty()) {
            Text(
                Ui.t(lang, "${c.unreadableFiles.size} saved machine file(s) could not be read.",
                    "${c.unreadableFiles.size} सहेजी गई मशीन फ़ाइल पढ़ी नहीं जा सकी।"),
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (c.machines.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    Ui.t(lang, "No machines yet. Add the first one, then record ${CheckEngine.BASELINE_CHECKS} healthy checks to teach Kaan its normal.",
                        "अभी कोई मशीन नहीं। पहली मशीन जोड़ें, फिर Kaan को उसकी सामान्य स्थिति सिखाने के लिए ${CheckEngine.BASELINE_CHECKS} सही जाँचें करें।"),
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(c.machines, key = { it.id }) { m -> MachineCard(m, lang) { c.open(Screen.MachineDetail(m.id)) } }
        }

        Button(modifier = Modifier.fillMaxWidth(), onClick = { adding = true }) {
            Text(Ui.t(lang, "Add machine", "मशीन जोड़ें"))
        }
    }

    if (adding) {
        AddMachineDialog(lang, onDismiss = { adding = false }) { name, kind ->
            val m = c.addMachine(name, kind)
            adding = false
            // When the machine could not be saved the user is told why (see AppController.notice).
            if (m != null) c.open(Screen.MachineDetail(m.id))
        }
    }
}

@Composable
private fun MachineCard(machine: Machine, lang: Language, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(machine.name, style = MaterialTheme.typography.titleMedium)
            Text(Ui.kindName(machine.kind, lang), style = MaterialTheme.typography.bodySmall)
            val last = machine.checks.lastOrNull()
            when {
                !machine.baselineComplete -> Text(
                    Ui.t(lang, "Learning its normal: ${machine.baselineChecks} of ${CheckEngine.BASELINE_CHECKS} checks",
                        "सामान्य स्थिति सीख रहा है: ${CheckEngine.BASELINE_CHECKS} में से ${machine.baselineChecks} जाँच"),
                )
                last == null -> Text(Ui.t(lang, "Ready for the first check", "पहली जाँच के लिए तैयार"))
                else -> StatusBadge(last.status, lang)
            }
        }
    }
}

@Composable
private fun AddMachineDialog(lang: Language, onDismiss: () -> Unit, onAdd: (String, MachineKind) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(MachineKind.PUMP) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Ui.t(lang, "Add machine", "मशीन जोड़ें")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(Ui.t(lang, "Name (for example, Borewell pump)", "नाम (जैसे, बोरवेल पंप)")) },
                    singleLine = true,
                )
                MachineKind.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { k ->
                            FilterChip(
                                selected = kind == k,
                                onClick = { kind = k },
                                label = { Text(Ui.kindName(k, lang)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onAdd(name, kind) }) {
                Text(Ui.t(lang, "Add", "जोड़ें"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Ui.t(lang, "Cancel", "रद्द करें")) } },
    )
}
