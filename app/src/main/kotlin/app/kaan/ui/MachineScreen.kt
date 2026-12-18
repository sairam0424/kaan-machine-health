package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.kaan.domain.Explainer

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

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) c.startCheck(machineId)
    }
    fun begin() {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) c.startCheck(machineId) else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { c.open(Screen.MachineList) }) { Text("‹ " + Ui.t(lang, "Machines", "मशीनें")) }
        }
        Text(machine.name, style = MaterialTheme.typography.headlineMedium)
        Text(Ui.kindName(machine.kind, lang), style = MaterialTheme.typography.bodyMedium)

        if (!machine.baselineComplete) {
            val next = machine.baselineChecks + 1
            Text(
                Ui.t(lang, "Teach Kaan this machine's normal: ${machine.baselineChecks} of ${CheckEngine.BASELINE_CHECKS} healthy checks done.",
                    "Kaan को इस मशीन की सामान्य स्थिति सिखाएँ: ${CheckEngine.BASELINE_CHECKS} में से ${machine.baselineChecks} सही जाँच हो चुकी।"),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                Ui.t(lang, "Do this while the machine is running normally. Press the phone flat on the machine body and hold it steady. Use the same spot each time.",
                    "यह तब करें जब मशीन सामान्य रूप से चल रही हो। फ़ोन को मशीन की बॉडी पर सपाट दबाएँ और स्थिर रखें। हर बार वही जगह चुनें।"),
            )
            Button(modifier = Modifier.fillMaxWidth(), onClick = { begin() }) {
                Text(Ui.t(lang, "Record healthy check $next of ${CheckEngine.BASELINE_CHECKS}",
                    "सही जाँच $next / ${CheckEngine.BASELINE_CHECKS} रिकॉर्ड करें"))
            }
        } else {
            val last = machine.checks.lastOrNull()
            if (last != null) {
                StatusBadge(last.status, lang)
                Text(Ui.dateTime(last.atEpochMs), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(Ui.t(lang, "Baseline complete. Ready for the first check.", "बेसलाइन पूरी हुई। पहली जाँच के लिए तैयार।"))
            }
            Button(modifier = Modifier.fillMaxWidth(), onClick = { begin() }) {
                Text(Ui.t(lang, "Check now (30 seconds)", "अभी जाँचें (30 सेकंड)"))
            }
        }

        if (permissionDenied) {
            Text(
                Ui.t(lang, "The microphone permission is needed to listen to the machine.",
                    "मशीन की आवाज़ सुनने के लिए माइक्रोफ़ोन की अनुमति चाहिए।"),
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(onClick = { openAppSettings(context) }) {
                Text(Ui.t(lang, "Open app settings", "ऐप सेटिंग खोलें"))
            }
        }

        if (machine.checks.isNotEmpty()) {
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { c.shareReport(machineId) }) {
                Text(Ui.t(lang, "Share health record", "स्वास्थ्य रिकॉर्ड साझा करें"))
            }
            HorizontalDivider()
            if (machine.checks.size >= 2) {
                Text(Ui.t(lang, "Trend", "रुझान"), style = MaterialTheme.typography.titleMedium)
                TrendChart(machine.checks, lang)
            }
            Text(Ui.t(lang, "History", "इतिहास"), style = MaterialTheme.typography.titleMedium)
            machine.checks.takeLast(HISTORY_ROWS).reversed().forEach { r ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Ui.dateTime(r.atEpochMs), style = MaterialTheme.typography.bodySmall)
                    Text(Explainer.statusLabel(r.status, lang), color = Ui.statusColor(r.status))
                }
            }
            if (machine.checks.size > HISTORY_ROWS) {
                Text(
                    Ui.t(lang, "Showing the latest $HISTORY_ROWS of ${machine.checks.size} checks.",
                        "${machine.checks.size} में से नवीनतम $HISTORY_ROWS जाँचें दिख रही हैं।"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        HorizontalDivider()
        if (machine.baselineChecks > 0) {
            TextButton(onClick = { confirmRelearn = true }) {
                Text(Ui.t(lang, "Learn normal again", "सामान्य स्थिति फिर से सिखाएँ"))
            }
        }
        TextButton(onClick = { confirmDelete = true }) {
            Text(Ui.t(lang, "Delete this machine", "यह मशीन हटाएँ"), color = MaterialTheme.colorScheme.error)
        }
    }

    if (confirmRelearn) {
        AlertDialog(
            onDismissRequest = { confirmRelearn = false },
            title = { Text(Ui.t(lang, "Learn normal again?", "सामान्य स्थिति फिर से सिखाएँ?")) },
            text = {
                Text(Ui.t(lang, "Use this after a repair or if the first checks were taken in a different state. The history is kept; Kaan will ask for ${CheckEngine.BASELINE_CHECKS} new healthy checks.",
                    "मरम्मत के बाद या पहली जाँचें किसी और स्थिति में ली गई हों तो यह करें। इतिहास बना रहेगा; Kaan ${CheckEngine.BASELINE_CHECKS} नई सही जाँचें माँगेगा।"))
            },
            confirmButton = {
                TextButton(onClick = { confirmRelearn = false; c.resetBaseline(machineId) }) {
                    Text(Ui.t(lang, "Start again", "फिर से शुरू करें"))
                }
            },
            dismissButton = { TextButton(onClick = { confirmRelearn = false }) { Text(Ui.t(lang, "Cancel", "रद्द करें")) } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(Ui.t(lang, "Delete ${machine.name}?", "${machine.name} हटाएँ?")) },
            text = { Text(Ui.t(lang, "Its baseline and history will be removed from this phone.", "इसकी बेसलाइन और इतिहास इस फ़ोन से हट जाएँगे।")) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; c.deleteMachine(machineId) }) {
                    Text(Ui.t(lang, "Delete", "हटाएँ"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(Ui.t(lang, "Cancel", "रद्द करें")) } },
        )
    }
}
