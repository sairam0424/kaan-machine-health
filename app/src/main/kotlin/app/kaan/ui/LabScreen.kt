package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.LabUi
import app.kaan.Screen
import app.kaan.ui.components.KCard
import app.kaan.ui.components.LevelMeter
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ProgressRing
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.TextAction
import app.kaan.ui.theme.Dimens

/**
 * Records 30 seconds and saves the raw data without scoring it. Used to collect labelled field
 * recordings (for example "pump_healthy", "fan_taped_blade") that are analysed on a laptop.
 * The recording lives in the controller, so leaving this screen cannot orphan it.
 * It is a field tool for the builders, so its text is English only.
 */
@Composable
fun LabScreen(c: AppController) {
    val context = LocalContext.current
    var label by remember { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }
    // Back from Settings the microphone may be on now: the banner telling the user to turn it on must not stay.
    LaunchedEffect(c.resumeCount) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) permissionDenied = false
    }
    var confirmDelete by remember { mutableStateOf(false) }
    val state = c.lab
    val busy = c.labBusy

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) c.startLab(label)
    }

    ScreenFrame(
        title = "Kaan Lab",
        lang = c.language,
        // The privacy notice below is the one text here that matters to a person who reads Hindi, so the switch stays.
        onToggleLanguage = c::toggleLanguage,
        onBack = { if (busy) c.requestCancel() else c.open(Screen.MachineList) },
        bottomBar = {
            PrimaryButton(
                text = when (state) {
                    is LabUi.GetReady -> "Get ready..."
                    is LabUi.Recording -> "Recording..."
                    LabUi.Saving -> "Saving..."
                    else -> "Record 30 seconds"
                },
                enabled = !busy,
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) c.startLab(label) else permission.launch(Manifest.permission.RECORD_AUDIO)
                },
            )
            if (state is LabUi.GetReady || state is LabUi.Recording) {
                SecondaryButton("Cancel", onClick = { c.requestCancel() })
            }
        },
    ) {
        KCard {
            Text(
                "Tap Record, then put the phone flat against the machine housing and keep it steady. " +
                    "Recording starts after a ${AppController.LAB_PRE_ROLL_SECONDS} second countdown and lasts 30 seconds. " +
                    "The raw data is saved so it can be analysed on a laptop. The screen stays on while recording.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                Ui.t(c.language,
                    "Privacy: this keeps a raw recording of the microphone (it can contain speech) and the " +
                        "accelerometer on this phone. Nothing is uploaded, but on older Android versions other apps " +
                        "may be able to read the folder. Copy what you need, then delete the recordings.",
                    "निजता: यह फ़ोन पर माइक्रोफ़ोन की कच्ची रिकॉर्डिंग (उसमें बातचीत आ सकती है) और एक्सेलेरोमीटर का डेटा रखता है। " +
                        "कुछ भी अपलोड नहीं होता, लेकिन पुराने Android में दूसरे ऐप उस फ़ोल्डर को पढ़ सकते हैं। " +
                        "जो चाहिए कॉपी करें, फिर रिकॉर्डिंग हटा दें।"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("Label (machine and condition, e.g. fan_healthy)") },
            textStyle = MaterialTheme.typography.bodyLarge,
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )

        if (permissionDenied) {
            KCard(container = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    "Microphone permission is needed to record sound.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                TextAction("Open app settings", onClick = { openAppSettings(context) })
            }
        }

        LabState(state)

        if (c.recordingCount > 0) {
            KCard {
                Text(
                    "${c.recordingCount} recording(s) saved on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextAction("Delete all recordings", onClick = { confirmDelete = true }, destructive = true)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all recordings?", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    "This removes every raw recording saved by Lab from this phone. Machines and their history are not affected.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; c.deleteRecordings() }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text("Delete", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

@Composable
private fun LabState(state: LabUi) {
    when (state) {
        LabUi.Idle -> Unit
        is LabUi.GetReady -> KCard {
            Text(
                "Put the phone on the machine now. Recording starts in ${state.secondsLeft} s.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "The phone buzzes when recording starts and ends. Back cancels.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is LabUi.Recording -> KCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val seconds = (state.elapsedMs / 1000).toInt()
                ProgressRing(
                    progress = (state.elapsedMs.toFloat() / state.totalMs).coerceIn(0f, 1f),
                    size = 160.dp,
                    description = "Recording: $seconds of ${state.totalMs / 1000} seconds",
                ) {
                    Text("$seconds", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    "${state.samples} accelerometer samples",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("Vibration", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            LevelMeter(state.vibration)
            Text("Sound", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            LevelMeter(state.sound)
            Text("Back cancels the recording.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LabUi.Saving -> KCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text("Saving the recording to the phone...", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        is LabUi.Done -> KCard {
            state.lines.forEach {
                Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
            Text("Saved: ${state.folder}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is LabUi.Failed -> KCard(container = MaterialTheme.colorScheme.errorContainer) {
            Text("Failed: ${state.message}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
