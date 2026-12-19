package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.CheckPhase
import app.kaan.ResultUi
import app.kaan.Screen
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.ProblemCode
import app.kaan.ui.components.ChangeBars
import app.kaan.ui.components.KCard
import app.kaan.ui.components.LevelMeter
import app.kaan.ui.components.PlacementIllustration
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ProgressRing
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.StatusHero
import app.kaan.ui.components.StepDots
import app.kaan.ui.theme.statusPalette

/** After this many seconds a recording whose vibration never rose above [QUIET_VIBRATION_LEVEL] gets a gentle hint. */
private const val QUIET_HINT_AFTER_MS = 6_000L

/** On the 0 to 1 live scale, about the phone's own idle noise (see LiveLevel): nothing above this means no machine was felt. */
private const val QUIET_VIBRATION_LEVEL = 0.15f

@Composable
fun CheckingScreen(c: AppController, machineId: String, phase: CheckPhase) {
    val lang = c.language
    val name = c.machine(machineId)?.name ?: "Kaan"
    ScreenFrame(
        title = name,
        lang = lang,
        onToggleLanguage = null,
        bottomBar = {
            if (phase !is CheckPhase.Analysing) {
                SecondaryButton(Ui.t(lang, "Cancel", "रद्द करें"), onClick = { c.requestCancel() })
            }
        },
    ) {
        when (phase) {
            is CheckPhase.GetReady -> GetReady(phase, lang)
            is CheckPhase.Recording -> Recording(phase, lang)
            CheckPhase.Analysing -> Analysing(lang)
        }
    }
}

@Composable
private fun GetReady(phase: CheckPhase.GetReady, lang: Language) {
    Text(
        Ui.t(lang, "Get ready", "तैयार हो जाएँ"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    PlacementIllustration(
        description = Ui.t(lang, "A phone lying flat on the body of a machine.", "मशीन की बॉडी पर सपाट रखा हुआ फ़ोन।"),
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val total = AppController.PRE_ROLL_SECONDS
        ProgressRing(
            progress = (total - phase.secondsLeft + 1).toFloat() / total,
            size = 180.dp,
            description = Ui.t(lang, "Recording starts in ${phase.secondsLeft} seconds", "रिकॉर्डिंग ${phase.secondsLeft} सेकंड में शुरू होगी"),
        ) {
            Text("${phase.secondsLeft}", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    Text(
        Ui.t(lang, "Press the phone flat on the machine body, on your marked spot. It buzzes when recording starts.",
            "फ़ोन को मशीन की बॉडी पर अपनी चिह्नित जगह पर सपाट दबाएँ। रिकॉर्डिंग शुरू होने पर यह कंपन करेगा।"),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Recording(phase: CheckPhase.Recording, lang: Language) {
    // The highest vibration seen so far, so the hint below does not flicker with every sample.
    var peak by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(phase.vibration) { if (phase.vibration > peak) peak = phase.vibration }

    val seconds = (phase.elapsedMs / 1000).toInt()
    val totalSeconds = (phase.totalMs / 1000).toInt()
    Text(
        Ui.t(lang, "Recording. Hold steady.", "रिकॉर्डिंग हो रही है। स्थिर रखें।"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ProgressRing(
            progress = (phase.elapsedMs.toFloat() / phase.totalMs).coerceIn(0f, 1f),
            description = Ui.t(lang, "Recording: $seconds of $totalSeconds seconds", "रिकॉर्डिंग: $totalSeconds में से $seconds सेकंड"),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$seconds", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    Ui.t(lang, "of $totalSeconds seconds", "$totalSeconds सेकंड में से"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    KCard {
        Text(
            Ui.t(lang, "What Kaan feels and hears now", "Kaan अभी क्या महसूस और सुन रहा है"),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MeterRow(Ui.t(lang, "Vibration", "कंपन"), phase.vibration)
        MeterRow(Ui.t(lang, "Sound", "आवाज़"), phase.sound)
    }
    if (phase.elapsedMs >= QUIET_HINT_AFTER_MS && peak < QUIET_VIBRATION_LEVEL) {
        // A hint, not an error: the amber of "a little different", never the red of a failure.
        val hint = statusPalette(CheckStatus.WATCH)
        KCard(container = hint.container) {
            Text(
                Ui.t(lang, "Very little vibration so far. Is the machine running, and is the phone pressed flat on its body?",
                    "अब तक बहुत कम कंपन मिला है। क्या मशीन चल रही है और फ़ोन उसकी बॉडी पर सपाट दबा है?"),
                style = MaterialTheme.typography.bodyMedium,
                color = hint.onContainer,
            )
        }
    }
    Text(
        Ui.t(lang, "Keep this screen open. Recording stops if you leave the app.", "यह स्क्रीन खुली रखें। ऐप छोड़ने पर रिकॉर्डिंग रुक जाती है।"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MeterRow(label: String, level: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        LevelMeter(level)
    }
}

@Composable
private fun Analysing(lang: Language) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            Ui.t(lang, "Analysing on this phone", "इस फ़ोन पर विश्लेषण हो रहा है"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        CircularProgressIndicator(Modifier.size(72.dp), strokeWidth = 8.dp)
        Text(
            Ui.t(lang, "This takes a few seconds. Nothing leaves the phone.", "इसमें कुछ सेकंड लगते हैं। कुछ भी फ़ोन से बाहर नहीं जाता।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ResultScreen(c: AppController, machineId: String, result: ResultUi) {
    val lang = c.language
    val context = LocalContext.current
    val name = c.machine(machineId)?.name ?: "Kaan"

    // One short tap when the answer arrives. CONFIRM and REJECT exist from Android 11; older phones simply skip it.
    val view = LocalView.current
    LaunchedEffect(result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bad = result is ResultUi.Rejected || result is ResultUi.Failed
            view.performHapticFeedback(if (bad) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CONFIRM)
        }
    }

    // Repeating the check cannot fix a phone whose sensors are too slow, so do not offer it.
    val retryHelps = result is ResultUi.Failed ||
        (result is ResultUi.Rejected && result.problems.none { it.code == ProblemCode.UNSUPPORTED_DEVICE })

    ScreenFrame(
        title = Ui.t(lang, "Check result", "जाँच का नतीजा"),
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        onBack = { c.open(Screen.MachineDetail(machineId)) },
        backLabel = Ui.t(lang, "Back to the machine", "मशीन पर वापस"),
        bottomBar = {
            if (retryHelps) {
                PrimaryButton(Ui.t(lang, "Try again", "फिर से कोशिश करें"), onClick = {
                    // The permission may have been switched off since the last check: ask again where the prompt lives.
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        c.startCheck(machineId)
                    } else {
                        // A permission denied in Settings cannot be asked for again in the app: go there.
                        c.tell(Ui.t(lang, "The microphone permission is off. Turn it on under Permissions, then come back and start the check.",
                            "माइक्रोफ़ोन की अनुमति बंद है। अनुमतियाँ में उसे चालू करें, फिर लौटकर जाँच शुरू करें।"))
                        c.open(Screen.MachineDetail(machineId))
                        openAppSettings(context)
                    }
                })
                SecondaryButton(Ui.t(lang, "Back to the machine", "मशीन पर वापस"), onClick = { c.open(Screen.MachineDetail(machineId)) })
            } else {
                PrimaryButton(Ui.t(lang, "Done", "हो गया"), onClick = { c.open(Screen.MachineDetail(machineId)) })
                if (result is ResultUi.Scored) {
                    SecondaryButton(Ui.t(lang, "Share health record", "स्वास्थ्य रिकॉर्ड साझा करें"), onClick = { c.shareReport(machineId) })
                }
            }
        },
    ) {
        Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (result) {
            is ResultUi.BaselineSaved -> BaselineSaved(result, lang)
            is ResultUi.Scored -> Scored(result, lang)
            is ResultUi.Rejected -> Rejected(result, lang)
            is ResultUi.Failed -> Failed(result, lang)
        }
    }
}

@Composable
private fun BaselineSaved(result: ResultUi.BaselineSaved, lang: Language) {
    val done = result.have >= result.need
    KCard(container = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            Ui.t(lang, "Healthy check saved", "सही जाँच सहेजी गई"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        StepDots(done = result.have, total = result.need)
        Text(
            Ui.t(lang, "${result.have} of ${result.need} done.", "${result.need} में से ${result.have} पूरी।"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
    Text(
        if (done) {
            Ui.t(lang, "Kaan now knows this machine's normal. From the next check it will tell you when something changes.",
                "Kaan अब इस मशीन की सामान्य स्थिति जानता है। अगली जाँच से वह बदलाव होने पर बताएगा।")
        } else {
            Ui.t(lang, "Record the next one in the same spot with the machine running normally.",
                "मशीन के सामान्य रूप से चलते समय उसी जगह अगली जाँच रिकॉर्ड करें।")
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Scored(result: ResultUi.Scored, lang: Language) {
    val record = result.record
    val e = Explainer.explain(record, lang)
    StatusHero(status = record.status, lang = lang, headline = e.headline, detail = null)

    if (record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED) {
        SectionTitle(Ui.t(lang, "What changed", "क्या बदला"))
        KCard { ChangeBars(record.notes, lang) }
    }
    if (e.adviceLines.isNotEmpty()) {
        KCard {
            e.adviceLines.forEach {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    if (record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED) {
        // One odd check is not a trend: ask for a repeat before anyone acts, which keeps false alarms cheap.
        KCard(container = MaterialTheme.colorScheme.surfaceVariant) {
            Text(
                Ui.t(lang, "Not sure? Check again in a few minutes, holding the phone the same way. One odd check is not a trend.",
                    "पक्का नहीं? कुछ मिनट बाद फ़ोन को उसी तरह पकड़कर फिर जाँचें। एक अलग जाँच रुझान नहीं होती।"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Text(e.footer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        Ui.t(lang, "Kaan can raise false alarms and can miss real problems. Your own ears and a mechanic's check come first.",
            "Kaan झूठा अलार्म दे सकता है और असली समस्या चूक भी सकता है। आपके अपने कान और मैकेनिक की जाँच पहले आती है।"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Rejected(result: ResultUi.Rejected, lang: Language) {
    KCard(container = MaterialTheme.colorScheme.errorContainer) {
        Text(
            Ui.t(lang, "That check could not be used", "यह जाँच इस्तेमाल नहीं हो सकी"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        // Say which channel had the problem: the advice for the sound is not the advice for the vibration.
        Explainer.visibleProblems(result.problems).forEach { p ->
            val prefix = p.channel?.let { Explainer.channelName(it, lang) + ": " }.orEmpty()
            Text(
                prefix + Explainer.problemText(p.code, lang, p.channel),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
    Text(
        Ui.t(lang, "Nothing was saved.", "कुछ भी सहेजा नहीं गया।"),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Failed(result: ResultUi.Failed, lang: Language) {
    KCard(container = MaterialTheme.colorScheme.errorContainer) {
        Text(
            Ui.t(lang, "Something went wrong", "कुछ गड़बड़ हो गई"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(
            Ui.t(lang, "The check could not be completed. Try again.", "जाँच पूरी नहीं हो सकी। फिर से कोशिश करें।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(result.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}
