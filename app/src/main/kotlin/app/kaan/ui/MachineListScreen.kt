package app.kaan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckStatus
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.ui.components.KCard
import app.kaan.ui.components.KaanMark
import app.kaan.ui.components.MenuAction
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.StatusPill
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.StatusGlyph

@Composable
fun MachineListScreen(c: AppController) {
    val lang = c.language
    var adding by remember { mutableStateOf(false) }
    val machines = c.machines
    // Another screen (the sample machine) asked to add a machine: open the dialog here, once.
    LaunchedEffect(c.addMachineRequested) {
        if (c.addMachineRequested) {
            adding = true
            c.addMachineRequestHandled()
        }
    }

    ScreenFrame(
        title = "Kaan",
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        menu = listOf(
            MenuAction(Ui.t(lang, "Field recording (Lab)", "फ़ील्ड रिकॉर्डिंग (Lab)")) { c.open(Screen.Lab) },
        ),
        bottomBar = {
            PrimaryButton(Ui.t(lang, "Add machine", "मशीन जोड़ें"), onClick = { adding = true })
        },
    ) {
        if (c.unreadableFiles.isNotEmpty()) {
            KCard(container = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    Ui.t(lang, "${c.unreadableFiles.size} saved machine file(s) could not be read.",
                        "${c.unreadableFiles.size} सहेजी गई मशीन फ़ाइल पढ़ी नहीं जा सकी।"),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (machines.isEmpty()) {
            EmptyHome(c, lang)
        } else {
            Summary(machines, lang)
            machines.forEach { m -> MachineCard(m, lang) { c.open(Screen.MachineDetail(m.id)) } }
            if (machines.none { it.isSample }) {
                SecondaryButton(Ui.t(lang, "See a sample machine", "सैंपल मशीन देखें"), onClick = c::openSample)
            }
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

/** How many machines, and how many need a look: the first thing the owner of several machines wants. */
@Composable
private fun Summary(machines: List<Machine>, lang: Language) {
    val real = machines.filterNot { it.isSample }
    val needLook = real.count { it.baselineComplete && it.checks.lastOrNull()?.status.let { s -> s != null && s != CheckStatus.NORMAL } }
    val text = when {
        real.isEmpty() -> Ui.t(lang, "Example machine", "उदाहरण मशीन")
        needLook == 0 -> Ui.t(lang, "${real.size} ${machines(real.size)}, nothing flagged", "${real.size} मशीन, किसी में बदलाव नहीं मिला")
        else -> Ui.t(lang, "${real.size} ${machines(real.size)}, $needLook to look at", "${real.size} मशीन, $needLook को देखना है")
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (needLook > 0) StatusGlyph(CheckStatus.WATCH, size = 24.dp)
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun machines(count: Int): String = if (count == 1) "machine" else "machines"

/** First run, no machines: say what Kaan does in one line, show how, and offer two ways forward (real or sample). */
@Composable
private fun EmptyHome(c: AppController, lang: Language) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.gap),
    ) {
        KaanMark(size = 104.dp)
        Text(
            Ui.t(lang, "Know when a machine changes", "पता करें कि मशीन में कब बदलाव आया"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            Ui.t(lang, "Press your phone on a pump, mill or motor for 30 seconds. Kaan learns how it normally sounds and shakes, then tells you when that changes.",
                "फ़ोन को पंप, चक्की या मोटर पर 30 सेकंड दबाएँ। Kaan सीखता है कि वह आम तौर पर कैसी आवाज़ और कंपन करती है, फिर बदलाव होने पर बताता है।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    SectionTitle(Ui.t(lang, "How it works", "यह कैसे काम करता है"))
    Step(1, Ui.t(lang, "Add the machine", "मशीन जोड़ें"), Ui.t(lang, "A name and a type is enough.", "बस नाम और प्रकार काफ़ी है।"))
    Step(2, Ui.t(lang, "Teach it its normal", "उसकी सामान्य स्थिति सिखाएँ"),
        Ui.t(lang, "Record ${CheckEngine.BASELINE_CHECKS} checks while it runs well.", "मशीन ठीक चल रही हो तब ${CheckEngine.BASELINE_CHECKS} जाँचें रिकॉर्ड करें।"))
    Step(3, Ui.t(lang, "Check any time", "कभी भी जाँचें"), Ui.t(lang, "See if it is still normal, or what changed.", "देखें कि वह अब भी सामान्य है या क्या बदला।"))
    SecondaryButton(Ui.t(lang, "See a sample machine", "सैंपल मशीन देखें"), onClick = c::openSample)
    Text(
        Ui.t(lang, "No machine nearby? The sample shows how results look. It is example data, not a recording.",
            "पास में मशीन नहीं है? सैंपल दिखाता है कि नतीजे कैसे दिखते हैं। यह उदाहरण का डेटा है, रिकॉर्डिंग नहीं।"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Step(number: Int, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MachineCard(machine: Machine, lang: Language, onClick: () -> Unit) {
    val last = machine.checks.lastOrNull()
    KCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (machine.baselineComplete && last != null) {
                StatusGlyph(last.status, size = 44.dp)
            } else {
                KaanMark(size = 44.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(Ui.machineName(machine, lang), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                val kind = Ui.kindName(machine.kind, lang)
                val subtitle = when {
                    machine.isSample -> Ui.t(lang, "Example data", "उदाहरण डेटा")
                    last != null -> kind + " · " + Ui.t(lang, "Checked ", "जाँच: ") + Ui.ago(last.atEpochMs, lang)
                    else -> kind
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            !machine.baselineComplete -> Text(
                Ui.t(lang, "Learning its normal: ${machine.baselineChecks} of ${CheckEngine.BASELINE_CHECKS} checks",
                    "सामान्य स्थिति सीख रहा है: ${CheckEngine.BASELINE_CHECKS} में से ${machine.baselineChecks} जाँच"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            last == null -> Text(
                Ui.t(lang, "Ready for the first check", "पहली जाँच के लिए तैयार"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            else -> StatusPill(last.status, lang)
        }
    }
}

@Composable
private fun AddMachineDialog(lang: Language, onDismiss: () -> Unit, onAdd: (String, MachineKind) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(MachineKind.PUMP) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Ui.t(lang, "Add machine", "मशीन जोड़ें"), style = MaterialTheme.typography.headlineSmall) },
        text = {
            // Scrolls: with the keyboard open or a large font the type tiles are taller than the room the dialog has.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(Ui.t(lang, "Name", "नाम")) },
                    placeholder = { Text(Ui.t(lang, "for example, Borewell pump", "जैसे, बोरवेल पंप")) },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(Ui.t(lang, "Type", "प्रकार"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MachineKind.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { k ->
                            ChoiceTile(Ui.kindName(k, lang), selected = k == kind, onClick = { kind = k }, modifier = Modifier.weight(1f))
                        }
                        if (row.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            // A machine with no name would look like every other one with no name.
            TextButton(onClick = { onAdd(name, kind) }, enabled = name.isNotBlank(), modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Add", "जोड़ें"), style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Cancel", "रद्द करें"), style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

/** A big, single-choice tile: selected ones are filled and carry a tick, so they are not only a different colour. */
@Composable
private fun ChoiceTile(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .heightIn(min = Dimens.touch)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            (if (selected) "✓ " else "") + text,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        )
    }
}
