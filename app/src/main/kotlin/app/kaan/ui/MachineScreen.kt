package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.ui.components.ChangeBars
import app.kaan.ui.components.KCard
import app.kaan.ui.components.MenuAction
import app.kaan.ui.components.PlacementIllustration
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.StatusHero
import app.kaan.ui.components.StepDots
import app.kaan.ui.components.TextAction
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.StatusGlyph

/** The history list is drawn in a plain column, so it shows only the newest rows. */
private const val HISTORY_ROWS = 30

@Composable
fun MachineScreen(c: AppController, machineId: String) {
    val machine = c.machine(machineId)
    // The machine can disappear (deleted, or its file unreadable). Leave through a side effect:
    // changing state while composing is not allowed.
    LaunchedEffect(machine == null) {
        if (machine == null) c.open(Screen.MachineList)
    }
    if (machine == null) return

    val lang = c.language
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmRelearn by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    // Back from Settings the microphone may be on now: the banner telling the user to turn it on must not stay.
    LaunchedEffect(c.resumeCount) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) permissionDenied = false
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) c.startCheck(machineId)
    }

    // The microphone is asked for here, at the moment it is needed, not when the app opens.
    fun begin() {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) c.startCheck(machineId) else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    val menu = buildList {
        if (!machine.isSample && machine.baselineChecks > 0) {
            add(MenuAction(Ui.t(lang, "Learn normal again", "सामान्य स्थिति फिर से सिखाएँ")) { confirmRelearn = true })
        }
        if (!machine.isSample && machine.checks.isNotEmpty()) {
            add(MenuAction(Ui.t(lang, "Share health record", "स्वास्थ्य रिकॉर्ड साझा करें")) { c.shareReport(machineId) })
        }
        add(MenuAction(Ui.t(lang, "Delete this machine", "यह मशीन हटाएँ"), destructive = true) { confirmDelete = true })
    }

    ScreenFrame(
        title = Ui.t(lang, "Machine", "मशीन"),
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        onBack = { c.open(Screen.MachineList) },
        backLabel = Ui.t(lang, "Back to machines", "मशीनों की सूची पर वापस"),
        menu = menu,
        bottomBar = {
            when {
                machine.isSample -> PrimaryButton(Ui.t(lang, "Add your own machine", "अपनी मशीन जोड़ें"), onClick = c::requestAddMachine)
                !machine.baselineComplete -> PrimaryButton(
                    Ui.t(lang, "Record healthy check ${machine.baselineChecks + 1} of ${CheckEngine.BASELINE_CHECKS}",
                        "ठीक-ठाक जाँच ${machine.baselineChecks + 1} / ${CheckEngine.BASELINE_CHECKS} रिकॉर्ड करें"),
                    onClick = ::begin,
                )
                else -> PrimaryButton(Ui.t(lang, "Check now (30 seconds)", "अभी जाँचें (30 सेकंड)"), onClick = ::begin)
            }
        },
    ) {
        // The name is content, not top-bar text, so a long name wraps instead of being cut off by the language switch.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(Ui.machineName(machine, lang), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(
                Ui.kindName(machine.kind, lang),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // First, where it cannot be missed: the record button is at the bottom and this is why it seemed to do nothing.
        if (permissionDenied) PermissionNeeded(lang) { openAppSettings(context) }

        if (machine.isSample) SampleBanner(lang)

        if (!machine.baselineComplete) {
            LearningCard(machine, lang)
        } else {
            LatestResult(machine, lang)
        }

        if (machine.checks.size >= 2) {
            SectionTitle(Ui.t(lang, "Trend", "रुझान"))
            KCard { TrendChart(machine.checks, lang) }
        }
        if (machine.checks.isNotEmpty()) History(machine, lang)
    }

    if (confirmRelearn) {
        AlertDialog(
            onDismissRequest = { confirmRelearn = false },
            title = { Text(Ui.t(lang, "Learn normal again?", "सामान्य स्थिति फिर से सिखाएँ?"), style = MaterialTheme.typography.headlineSmall) },
            text = {
                // Scrolls: at a large font on a small phone the text is taller than the dialog.
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        Ui.t(lang, "Use this after a repair or if the first checks were taken in a different state. The history is kept; Kaan will ask for ${CheckEngine.BASELINE_CHECKS} new healthy checks.",
                            "मरम्मत के बाद या पहली जाँचें किसी और स्थिति में ली गई हों तो यह करें। इतिहास बना रहेगा; Kaan ${CheckEngine.BASELINE_CHECKS} नई ठीक-ठाक जाँचें माँगेगा।"),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmRelearn = false; c.resetBaseline(machineId) }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Start again", "फिर से शुरू करें"), style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRelearn = false }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Cancel", "रद्द करें"), style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(Ui.t(lang, "Delete ${Ui.machineName(machine, lang)}?", "${Ui.machineName(machine, lang)} हटाएँ?"), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    Ui.t(lang, "Its baseline and history will be removed from this phone.", "इसकी बेसलाइन और इतिहास इस फ़ोन से हट जाएँगे।"),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; c.deleteMachine(machineId) }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Delete", "हटाएँ"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Cancel", "रद्द करें"), style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

/** Says, on the screen itself, that this machine is made-up data. Nobody should mistake it for a recording. */
@Composable
private fun SampleBanner(lang: Language) {
    KCard(container = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            Ui.t(lang, "Example data, not a real machine", "उदाहरण का डेटा, असली मशीन नहीं"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            Ui.t(lang, "This shows how Kaan reports a machine that slowly drifts away from its normal. Nothing here was recorded.",
                "यह दिखाता है कि अपनी सामान्य स्थिति से धीरे-धीरे दूर जाती मशीन की रिपोर्ट Kaan कैसे देता है। यहाँ कुछ भी रिकॉर्ड नहीं किया गया।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/** Before the baseline is complete: where the machine is in learning its normal, and how to take a good check. */
@Composable
private fun LearningCard(machine: Machine, lang: Language) {
    KCard {
        Text(
            Ui.t(lang, "Teaching Kaan this machine's normal", "Kaan को इस मशीन की सामान्य स्थिति सिखा रहे हैं"),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        StepDots(done = machine.baselineChecks, total = CheckEngine.BASELINE_CHECKS)
        Text(
            Ui.t(lang, "${machine.baselineChecks} of ${CheckEngine.BASELINE_CHECKS} healthy checks done. Kaan starts telling you about changes after ${CheckEngine.BASELINE_CHECKS}.",
                "${CheckEngine.BASELINE_CHECKS} में से ${machine.baselineChecks} ठीक-ठाक जाँचें हो चुकीं। ${CheckEngine.BASELINE_CHECKS} के बाद Kaan बदलाव बताना शुरू करेगा।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PlacementIllustration(
            description = Ui.t(lang, "A phone lying flat on the body of a machine.", "मशीन की बॉडी पर सपाट रखा हुआ फ़ोन।"),
        )
        Tip(Ui.t(lang, "Do this while the machine runs normally.", "यह तब करें जब मशीन सामान्य रूप से चल रही हो।"))
        Tip(Ui.t(lang, "Press the phone flat on the body. Mark the exact spot with tape and use it every time.",
            "फ़ोन को बॉडी पर सपाट दबाएँ। सही जगह टेप से निशान लगाएँ और हर बार वही जगह इस्तेमाल करें।"))
        Tip(Ui.t(lang, "Hold it steady for 30 seconds. The phone buzzes when recording starts and ends.",
            "30 सेकंड स्थिर रखें। रिकॉर्डिंग शुरू और ख़त्म होने पर फ़ोन वाइब्रेट होता है।"))
        Text(
            Ui.t(lang, "Kaan listens with the microphone and feels with the motion sensor. Everything is analysed on this phone. The app has no internet access, and ordinary checks keep no sound recording.",
                "Kaan माइक्रोफ़ोन से सुनता और मोशन सेंसर से महसूस करता है। सब कुछ इसी फ़ोन पर जाँचा जाता है। ऐप में इंटरनेट नहीं है, और आम जाँचों में आवाज़ की रिकॉर्डिंग नहीं रखी जाती।"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Tip(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** After the baseline: the last answer first and large, then what changed. */
@Composable
private fun LatestResult(machine: Machine, lang: Language) {
    val last: CheckRecord? = machine.checks.lastOrNull()
    if (last == null) {
        KCard {
            Text(
                Ui.t(lang, "Ready for the first check", "पहली जाँच के लिए तैयार"),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                Ui.t(lang, "Kaan knows this machine's normal. Press the phone on the same spot and tap Check now.",
                    "Kaan इस मशीन की सामान्य स्थिति जानता है। फ़ोन को उसी जगह दबाएँ और अभी जाँचें दबाएँ।"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    StatusHero(
        status = last.status,
        lang = lang,
        headline = Explainer.statusLabel(last.status, lang),
        detail = Ui.t(lang, "Checked ", "जाँच: ") + Ui.ago(last.atEpochMs, lang),
    )
    if (last.status == CheckStatus.WATCH || last.status == CheckStatus.CHANGED) {
        SectionTitle(Ui.t(lang, "What changed", "क्या बदला"))
        KCard { ChangeBars(last.notes, lang) }
        Text(
            Explainer.footer(lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PermissionNeeded(lang: Language, onOpenSettings: () -> Unit) {
    KCard(container = MaterialTheme.colorScheme.errorContainer) {
        Text(
            Ui.t(lang, "Kaan needs the microphone to listen to the machine. Turn it on under Permissions, then try again.",
                "मशीन की आवाज़ सुनने के लिए Kaan को माइक्रोफ़ोन चाहिए। अनुमतियों में उसे चालू करें, फिर दोबारा कोशिश करें।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        TextAction(Ui.t(lang, "Open app settings", "ऐप सेटिंग खोलें"), onClick = onOpenSettings)
    }
}

@Composable
private fun History(machine: Machine, lang: Language) {
    SectionTitle(Ui.t(lang, "History", "इतिहास"))
    KCard {
        machine.checks.takeLast(HISTORY_ROWS).reversed().forEach { r ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusGlyph(r.status, size = 26.dp)
                Column(Modifier.weight(1f)) {
                    Text(Explainer.shortStatusLabel(r.status, lang), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(Ui.dateTime(r.atEpochMs, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (machine.checks.size > HISTORY_ROWS) {
            Text(
                Ui.t(lang, "Showing the latest $HISTORY_ROWS of ${machine.checks.size} checks.",
                    "${machine.checks.size} में से नवीनतम $HISTORY_ROWS जाँचें दिख रही हैं।"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
