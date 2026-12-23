package app.kaan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import app.kaan.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckStatus
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.HomeSummary
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.domain.MachineNames
import app.kaan.ui.components.Chevron
import app.kaan.ui.components.ExampleChip
import app.kaan.ui.components.KCard
import app.kaan.ui.components.KaanMark
import app.kaan.ui.components.MenuAction
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.TextAction
import app.kaan.ui.motion.enterRise
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.theme.forScript
import app.kaan.ui.theme.statusPalette
import app.kaan.ui.voice.VoicePrint
import app.kaan.ui.voice.VoiceShapes

private val SUMMARY_GLYPH_SIZE = 22.dp
private val TILE_SIZE = 52.dp
private val TILE_GLYPH_SIZE = 34.dp
private val CARD_PRINT_WIDTH = 124.dp
private val CARD_PRINT_HEIGHT = 50.dp
private val SAMPLE_BORDER_WIDTH = 2.dp
private val CHOICE_TICK_SIZE = 16.dp
private val CHOICE_TICK_INSET = 8.dp
private val CHOICE_LABEL_PADDING = 8.dp
private val STEP_CIRCLE_MIN_SIZE = 40.dp

/**
 * A name wraps to this many lines on a list card and then ends in an ellipsis; a screen reader still reads all of it.
 * Three lines, not two, so at a large text size two names that differ only at the end (a trailing number) still look different.
 */
private const val NAME_MAX_LINES = 3

/**
 * Entrance order, top to bottom. With machines, the summary is first and each card follows it by its place in the
 * list. On first run the hero comes first, then the steps one after another, then the closing note and the sample
 * button together: four steps in all, so the whole screen is in within about 370 ms.
 */
private const val HERO_RISE_INDEX = 0
private const val FIRST_STEP_RISE_INDEX = 1
private const val LAST_FIRST_RUN_RISE_INDEX = 3

/** Home order, most in need first. The example machine is always last. */
private const val RANK_CHANGED = 0
private const val RANK_WATCH = 1
private const val RANK_SIGNAL_LOST = 2
private const val RANK_LEARNING = 3
private const val RANK_NORMAL = 4
private const val RANK_SAMPLE = 5

private const val ARC_START_DEGREES = -90f
private const val FULL_TURN_DEGREES = 360f
private const val LEARNING_GAP_DEGREES = 30f
private const val LEARNING_STROKE_FRACTION = 0.14f

/** A still-to-come learning arc is this share as thick as a recorded one, so the two differ in shape too. */
private const val LEARNING_OPEN_STROKE_SHARE = 0.4f

/** The tick's three corners as fractions of its square, and how thick its line is. */
private val TICK_POINTS = listOf(0.14f to 0.54f, 0.40f to 0.80f, 0.86f to 0.22f)
private const val TICK_STROKE_FRACTION = 0.14f

@Composable
fun MachineListScreen(c: AppController) {
    val lang = c.language
    var adding by remember { mutableStateOf(false) }
    var choosingLook by remember { mutableStateOf(false) }
    val machines = c.machines
    // Another screen (the sample machine) asked to add a machine: open the dialog here, once.
    LaunchedEffect(c.addMachineRequested) {
        if (c.addMachineRequested) {
            adding = true
            c.addMachineRequestHandled()
        }
    }

    ScreenFrame(
        title = "Kaan",
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        isWordmark = true,
        menu = buildList {
            add(MenuAction(Ui.t(lang, "Appearance", "दिखावट")) { choosingLook = true })
            // With machines on file the sample is a menu item; on first run it is the link pinned under Add machine.
            if (machines.isNotEmpty() && machines.none { it.isSample }) {
                add(MenuAction(Ui.t(lang, "See a sample machine", "सैंपल मशीन देखें"), onClick = c::openSample))
            }
            add(MenuAction(Ui.t(lang, "About and limits", "जानकारी और सीमाएँ")) { c.open(Screen.About) })
            add(MenuAction(Ui.t(lang, "Field recording", "फ़ील्ड रिकॉर्डिंग")) { c.open(Screen.Lab) })
        },
        // Pinned here, not at the end of the list: with no machine at hand it is the only way in, so it must
        // be visible at every screen height and text size. It is the only thing pinned: one button, one job.
        bottomBar = {
            PrimaryButton(Ui.t(lang, "Add machine", "मशीन जोड़ें"), onClick = { adding = true })
            // On first run, with no machine at hand, the sample is the only other way in, so it stays pinned and in view at every
            // screen height and text size. Once there are machines it moves into the menu and the bar is one button.
            if (machines.isEmpty()) {
                TextAction(
                    Ui.t(lang, "See a sample machine", "सैंपल मशीन देखें"),
                    onClick = c::openSample,
                    modifier = Modifier.enterRise(LAST_FIRST_RUN_RISE_INDEX),
                )
            }
        },
    ) {
        if (c.unreadableFiles.isNotEmpty()) {
            KCard(container = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    unreadableMessage(c.unreadableFiles.size, lang),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (machines.isEmpty()) {
            EmptyHome(c, lang)
        } else {
            MachineList(c, machines, lang)
        }
    }

    if (choosingLook) {
        AppearanceDialog(lang, current = c.themeChoice, onPick = c::chooseTheme, onDismiss = { choosingLook = false })
    }

    if (adding) {
        AddMachineDialog(lang, onDismiss = { adding = false }) { name, kind ->
            val m = c.addMachine(name, kind)
            adding = false
            // When the machine could not be saved the user is told why (see AppController.notice).
            if (m != null) c.open(Screen.MachineDetail(m.id))
        }
    }
}

private fun unreadableMessage(count: Int, lang: Language): String = if (count == 1) {
    Ui.t(lang, "1 saved machine file could not be read.", "1 सहेजी गई मशीन फ़ाइल पढ़ी नहीं जा सकी।")
} else {
    Ui.t(lang, "$count saved machine files could not be read.", "$count सहेजी गई मशीन फ़ाइलें पढ़ी नहीं जा सकीं।")
}

/** The summary line, then every machine in the order of need. */
@Composable
private fun MachineList(c: AppController, machines: List<Machine>, lang: Language) {
    val ordered = remember(machines) { sortMachinesForHome(machines) }
    Summary(machines, lang)
    // The example is rebuilt each time it is opened, so it never ages into a stale, real-looking log.
    ordered.forEach { m -> MachineCard(m, lang) { if (m.isSample) c.openSample() else c.open(Screen.MachineDetail(m.id)) } }
}

/**
 * Real machines that changed come first (changed, then to watch, then not felt), then machines still
 * learning their normal, then machines that look normal. Within a group the machine checked longest ago
 * is first. The example machine is always last, so it can never be mistaken for a real alarm.
 */
internal fun sortMachinesForHome(machines: List<Machine>): List<Machine> =
    machines.sortedWith(compareBy<Machine>({ homeRank(it) }, { lastActivityMs(it) }))

private fun homeRank(machine: Machine): Int {
    if (machine.isSample) return RANK_SAMPLE
    if (!machine.baselineComplete) return RANK_LEARNING
    return when (machine.currentCheck?.status) {
        CheckStatus.CHANGED -> RANK_CHANGED
        CheckStatus.WATCH -> RANK_WATCH
        CheckStatus.SIGNAL_LOST -> RANK_SIGNAL_LOST
        CheckStatus.NORMAL -> RANK_NORMAL
        null -> RANK_LEARNING
    }
}

private fun lastActivityMs(machine: Machine): Long = machine.checks.lastOrNull()?.atEpochMs ?: machine.createdAtEpochMs

/**
 * The latest status of the worst flagged real machine in [machines] (changed, then to watch, then signal
 * lost), or null when none is flagged. It picks the shape of the summary glyph, so the line never draws the
 * "to watch" shape for a machine that changed. The rule lives in the domain (and is tested there, in CI).
 */
internal fun worstFlaggedStatus(machines: List<Machine>): CheckStatus? = HomeSummary.worstFlagged(machines)

/**
 * How many machines, and how many need a look: the first thing the owner of several machines wants. After the sentence
 * come the flagged states as a shape and a number, worst first, so "2 to look at" can be read as "one changed, one to watch".
 */
@Composable
private fun Summary(machines: List<Machine>, lang: Language) {
    val real = machines.filterNot { it.isSample }
    val counts = SUMMARY_STATES.map { status ->
        status to real.count { it.baselineComplete && it.currentCheck?.status == status }
    }.filter { it.second > 0 }
    // Wraps: at a large text size the counts drop to a second line instead of running off the edge.
    FlowRow(
        Modifier.mergedRow(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(HomeSummary.line(machines, lang), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        // The sentence already says how many; the shapes and numbers are for a glance and are not read out a second time.
        counts.forEach { (status, count) ->
            Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusGlyph(status, size = SUMMARY_GLYPH_SIZE)
                Text("$count", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** The flagged states the summary counts, worst first. */
private val SUMMARY_STATES = listOf(CheckStatus.CHANGED, CheckStatus.WATCH, CheckStatus.SIGNAL_LOST)

/** First run, no machines: say what Kaan does in one line, show how, and offer two ways forward (real or sample). */
@Composable
private fun EmptyHome(c: AppController, lang: Language) {
    Column(
        Modifier.enterRise(HERO_RISE_INDEX).fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.gap),
    ) {
        KaanMark(size = 104.dp)
        Text(
            Ui.t(lang, "Know when a machine changes", "जानें कि मशीन में कब बदलाव होता है"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.asHeading(),
        )
        Text(
            Ui.t(lang, "Press your phone on a pump, mill or motor for 30 seconds. Kaan learns how it normally sounds and shakes, then tells you when that changes.",
                "फ़ोन को पंप, चक्की या मोटर पर 30 सेकंड दबाएँ। Kaan सीखता है कि वह आम तौर पर कैसी आवाज़ और कंपन करती है, फिर बदलाव होने पर बताता है।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    SectionTitle(Ui.t(lang, "How it works", "यह कैसे काम करता है"), Modifier.enterRise(FIRST_STEP_RISE_INDEX))
    Step(1, Ui.t(lang, "Add the machine", "मशीन जोड़ें"), Ui.t(lang, "A name and a type is enough.", "बस नाम और प्रकार काफ़ी है।"))
    Step(2, Ui.t(lang, "Teach it its normal", "उसकी सामान्य स्थिति सिखाएँ"),
        Ui.t(lang, "Record ${CheckEngine.BASELINE_CHECKS} checks while it sounds and feels as it usually does.",
            "जब मशीन रोज़ की तरह चल रही हो तब ${CheckEngine.BASELINE_CHECKS} जाँचें रिकॉर्ड करें।"))
    Step(3, Ui.t(lang, "Check any time", "कभी भी जाँचें"), Ui.t(lang, "See if it is still normal, or what changed.", "देखें कि वह अब भी सामान्य है या क्या बदला।"))
    Text(
        Ui.t(lang, "No machine nearby? The sample (button below) shows how results look. It is example data, not a recording.",
            "पास में मशीन नहीं है? नीचे का सैंपल बटन दिखाता है कि नतीजे कैसे दिखते हैं। यह उदाहरण का डेटा है, रिकॉर्डिंग नहीं।"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.enterRise(LAST_FIRST_RUN_RISE_INDEX),
    )
}

/** One how-it-works step, read by a screen reader as a single item (number, title and detail together). */
@Composable
private fun Step(number: Int, title: String, detail: String) {
    // Step 1 arrives with its heading; the next two follow, and the last lands with the closing note.
    val rise = Modifier.enterRise(minOf(FIRST_STEP_RISE_INDEX + number - 1, LAST_FIRST_RUN_RISE_INDEX))
    Row(rise.mergedRow(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            // A minimum, not a fixed size: at large text the circle grows into a pill instead of clipping the digit.
            Modifier.defaultMinSize(STEP_CIRCLE_MIN_SIZE, STEP_CIRCLE_MIN_SIZE).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MachineCard(machine: Machine, lang: Language, onClick: () -> Unit) {
    if (machine.isSample) {
        SampleMachineCard(machine, lang, onClick)
    } else {
        RealMachineCard(machine, lang, onClick)
    }
}

/**
 * A real machine: a tile with its status shape (or its learning arcs), the name, when it was last checked, a chevron
 * that says "opens", and one row that says the state once in words with the machine's voice print beside it.
 * A machine whose latest check is clearly different gets a heavier edge in that colour, so it is the first thing seen.
 */
@Composable
private fun RealMachineCard(machine: Machine, lang: Language, onClick: () -> Unit) {
    val last = machine.currentCheck
    val status = if (machine.baselineComplete) last?.status else null
    val palette = status?.let { statusPalette(it) }
    val needsLook = status == CheckStatus.CHANGED
    KCard(
        onClick = onClick,
        border = if (needsLook && palette != null) BorderStroke(Dimens.flaggedEdge, palette.line) else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusTile(status, machine)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MachineNameText(machine, lang)
                Text(machineSubtitle(machine, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Chevron()
        }
        MachineStateRow(machine, lang, status)
    }
}

/** The 52 dp tile: the status tint with its shape on it, or a plain inset with the learning arcs. */
@Composable
private fun StatusTile(status: CheckStatus?, machine: Machine) {
    val palette = status?.let { statusPalette(it) }
    Box(
        Modifier
            .size(TILE_SIZE)
            .clip(MaterialTheme.shapes.small)
            .background(palette?.container ?: MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (status != null) {
            StatusGlyph(status, size = TILE_GLYPH_SIZE)
        } else {
            LearningGlyph(done = machine.baselineChecks, total = CheckEngine.BASELINE_CHECKS)
        }
    }
}

/** The machine's name on a list card: at most [NAME_MAX_LINES] lines, so one long name cannot push its card off the screen. */
@Composable
private fun MachineNameText(machine: Machine, lang: Language) {
    val name = Ui.machineName(machine, lang)
    Text(
        name,
        style = MaterialTheme.typography.titleLarge.forScript(name),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = NAME_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun machineSubtitle(machine: Machine, lang: Language): String {
    val kind = Ui.kindName(machine.kind, lang)
    val last = machine.currentCheck ?: return kind
    val ago = Ui.ago(last.atEpochMs, lang)
    return kind + " · " + Ui.t(lang, "Checked $ago", "$ago जाँची गई")
}

/**
 * The state said once, in words, with the voice print beside it. A machine still learning says how far it is, and one
 * waiting for its first check says so; neither has a picture yet. The picture is decorative: the word beside it is the answer.
 */
@Composable
private fun MachineStateRow(machine: Machine, lang: Language, status: CheckStatus?) {
    val last = machine.currentCheck
    if (status == null || last == null) {
        val text = if (!machine.baselineComplete) {
            Ui.t(lang, "Learning its normal: ${machine.baselineChecks} of ${CheckEngine.BASELINE_CHECKS} checks",
                "सामान्य स्थिति सीख रहा है: ${CheckEngine.BASELINE_CHECKS} में से ${machine.baselineChecks} जाँच")
        } else {
            Ui.t(lang, "Ready for the first check", "पहली जाँच के लिए तैयार")
        }
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val palette = statusPalette(status)
    val shape = remember(machine) { VoiceShapes.of(machine, last) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            Explainer.shortStatusLabel(status, lang),
            style = MaterialTheme.typography.titleMedium,
            color = palette.onContainer,
            modifier = Modifier.weight(1f),
        )
        if (shape != null) {
            VoicePrint(shape, status, Modifier.size(CARD_PRINT_WIDTH, CARD_PRINT_HEIGHT).clearAndSetSemantics {}, animate = false)
        }
    }
}

/**
 * The built-in example machine, drawn as a neutral outlined card: no status shape, no coloured pill, no
 * red or amber, so it can never be read as a real alarm. A screen reader says "Example data" first (the
 * chip repeats it visually, so it is hidden from speech).
 */
@Composable
private fun SampleMachineCard(machine: Machine, lang: Language, onClick: () -> Unit) {
    KCard(
        modifier = Modifier.mergedRow(),
        onClick = onClick,
        border = BorderStroke(SAMPLE_BORDER_WIDTH, MaterialTheme.colorScheme.outline),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExampleChip(lang, Modifier.clearAndSetSemantics {})
                    Text(
                        Ui.t(lang, "Example data", "उदाहरण डेटा"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MachineNameText(machine, lang)
            }
            Chevron()
        }
    }
}

/**
 * Where a machine is in learning its normal: one arc per check. A recorded check is a thick arc in the
 * brand colour; a check still to come is a thin arc in the outline colour. So done and still-to-come
 * differ in thickness (shape) as well as colour, and stay readable for a colour-blind owner. All arcs sit
 * on the same ring. It replaces the app logo, which read as an audio icon. Decorative: the card's own text
 * says "n of 3 checks".
 */
@Composable
private fun LearningGlyph(done: Int, total: Int) {
    val filled = MaterialTheme.colorScheme.primary
    val open = MaterialTheme.colorScheme.outline
    val count = total.coerceAtLeast(1)
    Canvas(Modifier.size(TILE_GLYPH_SIZE)) {
        val stroke = size.minDimension * LEARNING_STROKE_FRACTION
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val segment = FULL_TURN_DEGREES / count
        for (i in 0 until count) {
            val isRecorded = i < done
            drawArc(
                color = if (isRecorded) filled else open,
                startAngle = ARC_START_DEGREES + i * segment + LEARNING_GAP_DEGREES / 2f,
                sweepAngle = segment - LEARNING_GAP_DEGREES,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = if (isRecorded) stroke else stroke * LEARNING_OPEN_STROKE_SHARE),
            )
        }
    }
}

@Composable
private fun AddMachineDialog(lang: Language, onDismiss: () -> Unit, onAdd: (String, MachineKind) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(MachineKind.PUMP) }
    val submit = { onAdd(name, kind) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Ui.t(lang, "Add machine", "मशीन जोड़ें"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.asHeading()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                NameField(lang, name, onChange = { name = it })
                Text(Ui.t(lang, "Type", "प्रकार"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                KindPicker(lang, kind, onPick = { kind = it })
            }
        },
        confirmButton = {
            // A machine with no name would look like every other one with no name.
            TextButton(onClick = submit, enabled = name.isNotBlank(), modifier = Modifier.heightIn(min = Dimens.touch)) {
                Text(Ui.t(lang, "Add", "जोड़ें"), style = MaterialTheme.typography.labelLarge)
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
 * The line under the name field: what turns Add on while it is empty, and why typing has stopped once the name has
 * reached the limit or the limit just cut something off ([wasCut]; the cut can leave the name shorter than the limit,
 * because it never splits a letter). Null otherwise. The Hindi line gives no number: the limit counts characters, and
 * every vowel sign counts as one, so it is not a number of the letters a reader sees.
 */
private fun nameHint(lang: Language, name: String, wasCut: Boolean): String? = when {
    // A greyed-out Add with no reason is a dead end: say what turns it on.
    name.isBlank() -> Ui.t(lang, "Type a name to turn on Add.", "जोड़ें चालू करने के लिए नाम लिखें।")
    wasCut || name.length >= MachineNames.MAX_CHARS -> Ui.t(
        lang,
        "A name can have up to ${MachineNames.MAX_CHARS} characters.",
        "नाम इससे लंबा नहीं हो सकता।",
    )
    else -> null
}

/**
 * The name field: each word starts with a capital, and the name stops at [MachineNames.MAX_CHARS] characters, cut on a
 * letter boundary by [MachineNames.cut]. The keyboard's Done key only closes the keyboard (it clears focus); it never
 * adds the machine, because a user who taps Done to put the keyboard away has not chosen a type yet. The Add button is
 * the only way to submit.
 */
@Composable
private fun NameField(lang: Language, name: String, onChange: (String) -> Unit) {
    // Read here, inside the dialog's own composition, so it is the dialog window's focus manager.
    val focusManager = LocalFocusManager.current
    // True when the last edit was cut short, so the limit line also shows when a key press was refused but the name is under the limit.
    var wasCut by remember { mutableStateOf(false) }
    val hint = nameHint(lang, name, wasCut)
    OutlinedTextField(
        value = name,
        onValueChange = { typed ->
            val kept = MachineNames.cut(typed, MachineNames.MAX_CHARS)
            wasCut = kept != typed
            onChange(kept)
        },
        label = { Text(Ui.t(lang, "Name", "नाम")) },
        placeholder = { Text(Ui.t(lang, "for example, Borewell pump", "जैसे, बोरवेल पंप")) },
        // Always one line tall (a blank line when there is no hint), so the dialog does not resize as the hint comes and goes.
        // It is a polite live region: when the limit stops the typing, a screen reader says why.
        supportingText = { Text(hint ?: " ", modifier = Modifier.announce()) },
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Words),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** At this text scale or above the picker is one column. 1.3 is the largest setting on Android 11, so the test is ">=". */
private const val PICKER_SINGLE_COLUMN_FONT_SCALE = 1.3f

/** The six machine types as big single-choice tiles, grouped so a screen reader says "1 of 6" and so on. */
@Composable
private fun KindPicker(lang: Language, kind: MachineKind, onPick: (MachineKind) -> Unit) {
    // One tile per row at large text: a two-column tile is too narrow for 'Compressor' and breaks mid-word.
    val columns = if (LocalDensity.current.fontScale >= PICKER_SINGLE_COLUMN_FONT_SCALE) 1 else 2
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MachineKind.entries.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { k ->
                    ChoiceTile(Ui.kindName(k, lang), selected = k == kind, onClick = { onPick(k) }, modifier = Modifier.weight(1f))
                }
                if (row.size == 1 && columns > 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/**
 * A big, single-choice tile: the selected one is filled, has a heavier edge and a drawn tick, so it is
 * not only a different colour. The label is the only text (the tick is a drawing), so a screen reader says
 * "Pump, radio button, selected". The tick floats in the top-end corner and takes no room from the label,
 * so the label has the same width whether the tile is selected or not. Put tiles inside a
 * Modifier.selectableGroup(). [spokenName], when given, is what a screen reader says instead of the label
 * and must start with it.
 */
@Composable
internal fun ChoiceTile(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.titleSmall,
    spokenName: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val described = if (spokenName != null) Modifier.semantics { contentDescription = spokenName } else Modifier
    Box(
        modifier
            .heightIn(min = Dimens.touch)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .then(described),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = textStyle,
            color = contentColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = CHOICE_LABEL_PADDING),
        )
        if (selected) {
            SelectedTick(contentColor, Modifier.align(Alignment.TopEnd).padding(CHOICE_TICK_INSET))
        }
    }
}

/** A small drawn tick. Decorative: it carries no semantics, the tile's own state says "selected". */
@Composable
private fun SelectedTick(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(CHOICE_TICK_SIZE)) {
        val path = Path()
        TICK_POINTS.forEachIndexed { index, (fx, fy) ->
            val x = size.width * fx
            val y = size.height * fy
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            color,
            style = Stroke(width = size.minDimension * TICK_STROKE_FRACTION, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
