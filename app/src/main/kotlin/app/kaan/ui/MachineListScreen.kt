package app.kaan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckStatus
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.ui.components.Chevron
import app.kaan.ui.components.ExampleChip
import app.kaan.ui.components.KCard
import app.kaan.ui.components.KaanMark
import app.kaan.ui.components.MenuAction
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.StatusPill
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.StatusGlyph

private val SUMMARY_GLYPH_SIZE = 24.dp
private val CARD_GLYPH_SIZE = 44.dp
private val SAMPLE_BORDER_WIDTH = 2.dp
private val CHOICE_TICK_SIZE = 16.dp
private val CHOICE_TICK_INSET = 4.dp
private val CHOICE_LABEL_PADDING = 8.dp
private val STEP_CIRCLE_MIN_SIZE = 40.dp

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
    val machines = c.machines

    ScreenFrame(
        title = "Kaan",
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        menu = listOf(
            MenuAction(Ui.t(lang, "About and limits", "जानकारी और सीमाएँ")) { c.open(Screen.About) },
            MenuAction(Ui.t(lang, "Field recording", "फ़ील्ड रिकॉर्डिंग")) { c.open(Screen.Lab) },
        ),
        bottomBar = {
            PrimaryButton(Ui.t(lang, "Add machine", "मशीन जोड़ें"), onClick = { adding = true })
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

/** The summary line, then every machine in the order of need, then (if none yet) a way to open the sample. */
@Composable
private fun MachineList(c: AppController, machines: List<Machine>, lang: Language) {
    val ordered = remember(machines) { sortMachinesForHome(machines) }
    Summary(machines, lang)
    ordered.forEach { m -> MachineCard(m, lang) { c.open(Screen.MachineDetail(m.id)) } }
    if (machines.none { it.isSample }) {
        SecondaryButton(Ui.t(lang, "See a sample machine", "सैंपल मशीन देखें"), onClick = c::openSample)
    }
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
    return when (machine.checks.lastOrNull()?.status) {
        CheckStatus.CHANGED -> RANK_CHANGED
        CheckStatus.WATCH -> RANK_WATCH
        CheckStatus.SIGNAL_LOST -> RANK_SIGNAL_LOST
        CheckStatus.NORMAL -> RANK_NORMAL
        null -> RANK_LEARNING
    }
}

private fun lastActivityMs(machine: Machine): Long = machine.checks.lastOrNull()?.atEpochMs ?: machine.createdAtEpochMs

private fun needsLook(machine: Machine): Boolean {
    if (!machine.baselineComplete) return false
    val status = machine.checks.lastOrNull()?.status ?: return false
    return status != CheckStatus.NORMAL
}

/** A machine has a scored check once its normal is learned and at least one check was taken after that. */
private fun hasScoredCheck(machine: Machine): Boolean = machine.baselineComplete && machine.checks.isNotEmpty()

/** Worst first: a machine that changed outranks one to watch, which outranks one whose signal was lost. */
private val FLAG_SEVERITY_ORDER = listOf(CheckStatus.CHANGED, CheckStatus.WATCH, CheckStatus.SIGNAL_LOST)

/**
 * The latest status of the worst flagged real machine in [machines] (changed, then to watch, then signal
 * lost), or null when none is flagged. It picks the shape of the summary glyph, so the line never draws the
 * "to watch" shape for a machine that changed. Pure, so it can be tested without a screen.
 */
internal fun worstFlaggedStatus(machines: List<Machine>): CheckStatus? {
    val flagged = machines
        .filter { !it.isSample && needsLook(it) }
        .mapNotNull { it.checks.lastOrNull()?.status }
        .toSet()
    return FLAG_SEVERITY_ORDER.firstOrNull { it in flagged }
}

/** How many machines, and how many need a look: the first thing the owner of several machines wants. */
@Composable
private fun Summary(machines: List<Machine>, lang: Language) {
    val real = machines.filterNot { it.isSample }
    val needLook = real.count { needsLook(it) }
    val checked = real.count { hasScoredCheck(it) }
    val worstFlagged = worstFlaggedStatus(real)
    Row(Modifier.mergedRow(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (worstFlagged != null) StatusGlyph(worstFlagged, size = SUMMARY_GLYPH_SIZE)
        Text(summaryText(real.size, needLook, checked, lang), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The first line of Home. It must never read as an all-clear, and it states only a fact about checks, never a
 * verdict on a machine. [checked] is how many of the [total] real machines have a scored (non-baseline)
 * check, and [needLook] how many of those are flagged.
 * - Some flagged: "N machines, K to look at".
 * - None checked yet: "N machines, not checked yet".
 * - Every machine checked, none flagged: "N machines, none flagged in the last check".
 * - Only some checked, none flagged: "C of N checked, none flagged" (the others have not been checked).
 * Pure, so it can be tested without a screen.
 */
internal fun summaryText(total: Int, needLook: Int, checked: Int, lang: Language): String = when {
    total == 0 -> Ui.t(lang, "Example machine", "उदाहरण मशीन")
    needLook > 0 -> Ui.t(lang, "$total ${machineWord(total)}, $needLook to look at", "$total मशीन, $needLook को देखना है")
    checked <= 0 -> Ui.t(lang, "$total ${machineWord(total)}, not checked yet", "$total मशीन, अभी जाँच नहीं हुई")
    checked >= total -> Ui.t(
        lang,
        "$total ${machineWord(total)}, none flagged in the last check",
        "$total मशीन, पिछली जाँच में किसी में बदलाव नहीं दिखा",
    )
    else -> Ui.t(
        lang,
        "$checked of $total checked, none flagged",
        "$total में से $checked जाँची गईं, किसी में बदलाव नहीं दिखा",
    )
}

private fun machineWord(count: Int): String = if (count == 1) "machine" else "machines"

/** First run, no machines: say what Kaan does in one line, show how, and offer two ways forward (real or sample). */
@Composable
private fun EmptyHome(c: AppController, lang: Language) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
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
    SectionTitle(Ui.t(lang, "How it works", "यह कैसे काम करता है"))
    Step(1, Ui.t(lang, "Add the machine", "मशीन जोड़ें"), Ui.t(lang, "A name and a type is enough.", "बस नाम और प्रकार काफ़ी है।"))
    Step(2, Ui.t(lang, "Teach it its normal", "उसकी सामान्य स्थिति सिखाएँ"),
        Ui.t(lang, "Record ${CheckEngine.BASELINE_CHECKS} checks while it sounds and feels as it usually does.",
            "जब मशीन रोज़ की तरह चल रही हो तब ${CheckEngine.BASELINE_CHECKS} जाँचें रिकॉर्ड करें।"))
    Step(3, Ui.t(lang, "Check any time", "कभी भी जाँचें"), Ui.t(lang, "See if it is still normal, or what changed.", "देखें कि वह अब भी सामान्य है या क्या बदला।"))
    SecondaryButton(Ui.t(lang, "See a sample machine", "सैंपल मशीन देखें"), onClick = c::openSample)
    Text(
        Ui.t(lang, "No machine nearby? The sample shows how results look. It is example data, not a recording.",
            "पास में मशीन नहीं है? सैंपल दिखाता है कि नतीजे कैसे दिखते हैं। यह उदाहरण का डेटा है, रिकॉर्डिंग नहीं।"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One how-it-works step, read by a screen reader as a single item (number, title and detail together). */
@Composable
private fun Step(number: Int, title: String, detail: String) {
    Row(Modifier.mergedRow(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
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

/** A real machine: its latest status shape (or its learning ring), name, last check, and a chevron that says "opens". */
@Composable
private fun RealMachineCard(machine: Machine, lang: Language, onClick: () -> Unit) {
    val last = machine.checks.lastOrNull()
    KCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (machine.baselineComplete && last != null) {
                StatusGlyph(last.status, size = CARD_GLYPH_SIZE)
            } else {
                LearningGlyph(done = machine.baselineChecks, total = CheckEngine.BASELINE_CHECKS)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(machine.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(machineSubtitle(machine, lang), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Chevron()
        }
        MachineStateLine(machine, lang)
    }
}

private fun machineSubtitle(machine: Machine, lang: Language): String {
    val kind = Ui.kindName(machine.kind, lang)
    val last = machine.checks.lastOrNull() ?: return kind
    val ago = Ui.ago(last.atEpochMs, lang)
    return kind + " · " + Ui.t(lang, "Checked $ago", "$ago जाँची गई")
}

@Composable
private fun MachineStateLine(machine: Machine, lang: Language) {
    val last = machine.checks.lastOrNull()
    when {
        !machine.baselineComplete -> Text(
            Ui.t(lang, "Learning its normal: ${machine.baselineChecks} of ${CheckEngine.BASELINE_CHECKS} checks",
                "सामान्य स्थिति सीख रहा है: ${CheckEngine.BASELINE_CHECKS} में से ${machine.baselineChecks} जाँच"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        last == null -> Text(
            Ui.t(lang, "Ready for the first check", "पहली जाँच के लिए तैयार"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        else -> StatusPill(last.status, lang)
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
                Text(machine.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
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
    Canvas(Modifier.size(CARD_GLYPH_SIZE)) {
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
            TextButton(onClick = submit, modifier = Modifier.heightIn(min = Dimens.touch)) {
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
 * The name field: each word starts with a capital. The keyboard's Done key only closes the keyboard (it clears
 * focus); it never adds the machine, because a user who taps Done to put the keyboard away has not chosen a
 * type yet. The Add button is the only way to submit.
 */
@Composable
private fun NameField(lang: Language, name: String, onChange: (String) -> Unit) {
    // Read here, inside the dialog's own composition, so it is the dialog window's focus manager.
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = name,
        onValueChange = onChange,
        label = { Text(Ui.t(lang, "Name", "नाम")) },
        placeholder = { Text(Ui.t(lang, "for example, Borewell pump", "जैसे, बोरवेल पंप")) },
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
