package app.kaan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import app.kaan.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceStrength
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.ui.components.ChangeBars
import app.kaan.ui.components.ExampleChip
import app.kaan.ui.components.KCard
import app.kaan.ui.components.MenuAction
import app.kaan.ui.components.PlacementIllustration
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.StatusHero
import app.kaan.ui.components.TextAction
import app.kaan.ui.motion.LocalReduceMotion
import app.kaan.ui.motion.Motion
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.forScript
import app.kaan.ui.voice.LearningPrint
import app.kaan.ui.voice.VoiceShapes

/** The learning picture: shorter while its lines are only dashed, taller once real ones are drawn. */
private val EMPTY_LEARNING_HEIGHT = 128.dp
private val LEARNING_HEIGHT = 176.dp

/** The history list is drawn in a plain column, so it shows only the newest rows. */
private const val HISTORY_ROWS = 30

/** The machine heading wraps to this many lines and then ends in an ellipsis, so a very long saved name cannot fill the screen. */
private const val NAME_HEADING_MAX_LINES = 3

/** The newest rows rise in one after another; the fifth row and every row after it rise together. */

/**
 * Shows [content] while [visible]. It opens and fades in over [Motion.ENTER_MS] and closes the same way over
 * [Motion.EXIT_MS], so what is below it slides instead of jumping. A block that is already visible when the screen
 * opens has no entrance, a block that has closed is left out of the column (it adds no gap), and with animations
 * off it simply appears and disappears. The content is composed, with its semantics, from the first frame of an
 * entrance: only size and opacity animate.
 */
@Composable
private fun Appearing(visible: Boolean, content: @Composable () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val shown = remember { MutableTransitionState(visible) }
    shown.targetState = visible
    if (!shown.currentState && !shown.targetState) return
    AnimatedVisibility(
        visibleState = shown,
        enter = if (reduceMotion) EnterTransition.None else opening(),
        exit = if (reduceMotion) ExitTransition.None else closing(),
    ) { content() }
}

private fun opening(): EnterTransition =
    expandVertically(tween(Motion.ENTER_MS, easing = Motion.Enter), expandFrom = Alignment.Top) +
        fadeIn(tween(Motion.ENTER_MS, easing = Motion.Enter))

private fun closing(): ExitTransition =
    shrinkVertically(tween(Motion.EXIT_MS, easing = Motion.Exit), shrinkTowards = Alignment.Top) +
        fadeOut(tween(Motion.EXIT_MS, easing = Motion.Exit))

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
    var micAllowedHint by remember { mutableStateOf(false) }
    // The button that asks for the microphone is pinned at the bottom, but the card that answers it is at the top of a
    // page that may be scrolled down. Counting the answers gives ScreenFrame a new scrollKey each time, which starts
    // the page again at the top, so the card is in view and a sighted user sees that the tap did something.
    var permissionAnswers by remember { mutableIntStateOf(0) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        // The user is still holding the phone to tap Allow, so a countdown must not start by itself and a
        // dialog would cost an extra tap: show a card on this screen and wait for the next tap on the button.
        micAllowedHint = granted
        permissionAnswers += 1
    }

    // The microphone is asked for here, at the moment it is needed, not when the app opens.
    fun begin() {
        micAllowedHint = false
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) c.startCheck(machineId) else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    ScreenFrame(
        title = Ui.t(lang, "Machine", "मशीन"),
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        onBack = { c.open(Screen.MachineList) },
        backLabel = Ui.t(lang, "Back to machines", "मशीनों की सूची पर वापस"),
        menu = machineMenu(c, machine, lang, onRelearn = { confirmRelearn = true }, onDelete = { confirmDelete = true }),
        scrollKey = permissionAnswers,
        bottomBar = {
            when {
                machine.isSample -> PrimaryButton(Ui.t(lang, "Add your own machine", "अपनी मशीन जोड़ें"), onClick = c::requestAddMachine)
                !machine.baselineComplete -> PrimaryButton(
                    recordNormalLabel(machine, lang),
                    onClick = ::begin,
                )
                else -> PrimaryButton(checkNowLabel(lang), onClick = ::begin)
            }
        },
    ) {
        // The name is content, not top-bar text, so a long name wraps instead of being cut off by the language switch.
        // It stops at NAME_HEADING_MAX_LINES lines: a name saved before the length limit existed cannot take the whole screen
        // (a screen reader still reads all of it).
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val name = Ui.machineName(machine, lang)
            Text(
                name,
                style = MaterialTheme.typography.headlineMedium.forScript(name),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = NAME_HEADING_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                Ui.kindName(machine.kind, lang),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // First, where it cannot be missed: the record button is at the bottom and this is why it seemed to do nothing.
        Appearing(visible = permissionDenied) { PermissionNeeded(lang) { openAppSettings(context) } }
        // Gone as soon as a check starts or the user leaves this screen (the state lives with the screen).
        Appearing(visible = micAllowedHint && !permissionDenied) { MicAllowedCard(micAllowedMessage(machine, lang)) }
        Appearing(visible = machine.isSample) { SampleBanner(lang) }

        // The learning card opens when "Learn normal again" starts over; the result takes its place with no entrance of its own.
        Appearing(visible = !machine.baselineComplete) { LearningCard(machine, lang) }
        // Both cards use the same opening and closing, so 'Learn normal again' swaps them without the page below jumping.
        Appearing(visible = machine.baselineComplete) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) { LatestResult(machine, lang) }
        }

        if (machine.currentChecks.size >= 2) {
            SectionTitle(Ui.t(lang, "Trend", "रुझान"))
            KCard { TrendChart(machine.currentChecks, lang) }
        }
        if (machine.checks.isNotEmpty()) History(machine, lang)
    }

    if (confirmRelearn) {
        RelearnDialog(
            lang = lang,
            onConfirm = { confirmRelearn = false; c.resetBaseline(machineId) },
            onDismiss = { confirmRelearn = false },
        )
    }

    if (confirmDelete) {
        DeleteDialog(
            machine = machine,
            lang = lang,
            onConfirm = { confirmDelete = false; c.deleteMachine(machineId) },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** The three-dot menu. Delete comes last and is marked destructive. */
private fun machineMenu(c: AppController, machine: Machine, lang: Language, onRelearn: () -> Unit, onDelete: () -> Unit): List<MenuAction> = buildList {
    if (!machine.isSample && machine.baselineChecks > 0) {
        add(MenuAction(Ui.t(lang, "Learn normal again", "सामान्य स्थिति फिर से सिखाएँ"), onClick = onRelearn))
    }
    // Only a check scored against the current normal can be shared: after "Learn normal again" the old ones are history.
    if (!machine.isSample && machine.currentCheck != null) {
        add(MenuAction(Ui.t(lang, "Share check record", "जाँच का रिकॉर्ड साझा करें")) { c.shareReport(machine.id) })
    }
    add(MenuAction(Ui.t(lang, "About and limits", "जानकारी और सीमाएँ")) { c.open(Screen.About) })
    add(MenuAction(Ui.t(lang, "Delete this machine", "यह मशीन हटाएँ"), destructive = true, onClick = onDelete))
}

/** The label of the one button while Kaan is still learning this machine's normal. Also used to tell the user which button to tap. */
private fun recordNormalLabel(machine: Machine, lang: Language): String {
    val next = machine.baselineChecks + 1
    return Ui.t(
        lang,
        "Record normal check $next of ${CheckEngine.BASELINE_CHECKS}",
        "सामान्य जाँच $next / ${CheckEngine.BASELINE_CHECKS} रिकॉर्ड करें",
    )
}

/** The label of the one button once the machine's normal is learned. Also used to tell the user which button to tap. */
private fun checkNowLabel(lang: Language): String = Ui.t(lang, "Check now (30 seconds)", "अभी जाँचें (30 सेकंड)")

/**
 * Shown after the microphone is allowed for the first time: names the button to tap once the phone is in
 * place. It says "allowed", not "on", because nothing is recording until that button is tapped.
 */
private fun micAllowedMessage(machine: Machine, lang: Language): String {
    val button = if (machine.baselineComplete) checkNowLabel(lang) else recordNormalLabel(machine, lang)
    return Ui.t(
        lang,
        "Microphone allowed. Place the phone on the machine, then tap $button.",
        "माइक्रोफ़ोन की अनुमति मिल गई। फ़ोन को मशीन पर रखें, फिर $button दबाएँ।",
    )
}

/**
 * A polite live region with no button and no countdown: the card appears after the permission prompt, so a
 * screen reader must say it without being asked, and it costs no extra tap (a dialog would).
 */
@Composable
private fun MicAllowedCard(text: String) {
    KCard(modifier = Modifier.announce()) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun RelearnDialog(lang: Language, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                Ui.t(lang, "Learn normal again?", "सामान्य स्थिति फिर से सिखाएँ?"),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.asHeading(),
            )
        },
        text = {
            // Scrolls: at a large font on a small phone the text is taller than the dialog.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    Ui.t(lang, "Use this after a repair or if the first checks were taken in a different state. The history is kept; Kaan will ask for ${CheckEngine.BASELINE_CHECKS} new normal checks.",
                        "मरम्मत के बाद या पहली जाँचें किसी और स्थिति में ली गई हों तो यह करें। इतिहास बना रहेगा; Kaan ${CheckEngine.BASELINE_CHECKS} नई सामान्य जाँचें माँगेगा।"),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Start again", "फिर से शुरू करें"), style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Cancel", "रद्द करें"), style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

@Composable
private fun DeleteDialog(machine: Machine, lang: Language, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                Ui.t(lang, "Delete ${Ui.machineName(machine, lang)}?", "${Ui.machineName(machine, lang)} हटाएँ?"),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.asHeading(),
            )
        },
        text = {
            Text(
                Ui.t(lang, "Its learned normal and its history will be removed from this phone.", "इसकी सीखी हुई सामान्य स्थिति और इतिहास इस फ़ोन से हट जाएँगे।"),
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Delete", "हटाएँ"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Cancel", "रद्द करें"), style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

/**
 * Says, on the screen itself, that this machine is made-up data, in one line: an outlined EXAMPLE chip
 * and a short sentence. It is neutral on purpose, with no status shape or status colour, so nobody
 * mistakes it for a recording. A screen reader says the whole line as one item; the chip's own word is
 * left out of speech because the sentence already starts with "Example data".
 */
@Composable
private fun SampleBanner(lang: Language) {
    KCard {
        Row(
            modifier = Modifier.fillMaxWidth().mergedRow(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExampleChip(lang, Modifier.clearAndSetSemantics {})
            Text(
                Ui.t(lang, "Example data. It cannot be checked.", "उदाहरण का डेटा। इसकी जाँच नहीं हो सकती।"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
        // The one sentence that says what the example is for: without it the card is only a label.
        Text(
            Ui.t(lang, "This shows how Kaan reports a machine that slowly drifts away from its normal. Nothing here was recorded.",
                "यह दिखाता है कि अपनी सामान्य स्थिति से धीरे-धीरे दूर जाती मशीन की रिपोर्ट Kaan कैसे देता है। यहाँ कुछ भी रिकॉर्ड नहीं किया गया।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Before the baseline is complete: where the machine is in learning its normal, and how to take a good check. */
@Composable
private fun LearningCard(machine: Machine, lang: Language) {
    val total = CheckEngine.BASELINE_CHECKS
    KCard {
        Text(
            Ui.t(lang, "Teaching Kaan this machine's normal", "Kaan को इस मशीन की सामान्य स्थिति सिखा रहे हैं"),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LearningPrint(
            machine = machine,
            done = machine.baselineChecks,
            total = total,
            lang = lang,
            // Nothing recorded yet: three dashed lines need less room than three finished ones.
            height = if (machine.baselineChecks == 0) EMPTY_LEARNING_HEIGHT else LEARNING_HEIGHT,
            description = Ui.t(
                lang,
                "${machine.baselineChecks} of $total normal checks done",
                "$total में से ${machine.baselineChecks} सामान्य जाँचें हो चुकीं",
            ),
        )
        // The dots already say this aloud, so the same words are shown but not spoken a second time.
        Text(
            Ui.t(lang, "${machine.baselineChecks} of $total normal checks done.",
                "$total में से ${machine.baselineChecks} सामान्य जाँचें हो चुकीं।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(
            Ui.t(lang, "3 quick checks, about 2 minutes. After the third, Kaan can answer.",
                "3 छोटी जाँचें, करीब 2 मिनट। तीसरी के बाद Kaan जवाब दे सकेगा।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        PlacementIllustration(
            description = Ui.t(lang, "A phone lying flat on the body of a machine.", "मशीन की बॉडी पर सपाट रखा हुआ फ़ोन।"),
        )
        // This sentence stays here, in the app, and not in Explainer: the domain test forbids the word 'fault' there.
        Tip(Ui.t(lang, "Do this only when the machine sounds and feels as it usually does. If it was already faulty, Kaan cannot tell.",
            "यह तभी करें जब मशीन की आवाज़ और कंपन वैसे ही हों जैसे आम तौर पर रहते हैं। अगर उसमें पहले से कोई गड़बड़ी थी, तो Kaan यह नहीं बता सकता।"))
        Tip(Ui.t(lang, "Press the phone flat on the body. Mark the exact spot with tape and use it every time.",
            "फ़ोन को बॉडी पर सपाट दबाएँ। सही जगह टेप से निशान लगाएँ और हर बार वही जगह इस्तेमाल करें।"))
        Tip(Ui.t(lang, "Hold it steady for 30 seconds. The phone buzzes when recording starts and ends.",
            "30 सेकंड स्थिर रखें। रिकॉर्डिंग शुरू और ख़त्म होने पर फ़ोन वाइब्रेट होता है।"))
        Text(
            Ui.t(lang, "Kaan listens with the microphone and feels with the vibration sensor. Everything is analysed on this phone. The app has no internet access, and ordinary checks keep no sound recording.",
                "Kaan माइक्रोफ़ोन से सुनता और कंपन सेंसर से महसूस करता है। सब कुछ इसी फ़ोन पर जाँचा जाता है। ऐप में इंटरनेट नहीं है, और आम जाँचों में आवाज़ की रिकॉर्डिंग नहीं रखी जाती।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One tip: read as one item by a screen reader, with the drawn bullet left out (it would be spoken as "bullet"). Internal for the tests. */
@Composable
internal fun Tip(text: String) {
    Row(Modifier.mergedRow(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clearAndSetSemantics {})
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** After the baseline: the last answer first and large, then what changed. */
@Composable
private fun LatestResult(machine: Machine, lang: Language) {
    val last: CheckRecord? = machine.currentCheck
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
    val ago = Ui.ago(last.atEpochMs, lang)
    // The verdict reveal belongs to a fresh answer (the result screen); a machine screen the user comes back to
    // shows the same answer without replaying it.
    val voice = remember(machine) { VoiceShapes.of(machine, last) }
    StatusHero(
        status = last.status,
        lang = lang,
        detail = Ui.t(lang, "Checked $ago", "$ago जाँची गई"),
        reveal = false,
        voice = voice,
    )
    if (last.status == CheckStatus.WATCH || last.status == CheckStatus.CHANGED) {
        // The same sentence the result screen shows (a word and the number of checks it rests on, never a percentage);
        // it is null for a check saved before the evidence was kept, and then nothing is drawn.
        EvidenceStrength.line(last, lang)?.let { line ->
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        SectionTitle(Ui.t(lang, "What changed", "क्या बदला"))
        KCard { ChangeBars(last.notes, last.status, lang, animate = false) }
        Text(
            Explainer.footer(lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A polite live region: the card appears only after a tap, so a screen reader must say it without being asked. */
@Composable
private fun PermissionNeeded(lang: Language, onOpenSettings: () -> Unit) {
    KCard(modifier = Modifier.announce(), container = MaterialTheme.colorScheme.errorContainer) {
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
            // One item per check (word and date together), so 30 rows are 30 swipes and not 60.
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 2.dp).mergedRow(),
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
