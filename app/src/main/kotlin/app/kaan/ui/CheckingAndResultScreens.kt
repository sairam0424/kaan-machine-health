package app.kaan.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.kaan.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.kaan.AppController
import app.kaan.CheckPhase
import app.kaan.FailureReason
import app.kaan.ResultUi
import app.kaan.Screen
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceStrength
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.domain.LevelReading
import app.kaan.domain.LiveLevel
import app.kaan.domain.Problem
import app.kaan.domain.ProblemCode
import app.kaan.domain.QuietHint
import app.kaan.domain.RecordingMilestone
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
import app.kaan.ui.components.TickDial
import app.kaan.ui.components.TextAction
import app.kaan.ui.components.isLargeText
import app.kaan.ui.motion.LocalReduceMotion
import app.kaan.ui.motion.Motion
import app.kaan.ui.motion.enterRise
import app.kaan.ui.theme.Dimens
import app.kaan.ui.theme.StatusGlyph
import app.kaan.ui.voice.LearningPrint
import app.kaan.ui.voice.VoiceShapes
import app.kaan.ui.theme.statusPalette
import kotlin.math.roundToInt

/** After this many seconds a recording whose vibration has stayed under the gate's line for the last few seconds gets a gentle hint. */
private const val QUIET_HINT_AFTER_MS = 6_000L

/**
 * On the 0 to 1 live scale, the line the quality gate uses to refuse "no machine signal" while Kaan learns a machine
 * (LiveLevel.CLEAR_VIBRATION). It places the tick and picks the word beside the vibration bar, so the screen and the
 * refusal cannot disagree. It is a display cue for the person watching: the check itself is judged on the whole recording.
 */
private val QUIET_VIBRATION_LEVEL: Float = LiveLevel.CLEAR_VIBRATION

private const val RING_DIGIT_FRACTION = 0.4f
private val MIN_RING = 140.dp
private val MAX_RING = 220.dp

/**
 * A Rejected headline is the first sentence of the first problem. When that sentence is longer than this many
 * words the plain "That check could not be used" is the headline instead, and the full text sits under "More details".
 */
private const val HEADLINE_MAX_WORDS = 25

/** The sentence after the headline is shown under it only when it is at most this many words; else it sits under "More details". */
private const val INSTRUCTION_MAX_WORDS = 20

private const val SENTENCE_ENDINGS = ".?!।"
private val SENTENCE_BREAK = Regex("(?<=[$SENTENCE_ENDINGS])\\s+")
private const val PERCENT_SCALE = 100
private val REJECTED_GLYPH_SIZE = 48.dp
private val SPINNER_SIZE = 72.dp

/** How far the countdown digit travels as it leaves (up) and arrives (from below). */
private val DIGIT_ROLL_DISTANCE = 16.dp

/**
 * The last rise index a Scored block can take. The hero above has its own reveal, so the blocks under it use 1 to 4:
 * the staggered delay stops at 160 ms and the whole result is in by 410 ms.
 */
private const val MAX_RISE_INDEX = 4

@Composable
fun CheckingScreen(c: AppController, machineId: String, phase: CheckPhase) {
    CheckingFrame(title = c.machine(machineId)?.name ?: "Kaan", lang = c.language, phase = phase, onCancel = { c.requestCancel() })
}

/** The whole check screen without the controller, so the instrumented accessibility tests can compose it with a made-up phase. */
@Composable
internal fun CheckingFrame(title: String, lang: Language, phase: CheckPhase, onCancel: () -> Unit) {
    val isLarge = isLargeText()
    // Whether the "very little vibration" hint shows is decided here and not inside the recording body: at large text the
    // body does not fit and scrolls, and a phone pressed on a machine cannot be scrolled, so the hint then lives in the
    // pinned bar under Cancel, which does not scroll with the body.
    val hintShowing = rememberQuietHintShowing(phase)
    ScreenFrame(
        title = title,
        lang = lang,
        onToggleLanguage = null,
        // While analysing there is nothing to press, so no bar at all rather than an empty one.
        bottomBar = if (phase is CheckPhase.Analysing) {
            null
        } else {
            {
                // Cancel first: the bar keeps its first child in view when it has to scroll (a short screen at large text),
                // and Cancel must never be the thing that scrolls away. The hint is a live region, so it is spoken anyway.
                SecondaryButton(Ui.t(lang, "Cancel", "रद्द करें"), onClick = onCancel)
                if (hintShowing && isLarge) QuietHintCard(lang)
            }
        },
    ) {
        when (phase) {
            is CheckPhase.GetReady -> GetReady(phase, lang)
            is CheckPhase.Recording -> Recording(phase, lang, showHint = hintShowing && !isLarge)
            CheckPhase.Analysing -> Analysing(lang)
        }
    }
}

/**
 * True while the "very little vibration" hint should show: the recording is past [QUIET_HINT_AFTER_MS] and the vibration
 * has stayed under the gate's line for the last few seconds. The hint is about what the phone feels now: a "highest so far"
 * would be switched off for good by one early bump (the start buzz, a hand settling the phone).
 */
@Composable
private fun rememberQuietHintShowing(phase: CheckPhase): Boolean {
    val recording = phase as? CheckPhase.Recording
    var readings by remember { mutableStateOf(emptyList<LevelReading>()) }
    LaunchedEffect(recording?.elapsedMs) {
        if (recording != null) readings = QuietHint.withReading(readings, LevelReading(recording.elapsedMs, recording.vibration))
    }
    return recording != null && recording.elapsedMs >= QUIET_HINT_AFTER_MS && QuietHint.isQuiet(readings, recording.elapsedMs)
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
        val ring = ringSize(0.22f)
        ProgressRing(
            progress = (total - phase.secondsLeft + 1).toFloat() / total,
            size = ring,
            description = Ui.t(lang, "Recording starts in ${phase.secondsLeft} seconds", "रिकॉर्डिंग ${phase.secondsLeft} सेकंड में शुरू होगी"),
        ) {
            CountdownDigit(phase.secondsLeft, ring)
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

/**
 * The seconds-left digit inside the ring. When the second changes the old digit rolls up and out while the new one
 * rises in from below, so the change reads as a step of the count. The ring around it is one spoken item
 * (it hides everything inside it), so this adds no semantics and no announcement.
 */
@Composable
private fun CountdownDigit(secondsLeft: Int, ring: Dp) {
    val isReduced = LocalReduceMotion.current
    val rollPx = with(LocalDensity.current) { DIGIT_ROLL_DISTANCE.roundToPx() }
    val style = ringDigitStyle(ring)
    val color = MaterialTheme.colorScheme.primary
    AnimatedContent(
        targetState = secondsLeft,
        // The container never animates its size or clips: the digit may be wider than the next one for a moment.
        transitionSpec = { digitRoll(isReduced, rollPx) using SizeTransform(clip = false) { _, _ -> snap() } },
        contentAlignment = Alignment.Center,
        label = "countdownDigit",
    ) { digit -> Text("$digit", style = style, color = color) }
}

/** Leaves in [Motion.EXIT_MS] (a close is never delayed), arrives in [Motion.ENTER_MS]; nothing when motion is reduced. */
private fun digitRoll(isReduced: Boolean, rollPx: Int): ContentTransform {
    if (isReduced) return EnterTransition.None togetherWith ExitTransition.None
    val arrive = fadeIn(tween(Motion.ENTER_MS, easing = Motion.Enter)) +
        slideInVertically(tween(Motion.ENTER_MS, easing = Motion.Enter)) { rollPx }
    val leave = fadeOut(tween(Motion.EXIT_MS, easing = Motion.Exit)) +
        slideOutVertically(tween(Motion.EXIT_MS, easing = Motion.Exit)) { -rollPx }
    return arrive togetherWith leave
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

/**
 * The recording screen's body, top to bottom: what to do, a fixed-height slot for the placement tip (which becomes the
 * "very little vibration" hint when it is needed, so nothing below it moves), the tick dial, a live line of what the phone
 * feels, and the two meters. [showHint] is true when the quiet-vibration hint belongs in the body (at large text it is in
 * the pinned bar, and the body has no slot at all).
 */
@Composable
private fun Recording(phase: CheckPhase.Recording, lang: Language, showHint: Boolean) {
    val seconds = (phase.elapsedMs / 1000).toInt()
    val totalSeconds = (phase.totalMs / 1000).toInt()
    val isLarge = isLargeText()
    // On a short screen, or with large text, the live line and the meters' title give way: the dial, the hint and the meters
    // are what a phone pressed on a machine has to show, because it cannot be scrolled.
    val isCompact = LocalConfiguration.current.screenHeightDp < ROOMY_SCREEN_HEIGHT_DP
    val showExtras = !isCompact && !isLarge
    // A short screen also gets tighter gaps between the parts, so both meters clear the fade above the pinned bar.
    Column(verticalArrangement = Arrangement.spacedBy(if (isCompact) COMPACT_GAP else Dimens.gap)) {
        Text(
            Ui.t(lang, "Recording. Hold steady.", "रिकॉर्डिंग हो रही है। स्थिर रखें।"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.asAnnouncedHeading(),
        )
        if (!isLarge) HintSlot(showHint, lang, isCompact)
        RecordingDial(phase, seconds, totalSeconds, lang, isCompact)
        if (showExtras) LiveLine(phase.vibration, seconds)
        LiveMeters(phase, lang, showTitle = showExtras, showCaption = !isCompact)
        Text(
            Ui.t(lang, "Keep this screen open. Recording stops if you leave the app.", "यह स्क्रीन खुली रखें। ऐप छोड़ने पर रिकॉर्डिंग रुक जाती है।"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The space between the parts of the recording screen on a short screen (the roomy screens use the theme's gap). */
private val COMPACT_GAP = 6.dp

/** At least this tall on a roomy screen, so the tip and the hint take the same room and nothing below moves. */
private val HINT_SLOT_HEIGHT = 100.dp
private val HINT_SLOT_HEIGHT_COMPACT = 76.dp

/** Screens shorter than this (dp) get the compact slot: the recording screen has to fit without scrolling. */
private const val ROOMY_SCREEN_HEIGHT_DP = 700

@Composable
private fun HintSlot(showHint: Boolean, lang: Language, isCompact: Boolean) {
    // The tip and the hint are both at least this tall, so the dial does not move when one becomes the other (a long Hindi hint
    // can be taller still, and then it does).
    val slot = Modifier.fillMaxWidth().heightIn(min = if (isCompact) HINT_SLOT_HEIGHT_COMPACT else HINT_SLOT_HEIGHT)
    if (showHint) QuietHintCard(lang, slot) else PlacementTip(lang, slot)
}

/** What to do while recording: a plain tip, not a live region, so a screen reader is not interrupted by it. */
@Composable
private fun PlacementTip(lang: Language, modifier: Modifier = Modifier) {
    Row(
        modifier.border(Dimens.cardEdge, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InfoGlyph()
        Text(
            Ui.t(lang, "Keep the phone pressed flat on the machine's body.", "फ़ोन को मशीन की बॉडी पर सपाट दबाकर रखें।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** A circle with an "i": plain information, in ink. It is neither a warning nor a status, so it has no status colour. */
@Composable
private fun InfoGlyph() {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(INFO_GLYPH_SIZE)) {
        val ring = 2.4.dp.toPx()
        drawCircle(ink, radius = size.minDimension / 2f - ring / 2f, style = Stroke(ring))
        drawLine(ink, Offset(size.width / 2f, size.height * 0.44f), Offset(size.width / 2f, size.height * 0.72f), strokeWidth = ring, cap = StrokeCap.Round)
        drawCircle(ink, radius = ring * 0.65f, center = Offset(size.width / 2f, size.height * 0.29f))
    }
}

private val INFO_GLYPH_SIZE = 26.dp

/** The tick dial, sized to the screen: the dial, the live line, two meters and the hint must all be visible without scrolling. */
@Composable
private fun RecordingDial(phase: CheckPhase.Recording, seconds: Int, totalSeconds: Int, lang: Language, isCompact: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val dial = if (isCompact) COMPACT_DIAL else (LocalConfiguration.current.screenHeightDp * DIAL_HEIGHT_FRACTION).dp.coerceIn(MIN_DIAL, MAX_DIAL)
        TickDial(
            seconds = seconds,
            total = totalSeconds,
            caption = Ui.t(lang, "of $totalSeconds seconds", "$totalSeconds सेकंड में से"),
            description = Ui.t(lang, "Recording: $seconds of $totalSeconds seconds", "रिकॉर्डिंग: $totalSeconds में से $seconds सेकंड"),
            size = dial,
        )
        // Inside this column and not beside it: in the screen's spaced column the 1 dp node cost 13 dp of height.
        MilestoneAnnouncement(seconds, totalSeconds, lang)
    }
}

private const val DIAL_HEIGHT_FRACTION = 0.17f
private val COMPACT_DIAL = 84.dp
private val MIN_DIAL = 128.dp
private val MAX_DIAL = 144.dp

/**
 * What the phone feels, drawn as it arrives: one reading a second, newest on the right, over a dotted base. It is only a
 * picture of the vibration meter's history, so it is hidden from a screen reader (the meters say the level).
 */
@Composable
private fun LiveLine(level: Float, seconds: Int) {
    val history = remember { mutableStateListOf<Float>() }
    LaunchedEffect(seconds) {
        if (history.size < LIVE_LINE_POINTS) history.add(level.coerceIn(0f, 1f))
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val base = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(LIVE_LINE_HEIGHT).clearAndSetSemantics {}) {
        val pad = 6.dp.toPx()
        val y = size.height - pad
        drawLine(
            base.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx())),
        )
        if (history.isEmpty()) return@Canvas
        val path = Path()
        history.forEachIndexed { i, v ->
            val px = size.width * i / (LIVE_LINE_POINTS - 1)
            val py = y - v * (size.height - 2 * pad)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, ink, style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private const val LIVE_LINE_POINTS = 30
private val LIVE_LINE_HEIGHT = 30.dp

/**
 * Progress for a screen reader only ("10 seconds done, 20 to go", then "Last 5 seconds"); the sentences live in
 * [RecordingMilestone]. It is not drawn: the ring already shows the exact seconds, and a drawn line that changed
 * only every ten seconds was wrong by up to nine seconds in between ("30 seconds to go" with 22 left). The text
 * changes only a few times in the whole recording, so announcing it politely is safe; the ring changes every
 * second and is not announced. Internal only so the instrumented tests can compose it on its own.
 */
@Composable
internal fun MilestoneAnnouncement(seconds: Int, totalSeconds: Int, lang: Language) {
    val text = RecordingMilestone.text(seconds, totalSeconds, lang)
    Box(Modifier.size(1.dp).announce().semantics { contentDescription = text })
}

@Composable
private fun LiveMeters(phase: CheckPhase.Recording, lang: Language, showTitle: Boolean, showCaption: Boolean) {
    KCard {
        if (showTitle) {
            Text(
                Ui.t(lang, "What Kaan feels and hears now", "Kaan क्या महसूस कर रहा है और क्या सुन रहा है"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MeterRow(Ui.t(lang, "Vibration", "कंपन"), phase.vibration, lang, enoughFrom = QUIET_VIBRATION_LEVEL, showCaption = showCaption)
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
private fun MeterRow(label: String, level: Float, lang: Language, enoughFrom: Float? = null, showCaption: Boolean = true) {
    val percent = (level.coerceIn(0f, 1f) * PERCENT_SCALE).roundToInt()
    val percentText = Ui.t(lang, "$percent percent", "$percent प्रतिशत")
    val isEnough = enoughFrom != null && level >= enoughFrom
    val word = if (enoughFrom == null) null else if (isEnough) Ui.t(lang, "Enough", "काफ़ी है") else Ui.t(lang, "Too quiet", "बहुत धीमा")
    Column(Modifier.mergedRow(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (word != null) MeterWord(isEnough, word, Modifier.clearAndSetSemantics {})
        }
        LevelMeter(level, markAt = enoughFrom, stateDescription = word?.let { "$percentText, $it" })
        // On a short screen the caption under the tick gives way: the word beside the label ("Too quiet", "Enough") says the same.
        if (enoughFrom != null && showCaption) EnoughCaption(enoughFrom, lang)
    }
}

/** A small caption that starts where the tick is: "enough" begins from here. Hidden from a screen reader (the state word says it). */
@Composable
private fun EnoughCaption(enoughFrom: Float, lang: Language) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Spacer(Modifier.weight(enoughFrom))
        Text(
            Ui.t(lang, "Enough from here", "यहाँ से काफ़ी है"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f - enoughFrom),
        )
    }
}

@Composable
private fun QuietHintCard(lang: Language, modifier: Modifier = Modifier) {
    // A hint, not an error and not a status: plain ink on an inset with a heavy edge, never the amber of "a little different".
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(Dimens.flaggedEdge, ink, MaterialTheme.shapes.small)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InfoGlyph()
        Text(
            Ui.t(lang, "Very little vibration so far. Is the machine running, and is the phone pressed flat on its body?",
                "अब तक बहुत कम कंपन मिला है। क्या मशीन चल रही है और फ़ोन उसकी बॉडी पर सपाट दबा है?"),
            style = MaterialTheme.typography.bodyLarge,
            color = ink,
            modifier = Modifier.weight(1f).announce(),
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
        CircularProgressIndicator(
            Modifier.size(SPINNER_SIZE).clearAndSetSemantics {},
            strokeWidth = 8.dp,
            color = MaterialTheme.colorScheme.onSurface,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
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
    val machine = c.machine(machineId)
    val name = machine?.name ?: "Kaan"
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
            is ResultUi.BaselineSaved -> BaselineSaved(result, lang, machine)
            is ResultUi.Scored -> Scored(result, lang, machine)
            is ResultUi.Rejected -> Rejected(result, lang)
            is ResultUi.Failed -> Failed(result, lang)
        }
    }
}

/**
 * One short tap when the answer arrives, once per result. Confirm says only that the check finished, never how the
 * machine is: a NORMAL, WATCH, CHANGED or SIGNAL_LOST result all get the same tap. Reject is for a check that gave no
 * usable answer. Confirm and Reject exist from Android 11; older phones simply skip it. Nothing here runs while
 * recording: the phone lies still on the machine and its own vibration would reach the sensor.
 */
@Composable
private fun ResultHaptic(result: ResultUi) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) haptics.performHapticFeedback(hapticFor(result))
    }
}

private fun hapticFor(result: ResultUi): HapticFeedbackType = when (result) {
    is ResultUi.Rejected, is ResultUi.Failed -> HapticFeedbackType.Reject
    is ResultUi.BaselineSaved, is ResultUi.Scored -> HapticFeedbackType.Confirm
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
        "माइक्रोफ़ोन की अनुमति बंद है। अनुमतियों में उसे चालू करें, फिर लौटकर जाँच शुरू करें।"))
    c.open(Screen.MachineDetail(machineId))
    openAppSettings(context)
}

/** Repeating the check cannot fix a phone with no vibration sensor or with sensors too slow, so it is not offered for those. */
private fun isRetryUseful(result: ResultUi): Boolean = when (result) {
    is ResultUi.Failed -> result.reason.isRetryUseful
    is ResultUi.Rejected -> result.problems.none { it.code == ProblemCode.UNSUPPORTED_DEVICE }
    is ResultUi.BaselineSaved -> false
    // "No machine signal found" tells the user to try again, so that result offers the button too.
    is ResultUi.Scored -> result.record.status == CheckStatus.SIGNAL_LOST
}

@Composable
private fun ResultActions(c: AppController, machineId: String, result: ResultUi, lang: Language) {
    val context = LocalContext.current
    val backToMachine = { c.open(Screen.MachineDetail(machineId)) }
    val checkAgain = { startCheckGuarded(c, machineId, context, lang) }
    val status = (result as? ResultUi.Scored)?.record?.status
    when {
        result is ResultUi.BaselineSaved ->
            BaselineActions(c.machine(machineId)?.baselineChecks ?: result.have, lang, checkAgain, backToMachine)
        status != null && status != CheckStatus.NORMAL && status != CheckStatus.SIGNAL_LOST ->
            FlaggedActions(lang, checkAgain, backToMachine) { c.shareReport(machineId) }
        isRetryUseful(result) -> {
            PrimaryButton(Ui.t(lang, "Try again", "फिर से कोशिश करें"), onClick = checkAgain)
            SecondaryButton(Ui.t(lang, "Back to the machine", "मशीन पर वापस"), onClick = backToMachine)
        }
        else -> {
            // A failure that trying again cannot fix has nothing to "finish": the way on is back to the machine.
            val isDeadEnd = result is ResultUi.Failed
            PrimaryButton(
                if (isDeadEnd) Ui.t(lang, "Back to the machine", "मशीन पर वापस") else Ui.t(lang, "Done", "हो गया"),
                onClick = backToMachine,
            )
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
private fun BaselineSaved(result: ResultUi.BaselineSaved, lang: Language, machine: Machine?) {
    val isLearned = result.have >= result.need
    KCard {
        Text(
            Ui.t(lang, "Normal check saved (${result.have} of ${result.need})", "सामान्य जाँच सहेजी गई (${result.need} में से ${result.have})"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.asAnnouncedHeading(),
        )
        LearningPrint(
            machine = machine,
            done = result.have,
            total = result.need,
            lang = lang,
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
            learningLine(result.have, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * What is still to do while the machine's normal is being learned: the whole plan when nothing is done yet (the
 * same sentence as the machine screen), otherwise how many quick checks are left.
 */
private fun learningLine(have: Int, lang: Language): String {
    val total = CheckEngine.BASELINE_CHECKS
    val left = (total - have).coerceAtLeast(0)
    return when {
        left >= total -> Ui.t(lang, "$total quick checks, about 2 minutes. After the third, Kaan can answer.",
            "$total छोटी जाँचें, करीब 2 मिनट। तीसरी के बाद Kaan जवाब दे सकेगा।")
        left == 1 -> Ui.t(lang, "1 more quick check. After it, Kaan can answer.",
            "1 और छोटी जाँच बाकी है। उसके बाद Kaan जवाब दे सकेगा।")
        else -> Ui.t(lang, "$left more quick checks. After the last one, Kaan can answer.",
            "$left और छोटी जाँचें बाकी हैं। आख़िरी के बाद Kaan जवाब दे सकेगा।")
    }
}

/**
 * The rise index of each block under the status hero, top to bottom, from which blocks are present. An absent block
 * takes no index (so there is no gap), and from the fourth block on every block shares the last index
 * ([MAX_RISE_INDEX]). The hero above has its own reveal, so the first block is 1.
 */
private fun riseIndices(isPresent: List<Boolean>): List<Int> =
    isPresent.runningFold(0) { count, present -> if (present) count + 1 else count }
        .drop(1)
        .map { minOf(it, MAX_RISE_INDEX) }

@Composable
private fun Scored(result: ResultUi.Scored, lang: Language, machine: Machine?) {
    val record = result.record
    val voice = remember(machine, record) { machine?.let { VoiceShapes.of(it, record) } }
    val e = Explainer.explain(record, lang)
    val isFlagged = record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED
    // The general pointer has its own lighter card (and only for a clear change), so it never reads as a measured fact.
    val advice = e.adviceLines.filterNot { it == e.pointerLine }
    val pointer = e.pointerLine.takeIf { record.status == CheckStatus.CHANGED }
    // The blocks build from the top, once per result: the same key keeps a recomposition from replaying them.
    val (changeAt, adviceAt, pointerAt, repeatAt, closingAt) =
        riseIndices(listOf(isFlagged, advice.isNotEmpty(), pointer != null, isFlagged, true))
    StatusHero(status = record.status, lang = lang, detail = null, voice = voice)

    if (isFlagged) {
        SectionTitle(Ui.t(lang, "What changed", "क्या बदला"), Modifier.enterRise(changeAt, result))
        KCard(Modifier.enterRise(changeAt, result)) { ChangeBars(record.notes, record.status, lang) }
    }
    if (advice.isNotEmpty()) {
        KCard(Modifier.enterRise(adviceAt, result)) {
            advice.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
    if (pointer != null) PointerCard(pointer, lang, Modifier.enterRise(pointerAt, result))
    if (isFlagged) RepeatCheckCard(record, lang, Modifier.enterRise(repeatAt, result))
    Text(
        e.footer,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.enterRise(closingAt, result),
    )
    Text(
        Ui.t(lang, "Kaan can raise false alarms and can miss real problems. Your own ears and a mechanic's check come first.",
            "Kaan झूठा अलार्म दे सकता है और असली समस्या चूक भी सकता है। आपके अपने कान और मैकेनिक की जाँच पहले आती है।"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.enterRise(closingAt, result),
    )
}

/** "Look first at ..." is a guess keyed on a frequency range, so it is labelled as one and drawn quieter than the facts. */
@Composable
private fun PointerCard(pointer: String, lang: Language, modifier: Modifier = Modifier) {
    KCard(modifier) {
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
private fun RepeatCheckCard(record: CheckRecord, lang: Language, modifier: Modifier = Modifier) {
    KCard(modifier, container = MaterialTheme.colorScheme.surfaceVariant) {
        // How much evidence there is, as a word with the number it rests on; never a percentage.
        EvidenceStrength.line(record, lang)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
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
    // A blocked microphone leads: it needs a settings change before any retry can work, and the button below then matches the headline.
    val problems = Explainer.visibleProblems(result.problems).sortedBy { if (it.code == ProblemCode.MICROPHONE_BLOCKED) 0 else 1 }
    val text = rejectedText(problems, lang, result.earlierChecks)
    RejectedCard(text.headline, text.instruction, lang)
    if (problems.firstOrNull()?.code == ProblemCode.MICROPHONE_BLOCKED) {
        SecondaryButton(
            Ui.t(lang, "Open microphone settings", "माइक्रोफ़ोन सेटिंग खोलें"),
            onClick = { openAppSettings(context) },
        )
    }
    if (text.details.isNotEmpty()) MoreDetails(text.details, lang)
}

/**
 * One problem as the headline with its instruction under it, an open ring (a check that gave nothing, not an alarm)
 * and the plain fact that nothing was saved.
 */
@Composable
private fun RejectedCard(headline: String, instruction: String?, lang: Language) {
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
        if (instruction != null) {
            Text(instruction, style = MaterialTheme.typography.bodyMedium, color = palette.onContainer)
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

/**
 * One problem as a line under "More details". [earlierChecks] is how many normal checks the machine had before this
 * one: it reaches every problem, so each INCONSISTENT_BASELINE line says the same thing as the headline.
 */
private fun problemLine(problem: Problem, lang: Language, earlierChecks: Int = 0): String =
    channelPrefix(problem, lang) + Explainer.problemText(problem.code, lang, problem.channel, earlierChecks)

/** What a rejected check shows: the headline, the one instruction under it (if any), and the rest for "More details". */
private data class RejectedText(val headline: String, val instruction: String?, val details: List<String>)

/**
 * The first sentence of the first visible problem is the headline, and the next sentence of that same problem is
 * the instruction under it. Every other sentence and every other problem goes to [RejectedText.details]. A first
 * sentence longer than [HEADLINE_MAX_WORDS] words (or none) gives the plain headline, and the whole text goes to
 * the details. An instruction longer than [INSTRUCTION_MAX_WORDS] words stays in the details too. The rule counts
 * sentences and words, so English and Hindi get the same structure for the same problem.
 */
private fun rejectedText(problems: List<Problem>, lang: Language, earlierChecks: Int = 0): RejectedText {
    val generic = Ui.t(lang, "That check could not be used", "यह जाँच इस्तेमाल नहीं हो सकी")
    val first = problems.firstOrNull() ?: return RejectedText(generic, null, emptyList())
    val sentences = splitSentences(Explainer.problemText(first.code, lang, first.channel, earlierChecks))
    val lead = sentences.firstOrNull()?.takeIf { wordCount(it) <= HEADLINE_MAX_WORDS }
        ?: return RejectedText(generic, null, problems.map { problemLine(it, lang, earlierChecks) })
    val instruction = sentences.getOrNull(1)?.takeIf { wordCount(it) <= INSTRUCTION_MAX_WORDS }
    val remaining = sentences.drop(if (instruction == null) 1 else 2).joinToString(" ")
    val prefix = channelPrefix(first, lang)
    val firstDetails = if (remaining.isEmpty()) emptyList() else listOf(prefix + remaining)
    val others = problems.drop(1).map { problemLine(it, lang, earlierChecks) }
    return RejectedText(prefix + lead, instruction, firstDetails + others)
}

/** Splits at a full stop, question mark, exclamation mark or Hindi danda followed by a space. */
private fun splitSentences(text: String): List<String> =
    text.split(SENTENCE_BREAK).map { it.trim() }.filter { it.isNotEmpty() }

private fun wordCount(text: String): Int = text.split(' ').count { it.isNotBlank() }

/** The failure sentence in the language chosen now. A reason this version does not know shows the message it arrived with. */
private fun failureMessage(result: ResultUi.Failed, lang: Language): String =
    if (result.reason == FailureReason.UNKNOWN) {
        // The reason comes from the phone's system in English; label it so a Hindi reader knows what it is.
        Ui.t(lang, "Technical detail:", "तकनीकी जानकारी (अंग्रेज़ी में):") + " " + result.message
    } else {
        Ui.t(lang, result.reason.en, result.reason.hi)
    }

@Composable
private fun Failed(result: ResultUi.Failed, lang: Language) {
    KCard(
        modifier = Modifier.enterRise(0, result).mergedRow().asAnnouncedHeading(),
        container = MaterialTheme.colorScheme.errorContainer,
    ) {
        Text(
            Ui.t(lang, "Something went wrong", "कुछ गड़बड़ हो गई"),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(
            failureMessage(result, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

/** The ring's digit is sized from the ring, not from the system font, so it stays inside the ring on a short phone. */
@Composable
private fun ringDigitStyle(ring: Dp): TextStyle =
    TextStyle(fontSize = with(LocalDensity.current) { (ring * RING_DIGIT_FRACTION).toSp() }, fontWeight = FontWeight.Bold)

/** A ring sized to the screen: the recording screen has to fit its ring, two meters and a hint on a small phone. */
@Composable
private fun ringSize(heightFraction: Float): Dp =
    (LocalConfiguration.current.screenHeightDp * heightFraction).dp.coerceIn(MIN_RING, MAX_RING)
