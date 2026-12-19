package app.kaan.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/*
 * Small, named wrappers around Compose semantics, so a screen says what it means ("this is a heading",
 * "announce this when it changes") instead of repeating the same semantics block in a dozen places.
 * None of these change how anything looks.
 */

/** Marks a title as a heading so TalkBack's heading navigation can jump between sections. */
fun Modifier.asHeading(): Modifier = semantics { heading() }

/**
 * A polite live region: a screen reader says the text again whenever it changes, without interrupting.
 * Use it for a phase headline, a result or a hint that appears. Never put it on something that changes
 * every second (a countdown, a live meter): that would be read out dozens of times.
 */
fun Modifier.announce(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }

/** A heading that is also announced when it appears or changes: phase headlines and results. */
fun Modifier.asAnnouncedHeading(): Modifier = semantics {
    heading()
    liveRegion = LiveRegionMode.Polite
}

/** Names a whole screen, so a screen reader says where the user has arrived. */
fun Modifier.paneTitled(title: String): Modifier = semantics { paneTitle = title }

/** Reads a row (icon, words, date) as one item instead of one stop per child. */
fun Modifier.mergedRow(): Modifier = semantics(mergeDescendants = true) {}

/** Replaces everything drawn or labelled below with one spoken description. */
fun Modifier.spoken(description: String): Modifier = clearAndSetSemantics { contentDescription = description }

/**
 * A level bar read as a value: a position between 0 and 1 and, when known, a word for its state
 * ("Too quiet", "Good"). It is deliberately not a live region because the level changes continuously.
 */
fun Modifier.levelBar(level: Float, state: String?): Modifier = semantics {
    progressBarRangeInfo = ProgressBarRangeInfo(level.coerceIn(0f, 1f), 0f..1f)
    if (state != null) stateDescription = state
}
