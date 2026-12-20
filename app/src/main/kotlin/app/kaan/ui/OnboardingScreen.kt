package app.kaan.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kaan.AppController
import app.kaan.domain.CheckEngine
import app.kaan.domain.Language
import app.kaan.ui.components.KCard
import app.kaan.ui.components.KaanMark
import app.kaan.ui.components.PlacementIllustration
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.StepDots
import app.kaan.ui.components.TextAction
import app.kaan.ui.motion.LocalReduceMotion
import app.kaan.ui.motion.Motion
import app.kaan.ui.theme.Dimens

private const val PAGES = 3

/** How far a page travels while it slides in, in the direction the user is moving. */
private val PAGE_SLIDE_DISTANCE = 24.dp

/** The new page waits for the old one to leave, so the two are never readable on screen together. */
private const val PAGE_ENTER_DELAY_MS = Motion.EXIT_MS

/**
 * Three short pages shown once: pick a language, see how a check is taken, and read what Kaan can
 * and cannot do. Skip jumps to the last page, so the limits are always seen once, and Back steps back.
 * Nothing is asked of the phone here: the microphone permission is requested only when the user first
 * records, where its reason is obvious.
 */
@Composable
fun OnboardingScreen(c: AppController) {
    val lang = c.language
    var page by remember { mutableIntStateOf(0) }
    // The mark's draw-in is the signature moment: it plays once, not again when Back returns to page 1.
    var hasLeftWelcome by remember { mutableStateOf(false) }
    LaunchedEffect(page) { if (page > 0) hasLeftWelcome = true }
    BackHandler(enabled = page > 0) { page -= 1 }

    ScreenFrame(
        title = "Kaan",
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        // One scroll state per page, so each page opens at its top (a page never inherits the last one's offset).
        scrollKey = page,
        bottomBar = {
            val last = page == PAGES - 1
            PrimaryButton(
                if (last) Ui.t(lang, "Start", "शुरू करें") else Ui.t(lang, "Next", "आगे"),
                onClick = { if (last) c.finishOnboarding() else page += 1 },
            )
            if (!last) {
                TextAction(
                    Ui.t(lang, "Skip", "छोड़ें"),
                    onClick = { page = PAGES - 1 },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        },
    ) {
        StepDots(
            done = page + 1,
            total = PAGES,
            modifier = Modifier.padding(top = 4.dp),
            description = Ui.t(lang, "Page ${page + 1} of $PAGES", "$PAGES में से पन्ना ${page + 1}"),
        )
        OnboardingPages(page = page, c = c, lang = lang, animateMark = !hasLeftWelcome)
    }
}

/**
 * The page body. Moving on slides the new page in from the end by 24 dp while it fades in, going back
 * mirrors that, and the old page fades out first. A page that is leaving is hidden from a screen reader,
 * so only the page that arrived is read. With motion reduced the pages simply swap.
 */
@Composable
private fun OnboardingPages(page: Int, c: AppController, lang: Language, animateMark: Boolean) {
    val isReduced = LocalReduceMotion.current
    val slidePx = with(LocalDensity.current) { PAGE_SLIDE_DISTANCE.roundToPx() }
    AnimatedContent(
        targetState = page,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { pageTransition(isForward = targetState > initialState, slidePx = slidePx, isReduced = isReduced) },
        contentAlignment = Alignment.TopStart,
        label = "onboardingPage",
    ) { shown ->
        Column(
            Modifier.fillMaxWidth().hiddenWhile(isLeaving = shown != page),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            when (shown) {
                0 -> Welcome(c, lang, animateMark)
                1 -> HowItWorks(lang)
                else -> WhatToExpect(lang)
            }
        }
    }
}

/** Fade-through with a short slide. No size animation: the pages are top-aligned, so nothing moves when the height changes. */
private fun pageTransition(isForward: Boolean, slidePx: Int, isReduced: Boolean): ContentTransform {
    if (isReduced) return ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
    val offsetX = if (isForward) slidePx else -slidePx
    val enter = slideInHorizontally(tween(Motion.ENTER_MS, PAGE_ENTER_DELAY_MS, Motion.Enter)) { offsetX } +
        fadeIn(tween(Motion.ENTER_MS, PAGE_ENTER_DELAY_MS, Motion.Enter))
    val exit = fadeOut(tween(Motion.EXIT_MS, easing = Motion.Exit))
    return ContentTransform(enter, exit, sizeTransform = null)
}

/** Takes a leaving page out of the semantics tree; the page stays drawn until its fade ends. */
private fun Modifier.hiddenWhile(isLeaving: Boolean): Modifier =
    if (isLeaving) clearAndSetSemantics { } else this

@Composable
private fun Welcome(c: AppController, lang: Language, animateMark: Boolean) {
    // Fixed when this page first appears, so a flag that flips mid-draw-in cannot cut the mark short.
    val drawInMark = remember { animateMark }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        KaanMark(size = 120.dp, animateIn = drawInMark)
        Text(
            Ui.t(lang, "Know when a machine changes", "जानें कि मशीन में कब बदलाव होता है"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.asAnnouncedHeading(),
        )
        Text(
            Ui.t(lang, "Press your phone on a pump, mill or motor. Kaan listens and feels, learns how that machine normally behaves, and tells you when it changes.",
                "फ़ोन को पंप, चक्की या मोटर पर दबाएँ। Kaan सुनता और महसूस करता है, सीखता है कि वह मशीन आम तौर पर कैसे चलती है, और बदलाव होने पर बताता है।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    Text(
        Ui.t(lang, "Choose your language", "अपनी भाषा चुनें"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.asHeading(),
    )
    LanguageChoices(c, lang)
}

/**
 * Two big single-choice tiles. The chosen language is filled and carries a drawn tick (not a typed
 * one), and a screen reader says "English, radio button, selected".
 */
@Composable
private fun LanguageChoices(c: AppController, lang: Language) {
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChoiceTile(
            text = "English",
            selected = lang == Language.EN,
            onClick = { c.chooseLanguage(Language.EN) },
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.titleMedium,
        )
        ChoiceTile(
            text = "हिन्दी",
            selected = lang == Language.HI,
            onClick = { c.chooseLanguage(Language.HI) },
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.titleMedium,
            spokenName = "हिन्दी Hindi",
        )
    }
}

@Composable
private fun HowItWorks(lang: Language) {
    Text(
        Ui.t(lang, "How a check works", "जाँच कैसे होती है"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.asAnnouncedHeading(),
    )
    PlacementIllustration(
        description = Ui.t(lang, "A phone lying flat on the body of a machine.", "मशीन की बॉडी पर सपाट रखा हुआ फ़ोन।"),
        height = 170.dp,
    )
    KCard {
        Point("1", Ui.t(lang, "Press the phone flat on the machine body while it runs normally.", "मशीन के सामान्य रूप से चलते समय फ़ोन को उसकी बॉडी पर सपाट दबाएँ।"))
        Point("2", Ui.t(lang, "Hold steady for 30 seconds. Mark the spot with tape and use it every time.", "30 सेकंड स्थिर रखें। जगह पर टेप से निशान लगाएँ और हर बार वही इस्तेमाल करें।"))
        Point("3", Ui.t(lang, "Record ${CheckEngine.BASELINE_CHECKS} normal checks. After that, each check tells you if it is still normal.",
            "${CheckEngine.BASELINE_CHECKS} सामान्य जाँचें रिकॉर्ड करें। उसके बाद हर जाँच बताती है कि वह अब भी सामान्य है या नहीं।"))
    }
}

/** One numbered point, read by a screen reader as a single item (the number and the sentence together). */
@Composable
private fun Point(marker: String, text: String) {
    Row(Modifier.mergedRow(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Text(marker, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The last page: the same three honesty cards the About screen shows, so the two always say the same thing. */
@Composable
private fun WhatToExpect(lang: Language) {
    Text(
        Ui.t(lang, "What to expect", "क्या उम्मीद रखें"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.asAnnouncedHeading(),
    )
    LimitsCards(lang)
}
