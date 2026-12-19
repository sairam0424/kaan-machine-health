package app.kaan.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.CheckPhase
import app.kaan.ResultUi
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.Problem
import app.kaan.domain.ProblemCode
import app.kaan.ui.components.ChangeBars
import app.kaan.ui.components.KCard
import app.kaan.ui.components.LevelMeter
import app.kaan.ui.components.MeterWord
import app.kaan.ui.components.PlacementIllustration
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ProgressRing
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.StatusHero
import app.kaan.ui.components.StepDots
import app.kaan.ui.components.TextAction
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.statusPalette
import kotlin.math.roundToInt

/** After this many seconds a recording whose vibration never rose above [QUIET_VIBRATION_LEVEL] gets a gentle hint. */
private const val QUIET_HINT_AFTER_MS = 6_000L

/**
 * On the 0 to 1 live scale, about the phone's own idle noise (see LiveLevel): nothing above this means no machine was felt.
 * It places the tick and picks the word beside the vibration bar. It is a display cue for the person watching,
 * not a decision: the check itself is judged on the whole recording.
 */
private const val QUIET_VIBRATION_LEVEL = 0.15f

/** The "seconds done" line changes only this often, so a screen reader is not made to read every second. */
private const val MILESTONE_SECONDS = 10

/** A Rejected headline longer than this many words is shortened or replaced by the plain one; the full text sits under "More details". */
private const val HEADLINE_MAX_WORDS = 12
private const val HEADLINE_MIN_WORDS = 3

private const val SENTENCE_ENDINGS = ".?!।"
private const val PERCENT_SCALE = 100
private val REJECTED_GLYPH_SIZE = 48.dp
private val SPINNER_SIZE = 72.dp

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
    // The headline text never changes during the countdown, so it is announced once, when this phase starts.
    Text(
        Ui.t(lang, "Get ready", "तैयार हो जाएँ"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.asAnnouncedHeading(),
    )
    PlacementIllustration(
        description = Ui.t(lang, "A phone lying flat on the body of a machine.", "मशीन की बॉडी पर सपाट रखा हुआ फ़ोन।"),
    )
    SafetyCaution(lang)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val total = phase.totalSeconds.coerceAtLeast(1)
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

/** One short safety line, shown before the phone is pressed on a running machine. */
@Composable
private fun SafetyCaution(lang: Language) {
    Text(
        Ui.t(lang, "Press the phone only on a part that is still and cool. Stay clear of moving parts.",
            "फ़ोन को ऐसी जगह दबाएँ जो स्थिर और ठंडी हो। घूमते हुए हिस्सों से दूर रहें।"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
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
        modifier = Modifier.asAnnouncedHeading(),
    )
    RecordingRing(phase, seconds, totalSeconds, lang)
    MilestoneLine(seconds, totalSeconds, lang)
    LiveMeters(phase, lang)
    if (phase.elapsedMs >= QUIET_HINT_AFTER_MS && peak < QUIET_VIBRATION_LEVEL) QuietHint(lang)
    Text(
        Ui.t(lang, "Keep this screen open. Recording stops if you leave the app.", "यह स्क्रीन खुली रखें। ऐप छोड़ने पर रिकॉर्डिंग रुक जाती है।"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The per-second ring: spoken as one item, never a live region (it would be read out every second). */
@Composable
private fun RecordingRing(phase: CheckPhase.Recording, seconds: Int, totalSeconds: Int, lang: Language) {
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
}

/**
 * Progress in whole tens of seconds ("10 seconds done, 20 to go"). The text changes only every
 * [MILESTONE_SECONDS], so announcing it politely is safe; the ring above it changes every second and is not announced.
 */
@Composable
private fun MilestoneLine(seconds: Int, totalSeconds: Int, lang: Language) {
    val done = (seconds / MILESTONE_SECONDS) * MILESTONE_SECONDS
    val left = (totalSeconds - done).coerceAtLeast(0)
    val text = if (done == 0) {
        Ui.t(lang, "$left seconds to go", "$left सेकंड बाकी")
    } else {
        Ui.t(lang, "$done seconds done, $left to go", "$done सेकंड पूरे, $left बाकी")
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().announce(),
    )
}

@Composable
private fun LiveMeters(phase: CheckPhase.Recording, lang: Language) {
    KCard {
        Text(
            Ui.t(lang, "What Kaan feels and hears now", "Kaan अभी क्या महसूस और सुन रहा है"),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MeterRow(Ui.t(lang, "Vibration", "कंपन"), phase.vibration, lang, enoughFrom = QUIET_VIBRATION_LEVEL)
        // Sound has no tick and no word: LiveLevel scales it logarithmically between a quiet room and a loud
        // workshop, and no level on that scale means "enough sound" for every machine. Range semantics only.
        MeterRow(Ui.t(lang, "Sound", "आवाज़"), phase.sound, lang)
    }
}

/**
 * One meter read as one item: its label, its level and, when [enoughFrom] is given, a tick, a caption and a word
 * ("Too quiet" or "Enough") with a shape. The word says only whether the signal is strong enough to measure,
 * never how the machine is. It is spoken through the state description ("62 percent, Enough"), so its own text is hidden.
 */
@Composable
private fun MeterRow(label: String, level: Float, lang: Language, enoughFrom: Float? = null) {
    val percent = (level.coerceIn(0f, 1f) * PERCENT_SCALE).roundToInt()
    val percentText = Ui.t(lang, "$percent percent", "$percent प्रतिशत")
    val isEnough = enoughFrom != null && level >= enoughFrom
    val word = if (enoughFrom == null) null else if (isEnough) Ui.t(lang, "Enough", "काफ़ी") else Ui.t(lang, "Too quiet", "बहुत धीमा")
    Column(Modifier.mergedRow(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (word != null) MeterWord(isEnough, word, Modifier.clearAndSetSemantics {})
        }
        LevelMeter(level, markAt = enoughFrom, stateDescription = word?.let { "$percentText, $it" })
        if (enoughFrom != null) EnoughCaption(enoughFrom, lang)
    }
}

/** A small caption that starts where the tick is: "enough" begins from here. Hidden from a screen reader (the state word says it). */
@Composable
private fun EnoughCaption(enoughFrom: Float, lang: Language) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Spacer(Modifier.weight(enoughFrom))
        Text(
            Ui.t(lang, "Enough from here", "यहाँ से काफ़ी"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f - enoughFrom),
        )
    }
}

@Composable
private fun QuietHint(lang: Language) {
    // A hint, not an error: the amber of "a little different", never the red of a failure.
    val hint = statusPalette(CheckStatus.WATCH)
    KCard(container = hint.container) {
        Text(
            Ui.t(lang, "Very little vibration so far. Is the machine running, and is the phone pressed flat on its body?",
                "अब तक बहुत कम कंपन मिला है। क्या मशीन चल रही है और फ़ोन उसकी बॉडी पर सपाट दबा है?"),
            style = MaterialTheme.typography.bodyMedium,
            color = hint.onContainer,
            modifier = Modifier.announce(),
        )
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
            modifier = Modifier.asAnnouncedHeading(),
        )
        // The headline names the state, so the endless spinner adds only noise for a screen reader.
        CircularProgressIndicator(Modifier.size(SPINNER_SIZE).clearAndSetSemantics {}, strokeWidth = 8.dp)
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
    val name = c.machine(machineId)?.name ?: "Kaan"
    ResultHaptic(result)
    ScreenFrame(
        title = Ui.t(lang, "Check result", "जाँच का नतीजा"),
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        onBack = { c.open(Screen.MachineDetail(machineId)) },
        backLabel = Ui.t(lang, "Back to the machine", "मशीन पर वापस"),
        bottomBar = { ResultActions(c, machineId, result, lang) },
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

/** One short tap when the answer arrives. CONFIRM and REJECT exist from Android 11; older phones simply skip it. */
@Composable
private fun ResultHaptic(result: ResultUi) {
    val view = LocalView.current
    LaunchedEffect(result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bad = result is ResultUi.Rejected || result is ResultUi.Failed
            view.performHapticFeedback(if (bad) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CONFIRM)
        }
    }
}

/**
 * Starts a check, but only while the microphone permission is still on. The permission may have been switched
 * off since the last check, and one denied in Settings cannot be asked for again in the app: go there instead.
 * Every "check again" button on this screen goes through here.
 */
private fun startCheckGuarded(c: AppController, machineId: String, context: Context, lang: Language) {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (granted) {
        c.startCheck(machineId)
        return
    }
    c.tell(Ui.t(lang, "The microphone permission is off. Turn it on under Permissions, then come back and start the check.",
        "माइक्रोफ़ोन की अनुमति बंद है। अनुमतियाँ में उसे चालू करें, फिर लौटकर जाँच शुरू करें।"))
    c.open(Screen.MachineDetail(machineId))
    openAppSettings(context)
}

/** Repeating the check cannot fix a phone whose sensors are too slow, so it is not offered for that. */
private fun isRetryUseful(result: ResultUi): Boolean = result is ResultUi.Failed ||
    (result is ResultUi.Rejected && result.problems.none { it.code == ProblemCode.UNSUPPORTED_DEVICE })

@Composable
private fun ResultActions(c: AppController, machineId: String, result: ResultUi, lang: Language) {
    val context = LocalContext.current
    val backToMachine = { c.open(Screen.MachineDetail(machineId)) }
    val checkAgain = { startCheckGuarded(c, machineId, context, lang) }
    val status = (result as? ResultUi.Scored)?.record?.status
    when {
        result is ResultUi.BaselineSaved ->
            BaselineActions(c.machine(machineId)?.baselineChecks ?: result.have, lang, checkAgain, backToMachine)
        status != null && status != CheckStatus.NORMAL ->
            FlaggedActions(lang, checkAgain, backToMachine) { c.shareReport(machineId) }
        isRetryUseful(result) -> {
            PrimaryButton(Ui.t(lang, "Try again", "फिर से कोशिश करें"), onClick = checkAgain)
            SecondaryButton(Ui.t(lang, "Back to the machine", "मशीन पर वापस"), onClick = backToMachine)
        }
        else -> {
            PrimaryButton(Ui.t(lang, "Done", "हो गया"), onClick = backToMachine)
            if (result is ResultUi.Scored) {
                SecondaryButton(Ui.t(lang, "Share check record", "जाँच का रिकॉर्ड साझा करें"), onClick = { c.shareReport(machineId) })
            }
        }
    }
}

/** While Kaan is still learning the machine's normal the next check is the one thing to do; after the last one it is a real check. */
@Composable
private fun BaselineActions(baselineChecks: Int, lang: Language, onCheck: () -> Unit, onDone: () -> Unit) {
    val need = CheckEngine.BASELINE_CHECKS
    val label = if (baselineChecks >= need) {
        Ui.t(lang, "Check the machine now", "अब मशीन की जाँच करें")
    } else {
        Ui.t(lang, "Record check ${baselineChecks + 1} of $need now", "जाँच ${baselineChecks + 1} / $need अभी रिकॉर्ड करें")
    }
    PrimaryButton(label, onClick = onCheck)
    SecondaryButton(Ui.t(lang, "Done for now", "अभी के लिए हो गया"), onClick = onDone)
}

/** A result that shows a change: checking again is the next step, because one odd check is not a trend. */
@Composable
private fun FlaggedActions(lang: Language, onCheckAgain: () -> Unit, onDone: () -> Unit, onShare: () -> Unit) {
    PrimaryButton(Ui.t(lang, "Check again", "फिर से जाँचें"), onClick = onCheckAgain)
    SecondaryButton(Ui.t(lang, "Done", "हो गया"), onClick = onDone)
    TextAction(Ui.t(lang, "Share check record", "जाँच का रिकॉर्ड साझा करें"), onClick = onShare)
}

@Composable
private fun BaselineSaved(result: ResultUi.BaselineSaved, lang: Language) {
    val isLearned = result.have >= result.need
    KCard(container = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            Ui.t(lang, "Normal check saved (${result.have} of ${result.need})", "सामान्य जाँच सहेजी गई (${result.need} में से ${result.have})"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.asAnnouncedHeading(),
        )
        StepDots(
            done = result.have,
            total = result.need,
            description = Ui.t(
                lang,
                "${result.have} of ${result.need} normal checks done",
                "${result.need} में से ${result.have} सामान्य जाँचें हो चुकीं",
            ),
        )
    }
    Text(
        if (isLearned) {
            Ui.t(lang, "Kaan now knows this machine's normal. From the next check it will tell you when something changes.",
                "Kaan अब इस मशीन की सामान्य स्थिति जानता है। अगली जाँच से वह बदलाव होने पर बताएगा।")
        } else {
            Ui.t(lang, "Record the next one in the same spot with the machine running normally.",
                "मशीन के सामान्य रूप से चलते समय उसी जगह अगली जाँच रिकॉर्ड करें।")
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    if (!isLearned) {
        Text(
            Ui.t(lang, "${result.need} quick checks, about 2 minutes. After the last one, Kaan can answer.",
                "${result.need} छोटी जाँचें, लगभग 2 मिनट। आख़िरी के बाद Kaan जवाब दे सकेगा।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Scored(result: ResultUi.Scored, lang: Language) {
    val record = result.record
    val e = Explainer.explain(record, lang)
    val isFlagged = record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED
    StatusHero(status = record.status, lang = lang, headline = e.headline, detail = null)

    if (isFlagged) {
        SectionTitle(Ui.t(lang, "What changed", "क्या बदला"))
        KCard { ChangeBars(record.notes, lang) }
    }
    // The general pointer has its own lighter card (and only for a clear change), so it never reads as a measured fact.
    val advice = e.adviceLines.filterNot { it == e.pointerLine }
    if (advice.isNotEmpty()) {
        KCard {
            advice.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
    if (record.status == CheckStatus.CHANGED) e.pointerLine?.let { PointerCard(it, lang) }
    if (isFlagged) RepeatCheckCard(lang)
    Text(e.footer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        Ui.t(lang, "Kaan can raise false alarms and can miss real problems. Your own ears and a mechanic's check come first.",
            "Kaan झूठा अलार्म दे सकता है और असली समस्या चूक भी सकता है। आपके अपने कान और मैकेनिक की जाँच पहले आती है।"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** "Look first at ..." is a guess keyed on a frequency range, so it is labelled as one and drawn quieter than the facts. */
@Composable
private fun PointerCard(pointer: String, lang: Language) {
    KCard {
        Text(
            Ui.t(lang, "A general place to start (a guess, not a finding about this machine)",
                "शुरू करने की एक आम जगह (अनुमान, इस मशीन के बारे में निष्कर्ष नहीं)"),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(pointer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One odd check is not a trend: ask for a repeat before anyone acts, which keeps false alarms cheap. */
@Composable
private fun RepeatCheckCard(lang: Language) {
    KCard(container = MaterialTheme.colorScheme.surfaceVariant) {
        Text(
            Ui.t(lang, "Check again now, holding the phone the same way. If it still shows a change, call a mechanic.",
                "अभी फिर से जाँचें, फ़ोन को पहले जैसा पकड़कर। फिर भी बदलाव दिखे तो मैकेनिक को बुलाएँ।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Rejected(result: ResultUi.Rejected, lang: Language) {
    val context = LocalContext.current
    // Duplicates are removed and a blocked microphone replaces the "could not feel it" line for that channel.
    val problems = Explainer.visibleProblems(result.problems)
    val headline = rejectedHeadline(problems, lang)
    val lines = problems.map { problemLine(it, lang) }
    RejectedCard(headline, lang)
    if (problems.any { it.code == ProblemCode.MICROPHONE_BLOCKED }) {
        SecondaryButton(
            Ui.t(lang, "Open microphone settings", "माइक्रोफ़ोन सेटिंग खोलें"),
            onClick = { openAppSettings(context) },
        )
    }
    if (lines.isNotEmpty() && (lines.size > 1 || lines.first() != headline)) MoreDetails(lines, lang)
}

/** One problem as the headline, an open ring (a check that gave nothing, not an alarm) and the plain fact that nothing was saved. */
@Composable
private fun RejectedCard(headline: String, lang: Language) {
    val palette = statusPalette(CheckStatus.SIGNAL_LOST)
    KCard(modifier = Modifier.mergedRow().asAnnouncedHeading(), container = palette.container) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusGlyph(CheckStatus.SIGNAL_LOST, size = REJECTED_GLYPH_SIZE)
            Text(
                headline,
                style = MaterialTheme.typography.headlineSmall,
                color = palette.onContainer,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            Ui.t(lang, "Nothing was saved.", "कुछ भी सहेजा नहीं गया।"),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onContainer,
        )
    }
}

/** The other problems and the long text, behind a 56 dp action. Plain show and hide: no animation. */
@Composable
private fun MoreDetails(lines: List<String>, lang: Language) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val state = if (isExpanded) Ui.t(lang, "Expanded", "खुला") else Ui.t(lang, "Collapsed", "बंद")
    TextAction(
        text = if (isExpanded) Ui.t(lang, "Hide details", "जानकारी छिपाएँ") else Ui.t(lang, "More details", "और जानकारी"),
        onClick = { isExpanded = !isExpanded },
        modifier = Modifier.semantics { stateDescription = state },
    )
    if (isExpanded) {
        KCard {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
}

/** Say which channel had the problem: the advice for the sound is not the advice for the vibration. */
private fun channelPrefix(problem: Problem, lang: Language): String =
    problem.channel?.let { Explainer.channelName(it, lang) + ": " }.orEmpty()

private fun problemLine(problem: Problem, lang: Language): String =
    channelPrefix(problem, lang) + Explainer.problemText(problem.code, lang, problem.channel)

/** The first visible problem as a short headline, or a plain fallback when it cannot be said in [HEADLINE_MAX_WORDS] words. */
private fun rejectedHeadline(problems: List<Problem>, lang: Language): String {
    val fallback = Ui.t(lang, "That check could not be used", "यह जाँच इस्तेमाल नहीं हो सकी")
    val first = problems.firstOrNull() ?: return fallback
    val headline = shortHeadline(Explainer.problemText(first.code, lang, first.channel)) ?: return fallback
    return channelPrefix(first, lang) + headline
}

/** The text's first sentence if it is short enough, else its first clause (up to a comma or bracket), else null. */
private fun shortHeadline(text: String): String? {
    val sentence = firstSentence(text)
    if (wordCount(sentence) <= HEADLINE_MAX_WORDS) return sentence
    val clause = sentence.substringBefore(',').substringBefore('(').trim()
    return clause.takeIf { it != sentence.trim() && wordCount(it) in HEADLINE_MIN_WORDS..HEADLINE_MAX_WORDS }
}

private fun firstSentence(text: String): String {
    val end = text.indexOfFirst { it in SENTENCE_ENDINGS }
    return if (end < 0) text else text.substring(0, end + 1)
}

private fun wordCount(text: String): Int = text.split(' ').count { it.isNotBlank() }

/** An English and a Hindi sentence for one known failure, so the card follows the language chosen now, not at failure time. */
private data class FailureText(val en: String, val hi: String)

/**
 * The two sentences AppController puts into [ResultUi.Failed]. A message that matches neither (for example if the
 * controller wording changes) is shown as it arrived, so nothing is lost.
 */
private val KNOWN_FAILURES = listOf(
    FailureText(
        "Something went wrong while checking. Nothing was saved. Please try again.",
        "जाँच के दौरान कुछ गड़बड़ हो गई। कुछ भी सहेजा नहीं गया। फिर से कोशिश करें।",
    ),
    FailureText(
        "Could not save the result. The phone storage may be full. Please try again.",
        "नतीजा सहेजा नहीं जा सका। हो सकता है फ़ोन की जगह भर गई हो। फिर से कोशिश करें।",
    ),
)

private fun failureMessage(message: String, lang: Language): String {
    val known = KNOWN_FAILURES.firstOrNull { it.en == message || it.hi == message } ?: return message
    return Ui.t(lang, known.en, known.hi)
}

@Composable
private fun Failed(result: ResultUi.Failed, lang: Language) {
    KCard(modifier = Modifier.mergedRow().asAnnouncedHeading(), container = MaterialTheme.colorScheme.errorContainer) {
        Text(
            Ui.t(lang, "Something went wrong", "कुछ गड़बड़ हो गई"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(
            failureMessage(result.message, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}
