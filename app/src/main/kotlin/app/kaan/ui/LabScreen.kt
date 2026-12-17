package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.LabUi
import app.kaan.Screen

/**
 * Records 30 seconds and saves the raw data without scoring it. Used to collect labelled field
 * recordings (for example "pump_healthy", "fan_taped_blade") that are analysed on a laptop.
 * The recording lives in the controller, so leaving this screen cannot orphan it.
 */
@Composable
fun LabScreen(c: AppController) {
    val context = LocalContext.current
    var label by remember { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }
    val state = c.lab
    val recording = state is LabUi.Recording

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) c.startLab(label)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(enabled = !recording, onClick = { c.open(Screen.MachineList) }) { Text("‹ Back") }
        Text("Kaan Lab", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Hold the phone flat against the machine housing, keep it steady, and record 30 seconds. " +
                "The raw data is saved so it can be analysed on a laptop. The screen stays on while recording.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("Label (machine and condition, e.g. fan_healthy)") },
            singleLine = true,
            enabled = !recording,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            enabled = !recording,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) c.startLab(label) else permission.launch(Manifest.permission.RECORD_AUDIO)
            },
        ) { Text(if (recording) "Recording..." else "Record 30 seconds") }

        if (permissionDenied) {
            Text("Microphone permission is needed to record sound.", color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { openAppSettings(context) }) { Text("Open app settings") }
        }

        when (state) {
            LabUi.Idle -> Unit
            is LabUi.Recording -> {
                LinearProgressIndicator(
                    progress = { (state.elapsedMs.toFloat() / state.totalMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${state.elapsedMs / 1000} s of ${state.totalMs / 1000} s, ${state.samples} accelerometer samples")
                Text("Back cancels the recording.", style = MaterialTheme.typography.bodySmall)
            }
            is LabUi.Done -> {
                state.lines.forEach { Text(it, fontFamily = FontFamily.Monospace) }
                Text("Saved: ${state.folder}", style = MaterialTheme.typography.bodySmall)
            }
            is LabUi.Failed -> Text("Failed: ${state.message}", color = MaterialTheme.colorScheme.error)
        }
    }
}
