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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.CheckPhase
import app.kaan.ResultUi
import app.kaan.Screen
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceStrength
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.LevelReading
import app.kaan.domain.ProblemCode
import app.kaan.domain.QuietHint
import app.kaan.ui.components.CappedFontScale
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
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.statusPalette

/** After this many seconds a recording whose vibration has stayed under the gate's line for the last few seconds gets a gentle hint. */
private const val QUIET_HINT_AFTER_MS = 6_000L

@Composable
fun CheckingScreen(c: AppController, machineId: String, phase: CheckPhase) {
    val lang = c.language
    val name = c.machine(machineId)?.name ?: "Kaan"
    ScreenFrame(
        title = name,
        lang = lang,
        onToggleLanguage = null,
        // While analysing there is nothing to press, so no bar at all rather than an empty one.
        bottomBar = if (phase is CheckPhase.Analysing) {
            null
        } else {
            { SecondaryButton(Ui.t(lang, "Cancel", "रद्द करें"), onClick = { c.requestCancel() }) }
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
        val size = ringSize(0.22f)
        ProgressRing(
            progress = (total - phase.secondsLeft + 1).toFloat() / total,
            size = size,
            description = Ui.t(lang, "Recording starts in ${phase.secondsLeft} seconds", "रिकॉर्डिंग ${phase.secondsLeft} सेकंड में शुरू होगी"),
        ) {
            Text("${phase.secondsLeft}", style = TextStyle(fontSize = ringDigitSize(size), fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
    }
    Text(
        Ui.t(lang, "Press the phone flat on the machine body, on your marked spot. It buzzes when recording starts.",
            "फ़ोन को मशीन की बॉडी पर अपनी चिह्नित जगह पर सपाट दबाएँ। रिकॉर्डिंग शुरू होने पर फ़ोन वाइब्रेट होगा।"),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Recording(phase: CheckPhase.Recording, lang: Language) {
    // The last few seconds of the live vibration level. The hint is about what the phone feels now: a "highest so far"
    // would be switched off for good by one early bump (the start buzz, a hand settling the phone).
    var readings by remember { mutableStateOf(emptyList<LevelReading>()) }
    LaunchedEffect(phase.elapsedMs) { readings = QuietHint.withReading(readings, LevelReading(phase.elapsedMs, phase.vibration)) }

    val seconds = (phase.elapsedMs / 1000).toInt()
    val totalSeconds = (phase.totalMs / 1000).toInt()
    Text(
        Ui.t(lang, "Recording. Hold steady.", "रिकॉर्डिंग हो रही है। स्थिर रखें।"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Sized to the screen: the meters and the hint below must be visible without scrolling, because the phone is pressed on a machine.
        val size = ringSize(0.27f)
        ProgressRing(
            progress = (phase.elapsedMs.toFloat() / phase.totalMs).coerceIn(0f, 1f),
            size = size,
            description = Ui.t(lang, "Recording: $seconds of $totalSeconds seconds", "रिकॉर्डिंग: $totalSeconds में से $seconds सेकंड"),
        ) {
            // The ring has a fixed size, so its text must not grow with the system font (it spills over the ring at 200%).
            CappedFontScale(1.0f) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$seconds", style = TextStyle(fontSize = ringDigitSize(size), fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                    Text(
                        Ui.t(lang, "of $totalSeconds seconds", "$totalSeconds सेकंड में से"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
    // The same line the quality gate uses to refuse "no machine signal" while learning (LiveLevel.CLEAR_VIBRATION).
    if (phase.elapsedMs >= QUIET_HINT_AFTER_MS && QuietHint.isQuiet(readings, phase.elapsedMs)) {
        // A hint, not an error: the amber of "a little different", never the red of a failure.
        val hint = statusPalette(CheckStatus.WATCH)
        // Announced to a screen reader when it appears: the user cannot look away from the machine to find it.
        KCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, container = hint.container) {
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
        LevelMeter(level, description = label)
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

    // Repeating the check cannot fix a phone whose sensors are too slow, so do not offer it. "No machine signal"
    // tells the user to try again, so that result offers the button too (and no health record to share).
    val retryHelps = result is ResultUi.Failed ||
        (result is ResultUi.Rejected && result.problems.none { it.code == ProblemCode.UNSUPPORTED_DEVICE }) ||
        (result is ResultUi.Scored && result.record.status == CheckStatus.SIGNAL_LOST)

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
                            "माइक्रोफ़ोन की अनुमति बंद है। अनुमतियों में उसे चालू करें, फिर लौटकर जाँच शुरू करें।"))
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
        // The answer is the point of this screen. A screen reader user cannot see it appear, so it is announced
        // when it does (the haptic tap above is no use to them).
        Column(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            when (result) {
                is ResultUi.BaselineSaved -> BaselineSaved(result, lang)
                is ResultUi.Scored -> Scored(result, lang)
                is ResultUi.Rejected -> Rejected(result, lang)
                is ResultUi.Failed -> Failed(result, lang)
            }
        }
    }
}

@Composable
private fun BaselineSaved(result: ResultUi.BaselineSaved, lang: Language) {
    val done = result.have >= result.need
    KCard(container = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            Ui.t(lang, "Healthy check saved", "ठीक-ठाक जाँच सहेजी गई"),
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
            if (record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED) {
                // The "look first" pointers come from the frequency range alone. Say so, so they are not read as a finding.
                Text(
                    Ui.t(lang, "These are only places to look first, guessed from the frequency. They are not a finding.",
                        "ये सिर्फ़ पहले देखने की जगहें हैं, आवृत्ति से लगाया अंदाज़ा। ये कोई पक्का नतीजा नहीं हैं।"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED) {
        // One odd check is not a trend: ask for a repeat before anyone acts, which keeps false alarms cheap.
        KCard(container = MaterialTheme.colorScheme.surfaceVariant) {
            // How much evidence there is, as a word with the number it rests on; never a percentage.
            EvidenceStrength.line(record, lang)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                Explainer.repeatAdvice(lang),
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
        // The reason comes from the phone's system in English; label it so a Hindi reader knows what it is.
        Text(
            Ui.t(lang, "Technical detail:", "तकनीकी जानकारी (अंग्रेज़ी में):") + " " + result.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

private val MIN_RING = 140.dp
private val MAX_RING = 220.dp

/** A ring sized to the screen: the recording screen has to fit its ring, two meters and a hint on a small phone. */
@Composable
private fun ringSize(heightFraction: Float): Dp =
    (LocalConfiguration.current.screenHeightDp * heightFraction).dp.coerceIn(MIN_RING, MAX_RING)

/** The ring's digit is sized from the ring, not from the system font, so it stays inside the ring at a very large font. */
@Composable
private fun ringDigitSize(ring: Dp): TextUnit = with(LocalDensity.current) { (ring * 0.4f).toSp() }
