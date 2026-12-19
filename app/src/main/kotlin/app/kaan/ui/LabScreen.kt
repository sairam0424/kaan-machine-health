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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.LabUi
import app.kaan.Screen
import app.kaan.domain.Language
import app.kaan.ui.components.KCard
import app.kaan.ui.components.LevelMeter
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ProgressRing
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.TextAction
import app.kaan.ui.theme.Dimens
import kotlin.math.roundToInt

private const val SCREEN_TITLE = "Field recording"
private const val BACK_LABEL = "Back"
private const val RECORD_LABEL = "Record 30 seconds"
private const val MS_PER_SECOND = 1000
private const val PERCENT = 100
private val RING_SIZE = 160.dp
private val BODY_GAP = 12.dp

/**
 * Records 30 seconds and saves the raw data without scoring it. Used to collect labelled field
 * recordings (for example "pump_normal", "fan_taped_blade") that are analysed on a laptop.
 * The recording lives in the controller, so leaving this screen cannot orphan it.
 * It is a field tool for the builders, so its text is English only; users see it as "Field recording".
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
    val onRecord: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) c.startLab(label) else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    ScreenFrame(
        title = SCREEN_TITLE,
        lang = c.language,
        // The privacy notice below is the one text here that matters to a person who reads Hindi, so the switch stays.
        onToggleLanguage = c::toggleLanguage,
        onBack = { if (busy) c.requestCancel() else c.open(Screen.MachineList) },
        backLabel = BACK_LABEL,
        bottomBar = { LabActions(state, isEnabled = !busy, onRecord = onRecord, onCancel = { c.requestCancel() }) },
    ) {
        LabIntroCard(c.language)
        LabelField(value = label, onChange = { label = it }, isEnabled = !busy)
        if (permissionDenied) PermissionDeniedCard(onOpenSettings = { openAppSettings(context) })
        LabState(state)
        if (c.recordingCount > 0) RecordingsCard(c.recordingCount, onDelete = { confirmDelete = true })
    }

    if (confirmDelete) {
        DeleteRecordingsDialog(
            onDismiss = { confirmDelete = false },
            onConfirm = { confirmDelete = false; c.deleteRecordings() },
        )
    }
}

/**
 * The record button keeps one fixed label. While a recording runs the button is disabled (drawn faint),
 * and the phase is named in normal-contrast text by [LabState], so no information lives in the faint label.
 */
@Composable
private fun LabActions(state: LabUi, isEnabled: Boolean, onRecord: () -> Unit, onCancel: () -> Unit) {
    PrimaryButton(text = RECORD_LABEL, onClick = onRecord, enabled = isEnabled)
    if (state is LabUi.GetReady || state is LabUi.Recording) {
        SecondaryButton("Cancel", onClick = onCancel)
    }
}

@Composable
private fun LabIntroCard(lang: Language) {
    KCard {
        Text(
            "Tap Record, then put the phone flat against the machine housing and keep it steady. " +
                "Recording starts after a ${AppController.LAB_PRE_ROLL_SECONDS} second countdown and lasts 30 seconds. " +
                "The raw data is saved so it can be analysed on a laptop. The screen stays on while recording.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // The one text on this screen that matters to someone who reads Hindi: what the Lab keeps and who could read it.
        Text(
            Ui.t(lang,
                "Privacy: this keeps a raw recording of the microphone (it can contain speech) and the " +
                    "accelerometer on this phone. Nothing is uploaded, but on older Android versions other apps " +
                    "may be able to read the folder. Copy what you need, then delete the recordings.",
                "निजता: यह फ़ोन पर माइक्रोफ़ोन की कच्ची रिकॉर्डिंग (उसमें बातचीत आ सकती है) और एक्सेलेरोमीटर का डेटा रखता है। " +
                    "कुछ भी अपलोड नहीं होता, लेकिन पुराने Android में दूसरे ऐप उस फ़ोल्डर को पढ़ सकते हैं। " +
                    "जो चाहिए कॉपी करें, फिर रिकॉर्डिंग हटा दें।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LabelField(value: String, onChange: (String) -> Unit, isEnabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text("Label (machine and condition, e.g. fan_normal)") },
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = true,
        enabled = isEnabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PermissionDeniedCard(onOpenSettings: () -> Unit) {
    KCard(container = MaterialTheme.colorScheme.errorContainer) {
        Text(
            "Microphone permission is needed to record sound.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        TextAction("Open app settings", onClick = onOpenSettings)
    }
}

@Composable
private fun RecordingsCard(count: Int, onDelete: () -> Unit) {
    KCard {
        Text(
            recordingsSavedText(count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        TextAction("Delete all recordings", onClick = onDelete, destructive = true)
    }
}

private fun recordingsSavedText(count: Int): String =
    if (count == 1) "1 recording saved on this phone." else "$count recordings saved on this phone."

@Composable
private fun DeleteRecordingsDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Delete all recordings?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.asHeading())
        },
        text = {
            Text(
                "This removes every raw recording made on this screen from this phone. " +
                    "Machines and their history are not affected.",
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text("Delete", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

/** The phase name for a screen reader and the eye, or null while nothing is happening. Stable across a phase. */
private fun phaseHeadline(state: LabUi): String? = when (state) {
    LabUi.Idle -> null
    is LabUi.GetReady -> "Get ready"
    is LabUi.Recording -> "Recording"
    LabUi.Saving -> "Saving"
    is LabUi.Done -> "Recording saved"
    is LabUi.Failed -> "Recording failed"
}

/**
 * One card whose headline is the phase name. It stays composed from one phase to the next, so its
 * polite live region says each new phase once. Anything that changes every second (the countdown, the
 * seconds, the meters) sits below the headline and is not announced.
 */
@Composable
private fun LabState(state: LabUi) {
    val headline = phaseHeadline(state) ?: return
    val colors = MaterialTheme.colorScheme
    val isFailed = state is LabUi.Failed
    KCard(container = if (isFailed) colors.errorContainer else colors.surface) {
        Text(
            headline,
            style = MaterialTheme.typography.titleLarge,
            color = if (isFailed) colors.onErrorContainer else colors.onSurface,
            modifier = Modifier.asAnnouncedHeading(),
        )
        PhaseBody(state)
    }
}

@Composable
private fun PhaseBody(state: LabUi) {
    when (state) {
        LabUi.Idle -> Unit
        is LabUi.GetReady -> GetReadyBody(state.secondsLeft)
        is LabUi.Recording -> RecordingBody(state)
        LabUi.Saving -> SavingBody()
        is LabUi.Done -> DoneBody(state)
        is LabUi.Failed -> FailedBody(state.message)
    }
}

@Composable
private fun GetReadyBody(secondsLeft: Int) {
    Text(
        "Put the phone on the machine now. Recording starts in $secondsLeft s.",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        "The phone buzzes when recording starts and ends. Back cancels.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RecordingBody(state: LabUi.Recording) {
    val seconds = (state.elapsedMs / MS_PER_SECOND).toInt()
    val totalSeconds = (state.totalMs / MS_PER_SECOND).toInt()
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BODY_GAP),
    ) {
        ProgressRing(
            progress = (state.elapsedMs.toFloat() / state.totalMs).coerceIn(0f, 1f),
            size = RING_SIZE,
            description = "Recording: $seconds of $totalSeconds seconds",
        ) {
            Text("$seconds", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            "${state.samples} accelerometer samples",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    LabMeterRow("Vibration", state.vibration)
    LabMeterRow("Sound", state.sound)
    Text(
        "Back cancels the recording.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A live level with its name, read as one item ("Vibration, 40 percent"). Not announced: it changes constantly. */
@Composable
private fun LabMeterRow(label: String, level: Float) {
    val percent = (level.coerceIn(0f, 1f) * PERCENT).roundToInt()
    Column(Modifier.fillMaxWidth().mergedRow(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        LevelMeter(level, stateDescription = "$percent percent")
    }
}

/** The headline already says "Saving", so the spinner itself is hidden from a screen reader. */
@Composable
private fun SavingBody() {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BODY_GAP),
    ) {
        CircularProgressIndicator(modifier = Modifier.clearAndSetSemantics {})
        Text(
            "Saving the recording to the phone...",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun DoneBody(state: LabUi.Done) {
    state.lines.forEach {
        Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
    Text(
        "Saved: ${state.folder}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun FailedBody(message: String) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
}
