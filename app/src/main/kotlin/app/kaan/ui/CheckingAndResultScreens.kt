package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.CheckPhase
import app.kaan.ResultUi
import app.kaan.Screen
import app.kaan.domain.Explainer
import app.kaan.domain.ProblemCode

@Composable
fun CheckingScreen(c: AppController, machineId: String, phase: CheckPhase) {
    val lang = c.language
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (phase) {
            is CheckPhase.GetReady -> {
                Text(Ui.t(lang, "Get ready", "तैयार हो जाएँ"), style = MaterialTheme.typography.headlineMedium)
                Text(
                    Ui.t(lang, "Press the phone flat on the machine body and hold it steady. The phone buzzes when recording starts.",
                        "फ़ोन को मशीन की बॉडी पर सपाट दबाएँ और स्थिर रखें। रिकॉर्डिंग शुरू होने पर फ़ोन कंपन करेगा।"),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text("${phase.secondsLeft}", style = MaterialTheme.typography.displayLarge)
            }
            is CheckPhase.Recording -> {
                Text(Ui.t(lang, "Recording. Hold steady.", "रिकॉर्डिंग हो रही है। स्थिर रखें।"), style = MaterialTheme.typography.headlineMedium)
                LinearProgressIndicator(
                    progress = { (phase.elapsedMs.toFloat() / phase.totalMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${phase.elapsedMs / 1000} / ${phase.totalMs / 1000} s", style = MaterialTheme.typography.titleLarge)
                Text(
                    Ui.t(lang, "Keep this screen open. Recording stops if you leave the app.",
                        "यह स्क्रीन खुली रखें। ऐप छोड़ने पर रिकॉर्डिंग रुक जाती है।"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            CheckPhase.Analysing -> {
                Text(Ui.t(lang, "Analysing on this phone", "इस फ़ोन पर विश्लेषण हो रहा है"), style = MaterialTheme.typography.headlineMedium)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        if (phase !is CheckPhase.Analysing) {
            OutlinedButton(onClick = { c.requestCancel() }, modifier = Modifier.fillMaxWidth()) {
                Text(Ui.t(lang, "Cancel", "रद्द करें"))
            }
        }
    }
}

@Composable
fun ResultScreen(c: AppController, machineId: String, result: ResultUi) {
    val lang = c.language
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (result) {
            is ResultUi.BaselineSaved -> {
                Text(Ui.t(lang, "Healthy check saved", "सही जाँच सहेजी गई"), style = MaterialTheme.typography.headlineMedium)
                Text(
                    Ui.t(lang, "${result.have} of ${result.need} done.", "${result.need} में से ${result.have} पूरी।"),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    if (result.have >= result.need) {
                        Ui.t(lang, "Kaan now knows this machine's normal. From the next check it will tell you when something changes.",
                            "Kaan अब इस मशीन की सामान्य स्थिति जानता है। अगली जाँच से वह बदलाव होने पर बताएगा।")
                    } else {
                        Ui.t(lang, "Record the next one in the same spot with the machine running normally.",
                            "मशीन के सामान्य रूप से चलते समय उसी जगह अगली जाँच रिकॉर्ड करें।")
                    },
                )
            }
            is ResultUi.Scored -> {
                val e = Explainer.explain(result.record, lang)
                StatusBadge(result.record.status, lang)
                Text(e.headline, style = MaterialTheme.typography.headlineSmall)
                e.lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text(e.footer, style = MaterialTheme.typography.bodySmall)
            }
            is ResultUi.Rejected -> {
                Text(Ui.t(lang, "That check could not be used", "यह जाँच इस्तेमाल नहीं हो सकी"), style = MaterialTheme.typography.headlineMedium)
                // Say which channel had the problem: the advice for the sound is not the advice for the vibration.
                Explainer.visibleProblems(result.problems).forEach { p ->
                    val prefix = p.channel?.let { Explainer.channelName(it, lang) + ": " }.orEmpty()
                    Text(prefix + Explainer.problemText(p.code, lang, p.channel), style = MaterialTheme.typography.bodyLarge)
                }
                Text(Ui.t(lang, "Nothing was saved. Try again.", "कुछ भी सहेजा नहीं गया। फिर से कोशिश करें।"))
            }
            is ResultUi.Failed -> {
                Text(Ui.t(lang, "Something went wrong", "कुछ गड़बड़ हो गई"), style = MaterialTheme.typography.headlineMedium)
                Text(Ui.t(lang, "The check could not be completed. Try again.", "जाँच पूरी नहीं हो सकी। फिर से कोशिश करें।"))
                Text(result.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        // Repeating the check cannot fix a phone whose sensors are too slow, so do not offer it.
        val retryHelps = result is ResultUi.Failed ||
            (result is ResultUi.Rejected && result.problems.none { it.code == ProblemCode.UNSUPPORTED_DEVICE })
        if (retryHelps) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    // The permission may have been switched off since the last check: ask again where the prompt lives.
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        c.startCheck(machineId)
                    } else {
                        // A permission that was denied in Settings cannot be asked for again in the app: go there.
                        c.tell(Ui.t(lang, "The microphone permission is off. Turn it on under Permissions, then come back and start the check.",
                            "माइक्रोफ़ोन की अनुमति बंद है। अनुमतियाँ में उसे चालू करें, फिर लौटकर जाँच शुरू करें।"))
                        c.open(Screen.MachineDetail(machineId))
                        openAppSettings(context)
                    }
                },
            ) {
                Text(Ui.t(lang, "Try again", "फिर से कोशिश करें"))
            }
        }
        if (result is ResultUi.Scored) {
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { c.shareReport(machineId) }) {
                Text(Ui.t(lang, "Share health record", "स्वास्थ्य रिकॉर्ड साझा करें"))
            }
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { c.open(Screen.MachineDetail(machineId)) }) {
            Text(Ui.t(lang, "Done", "हो गया"))
        }
    }
}
