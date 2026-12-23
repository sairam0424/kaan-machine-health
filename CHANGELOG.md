# Changelog

All notable changes to Kaan are recorded here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the version numbers are the app's `versionName`.

Kaan shows what changed from a machine's own normal. It does not detect faults and it does not say why a machine changed. No release below has been validated on a real running machine, and every decision threshold in it is an initial value, not a calibrated one.

Dates are Indian Standard Time (UTC+5:30). GitHub's API lists the 0.4.0 and 0.5.0 releases as published on 19 Dec because it reports UTC.

## [Unreleased]

## [0.6.0] - 2026-12-23

A new look, "Ink and Signal", accessibility work, and the fixes that reviews of both turned up. Nothing about scoring, thresholds or the words of a result has changed.

- Version 0.6.0 (versionCode 6). Android 8.0 or newer (minSdk 26, targetSdk 36). Permissions are the same as in 0.5.1: microphone, high-rate sensors and vibrate (the signed app also holds one internal permission of its own name that no other app can hold). No internet permission.
- Signed APK SHA-256: `5c85d4c3da3bdabd9e1344a99635f184d4a6073dc71ba6e8d19bdf165ef5dbfb` (1,672,777 bytes). Signing certificate SHA-256: `cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f` (the same key as 0.3.0 to 0.5.1), so it installs as an update. Built from `release/0.6.0` at 98767ee, one commit over a51528d (the merge of pull request 14); `main` differs from that commit only in Markdown files. On an emulator, installing the signed APK over the released 0.5.1 kept a saved machine and the Hindi setting; in a second run, with machine files made by 0.5.1's code placed on the emulator, it kept 14 checks of history.
- 345 automated JVM tests (signal core 95, decision logic and wording 237, laptop tool 13) and 29 JVM tests of the look run in CI; 31 instrumented tests were run by hand on an Android 11 emulator. 0.6.0 has not been installed on a real phone.
- A saved machine gains one value, where the history of its current normal starts. Files saved by earlier versions load as they are.

### Changed: the look, "Ink and Signal" (design system 2.0)

A new look on top of the accessibility work.

- Warm paper and ink replace the teal and green: colour now means status and nothing else (apart from the amber bar of the logo mark and the Delete actions, which reuse the "clearly different" colour and always carry words; Normal is a steel blue in the dark look, a petrol teal in the light one). A failure of the app itself (no microphone, an unreadable file, storage full) is now a plain inset card, no longer in the red of "clearly different". The four status colours were chosen to stay apart for colour-blind readers (closest pair about 16.6 light and 16.4 dark, against 1.8 and 2.6 before) and keep their shapes and words; the amber triangle gains a dark edge so it holds its shape on a pale card, and "no signal" is a broken ring with a dash.
- Light is the first look. Appearance, in the home menu, chooses Light, Dark or the phone's setting (saved on the phone). The window colour at launch is the light paper, so a phone in dark mode does not flash dark before a light app.
- Typefaces: Atkinson Hyperlegible Next for English and Noto Sans Devanagari for Hindi (variable fonts, three weights, about 375 KB together before compression; the signed APK is 1,672,777 bytes against 1,446,131 for 0.5.1). The type ladder is 28 / 20 / 18 / 16 / 14 sp; Hindi keeps the same instruction, reading and button sizes on taller lines, and sets the state word, names and small text one or two points larger. English typed into a Hindi screen (a machine name, the wordmark, "Kaan" inside a Hindi sentence) is set in the Latin face. The About screen carries the licence notice and the licence texts are in the app's assets.
- The primary button is ink, not a brand colour. Cards, the pinned bar and the language switch are flat (hairlines and outlines, no shadow or tint); the chosen language is an outlined segment, not a filled pill. The list fades into the pinned bar instead of being cut.
- The voice print: each machine card, the status card and every scored result draw the machine's usual shape (a hatched band: the average and spread of its normal checks) with the latest check's recorded changes over it, and where the line leaves the band, above it or below it, filled in the status colour. While a machine learns, each normal check adds a line (labelled Vibration and Sound) and the band appears with the third. A saved check keeps only its most changed bands, so the latest line is the usual shape with those changes applied; see the README, section 11a. The band's drawn minimum never stands for more than 3 dB, so a change Kaan reports is not hidden inside it, and the key under the picture wraps at large text.
- Home (the summary line wraps at large text sizes): a card is a tile with the status shape, the name, when it was checked, the state in words and the voice print. A machine that is clearly different has a heavier edge in its colour. The summary line gains a shape and a number for each flagged state. The pinned bar is "Add machine" alone (the sample link stays pinned only while there are no machines; with machines it moves into the menu).
- What changed: each row has an arrow in ink for the direction and a bar that starts with a hatched "usual" cell, so how far past usual it reaches is a length.
- Trend: the usual zone is hatched and named, the "clearly different" line is dashed and named, "Today" labels the newest point ("Latest" when that check is not from today) and is placed so it never covers another check, a key shows the three shapes, and the direction is a sentence under the chart.
- The check screen: a 30-tick dial (one tick per second), a tip, in a slot at least as tall as the hint, that turns into the quiet hint (in ink, no longer amber, and still the only extra live region), "of 30 seconds" under the dial (not inside it, where the ticks ran through it, and it now follows the text size), a live line of what the phone feels, and two meters of 24 cells. On a short screen, or at large text, the live line and the meters' title go so the meters stay in view, and on a short screen the dial is smaller and the gaps between the parts are tighter. At large text the hint stays in the pinned bar, as before.
- 29 JVM tests for the look in `app/src/test` (`:app:testDebugUnitTest`): every text pair at 4.5:1 and every control edge, status line and shape at 3:1, the colour-blind distance between the status colours (with a negative control that the old amber and red are flagged as too close), the voice-print arithmetic (including a weaker-than-usual change and how thick the usual band may be drawn), English words inside Hindi text, where the "Today" word on the trend goes (it never covers another check, line or ring) and when it reads "Latest" instead (the newest check is not from today), and the theme choice. Adds `junit` and `kotlin-test` as test-only dependencies of the app. The CI workflow runs them too (`:core-dsp:test :domain:test :tools:test`, then `:app:testDebugUnitTest`, then `:app:assembleDebug`).
- Not in this look yet: the pulse when a machine finishes learning, the morph between status colours, and any change to the haptics (the start and end buzz and the result's Confirm and Reject are as before). The language switch stays on the inner screens and the header controls stay 56 dp, because existing tests pin both.

### Added

- A "Last 5 seconds" spoken line (Hindi: "आख़िरी 5 सेकंड") for the last five seconds of a recording. Until now a screen reader heard "30 seconds to go", "10 seconds done, 20 to go" and "20 seconds done, 10 to go", and nothing new from second 20 until the very end. The recording ring is still not marked as a live region. The sentences live in `RecordingMilestone` in the domain module, so they are tested on a laptop and in CI; the first three are unchanged and pinned by a test. The line no longer ends on "30 seconds done, 0 to go".
- 345 JVM tests (signal core 95, decision logic and wording 237, laptop tool 13): 10 for the spoken sentences and 35 for the fixes below.
- 31 instrumented tests in `app/src/androidTest` (21 on the semantics tree and control sizes, 10 in `DesignSemanticsTest` on the tick dial, the learning picture, the Appearance choices, the voice-print key at double text size and the check screen on a small phone) (run on an Android 11 emulator; they are not part of CI, which neither runs nor compiles them). They check the semantics tree, not how anything sounds: while vibration is felt the check screen has exactly two live regions (its headline and the progress line) and the quiet-vibration hint is a third when it shows; the progress line is polite and a real 1 dp node, in English and Hindi; the ring (one item, saying the real second) is not live; a level meter is a range with a state word; a screen names itself and has its title as its one heading; the back button, the buttons, the language choice and a selectable tile are at least 56 dp (the primary button 64 dp); the language choice is two radio buttons whose spoken names start with what is drawn (a case-insensitive prefix, WCAG 2.5.3; nobody has tried voice control on it); a tappable card is a button; a tip is one stop without its bullet; a machine whose normal was learned again is not flagged for its old result; at double text size the pinned bar stays capped and the quiet hint stays in view under Cancel, while at normal text it stays in the body above the bar. The author's own check, whose patches are not kept in the repository: each of the 21 tests failed against at least one of 23 deliberate bugs in the app and passed again once the code was restored, and the JVM tests got the same treatment (22 bugs in the domain code).
- Debug and test dependencies `ui-test-junit4` and `ui-test-manifest` (managed by the Compose BOM). The release app does not include them; the debug build gains one empty exported test host activity.
- A guard in `app/build.gradle.kts`: the connected test tasks refuse to start unless `ANDROID_SERIAL` names an emulator, so a bare run cannot install on, and afterwards remove the app from, a real phone.

### Fixed

These were in the published 0.5.1 (found by two full reviews of this branch; the first four were also run on an emulator, with machines loaded into the app).

- After "Learn normal again" the home line, the machine list, the machine screen, the trend chart and the shared record still showed results scored against the old, discarded normal ("Clearly different", "1 to look at", a trend running across both normals). They now treat only checks scored since the normal was learned as the machine's answer: a machine waiting for its first check says "Ready for the first check", the trend and the shared record's recent list start at the new normal, "Share check record" is offered only when there is such a check, and the History list still shows everything. The boundary is a position in the history (`Machine.historyBeforeBaseline`, set the moment the normal is forgotten and at every baseline check), not a time, so a phone clock set back cannot hide new checks or bring old ones back. Machines saved by 0.5.1 that were never relearned with this version have no position yet and are still judged by comparing times, until their next baseline check, with two exceptions: a machine with no normal at all (reset in 0.5.1 and not yet taught again) has no current result, and a check made with the phone clock set back before the learning time gives the file its position, so that check is not hidden.
- A Stop, or leaving the app, that landed just as the recording ended could be ignored and the recording was still saved, after the screen had said nothing would be. It is now dropped. A Cancel or Back tapped after a Stop was already confirmed no longer re-opens a dialog whose "Keep recording" could not keep anything.
- Cancel during the countdown took up to a second to act, and a fast double tap on the button that starts a check cancelled it, because Cancel sits in the same place. Cancel now acts within 100 ms, and during a check's countdown a Cancel in the first 0.7 s is ignored (not on the field-recording screen, where Cancel is elsewhere).
- At larger text sizes (1.3x and up) the "very little vibration" hint was cut off or gone, and a phone pressed on a machine cannot be scrolled. It now sits in the pinned bar under Cancel (Cancel stays first, so a short screen scrolls the hint, not Cancel). At normal text size the hint stays in the body. The hidden progress line moved inside the ring's column, so the body is about 12 dp shorter at every text size.
- A tappable machine card is announced as a button, and each tip in the learning card is one screen-reader stop instead of two (the drawn bullet was read as "bullet").
- "Delete this machine" also removes a leftover temporary file from a crashed save (it holds the machine's data), and such files are swept away when the machines are loaded.
- A comment in `core-dsp` (`DriftThresholds`) said the thresholds "are calibrated on real machines"; it now says they are initial values, which is what the README and the About screen say.

### Documented, not changed

- The app is locked to portrait (`android:screenOrientation`). WCAG 1.3.4 asks apps not to restrict orientation unless essential; here it is a deliberate limit (see the README, section 11a).
- The language choice is spoken as "English" and "हिन्दी Hindi" on purpose (a name that starts with the drawn label, WCAG 2.5.3). A test guards that.

### Found, not fixed

- A Normal check records no changed band, so its line in the voice print is the machine's own average, not that check's reading.
- With Dark chosen, the system's starting window can show light paper for a moment before the app turns dark.
- On a 360 x 640 phone at text size 1.3x the Sound meter is below the fold while the quiet hint shows (Cancel and the Vibration meter stay in view). At normal text size both meters clear the fade above the pinned bar on a 360 x 640 phone, in English and in Hindi; two instrumented tests measure to the top of that fade (the Hindi one failed by about 20 dp before the dial and the gaps were tightened on short screens). A third pins the 1.3x part that holds.
- At 2.0x text the meters on the recording screen are partly below the fold: on a 1080 x 2340 phone the Sound meter is wholly below it and the caption under the Vibration meter is cut (the ring, the hint and Cancel stay in view). The ring's text keeps its normal size on purpose.
- A Cancel in the last fraction of a second of the countdown, while the sensors start, still asks "Stop this recording?".
- The controller's use of the cancel rules has no automated test (see the README); the rules and the wait are tested.
- Which failure message the user sees is chosen by matching English text across two files; the sample machine can never be checked only because the controller and the button say so; the "look first" frequency limits are written in two places that disagree; one explanation card lists possible causes ("running slower, without load, switched off") beside the line "Kaan shows what changed, not why". None of these was changed here.

### Still not done

- Nobody has run TalkBack on Kaan, in English or in Hindi, so it is not known how the spoken progress line sounds, whether TalkBack speaks a hidden line of that size at all, whether the card and tip fixes sound right, or whether TalkBack speaking through the phone's own speaker disturbs a check that is recording sound.
- The automated accessibility checks of the Compose test library (contrast, labels, target size by the framework) need Android 14 or later and have not been run; the emulator used here is Android 11.
- Hindi text is still unread by a native speaker.

## [0.5.1] - 2026-12-20

A motion pass over the whole app, and fixes from independent reviews of 0.5.0 and of this release candidate: clearer wording when an early baseline check may be the odd one, "yesterday" by calendar date, a 40-character limit on machine names, and a message for a sensor that gives no readings. Nothing that decides a result changed: the thresholds, the knock and frozen-sensor tests, the repeat rule and the evidence rule are as in 0.5.0.

- Version 0.5.1 (versionCode 5). Android 8.0 or newer (minSdk 26, targetSdk 36). Permissions are the same as in 0.5.0: microphone, high-rate sensors and vibrate (the signed app also holds one internal permission of its own name that no other app can hold). No internet permission.
- Signed APK SHA-256: `d04a3b6e1edf01b79ac2320c6eb75e61ba5ab7009d8df76a20521fe10d89c313` (1,446,131 bytes). Signing certificate SHA-256: `cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f` (the same key as 0.3.0, 0.4.0 and 0.5.0), so it installs as an update. Built from the `release/0.5.1` branch at ffaa78d (13 commits over c4b0cdc, which is 0.5.0 plus its documentation); merged to `main` as 1e2edb9 with an identical source tree, and published as the v0.5.1 release on 20 Dec 2026 at 18:13 IST.
- 300 automated JVM tests, 0 failures (signal core 95, decision logic and wording 192, laptop tool 13). The 39 tests added since 0.5.0 are all in decision logic and wording; no existing test was edited. The screens have no automated UI tests; they were checked on an emulator, and 0.5.1 also had a short smoke test on one real phone (see Known limits); nobody has judged how smooth the motion is on a phone.
- 0.5.0 stays published as an earlier release, with the numbers given in its own section below.

### Added

- A motion pass. Most durations come from one scale (a press answers in 80 ms and releases in 150 ms, a close takes 150 ms, an open 250 ms, a slow draw-in 400 ms, list steps are 40 ms apart and stop adding delay after 240 ms); the recording ring (300 ms) and the level meters (60 ms up, 260 ms down) have their own timings. None of the app's own motion loops; the only loops are Material's own spinners while a recording is analysed or a field recording is saved. What moves:
  - Screens. Going deeper slides the new screen in from the end by 24 dp while it fades in (250 ms), going back mirrors that, and the screen that leaves fades out (150 ms). A check and its result sit at the same depth, so a result fades in where the recording was, and "Check again" is not a slide backwards. The phases of one recording do not replay the transition. The leaving screen is removed from the accessibility tree while it goes (set in code, not tried with TalkBack).
  - Onboarding. Pages slide in 24 dp with a fade once the old page has left. The Kaan mark draws its five bars once on the welcome page, and not again when Back returns to it.
  - The English / Hindi switch. One pill slides to the other half, and the label colour follows it.
  - The verdict shape. On a fresh result the shape settles in from 88% of its size (it never grows past full size) while its mark draws in over 400 ms, starting 100 ms in. It plays only on a fresh result: a machine screen you come back to, the status pills and the rows show the finished shape.
  - Press feedback. Buttons and tappable cards shrink to 97% while pressed.
  - Live meters. The recording ring glides between values, the level meters rise in 60 ms and fall in 260 ms while the level read aloud stays the real one, and the step dots ease their fill (150 ms).
  - The get-ready countdown. The digit rolls up 16 dp as it changes, inside the ring's single spoken description.
  - Results and first run. The blocks of a scored result rise in 12 dp with a 40 ms stagger, in at most four steps. On first run the home screen's heading, steps, closing note and sample-machine button rise in a short staggered sequence.
  - Banners. The microphone-permission card, the microphone-allowed card, the sample-machine banner and the learning card open and close by growing and shrinking with a fade, so what is below them slides instead of jumping. "Learn normal again" swaps the learning card and the result the same way.
  - The trend chart and the change bars. The chart's line draws from left to right over 400 ms, the status shapes pop in behind it, one after another (their start times add up to at most 240 ms), and the selection ring grows in over 150 ms when the selected check changes. The change bars grow from empty on a fresh result (250 ms, one row after another). A finished chart and finished bars are drawn at their normal size.
  - Digits keep a fixed width (tabular figures) in the display, headline medium and small, title large and medium, and body large and medium text styles, so the countdown and other counters do not shift the text around them.
  - The phone's animation setting. When the phone has animations switched off (animator duration scale 0), screen changes, onboarding pages, banners, the countdown digit, the language pill, the ring and the meters jump to their end state instead of moving, and draw-ins start finished.
- An evidence line on the machine screen. Under a latest check that reads "A little different" or "Clearly different", the machine screen now shows the same "Evidence that it changed" line as the result screen (a word and the number of checks behind it, never a percentage). A check saved without evidence shows no line.
- A card on About and limits, "Why Kaan asks you to check again", in English and Hindi. It says that the first time a check stands out Kaan says "A little different" and asks for a check again; that "Clearly different" needs a check far from normal and the check just before it, made within 14 days, to have stood out too; and that the evidence line is a word (low, medium or strong) with the number of checks behind it, not a percentage or a chance.
- A sentence under the trend chart, in English and Hindi: a point above the solid line can still read "A little different", because Kaan says "Clearly different" only when the check just before it also stood out. The chart draws the raw distance, and the word is held back until a repeat.

### Changed

- Machine names stop at 40 characters. The name field stops at 40 and says "A name can have up to 40 characters." A pasted longer name is cut. The cut does not split an emoji's surrogate pair or a joined emoji sequence, a letter from its vowel sign or accent, or a Devanagari conjunct. The 40 is counted the way Android counts text, so an emoji can count as more than one. The Hindi line gives no number, because the count is not the number of letters a reader sees. Names already saved are not shortened, but a name wraps to at most three lines on a list card and on the machine screen and then ends in an ellipsis (a screen reader still reads all of it), and the shared check record cuts it to 40 characters.
- The notice dialog (shown when a save or delete fails) now has the heading "Please note" and an OK button in the chosen language ("ध्यान दें" and "ठीक है" in Hindi). Before, it had no heading and its button always read "OK".

### Fixed

- One odd early check could block every later one, and the message blamed the new check. While a machine has only one or two normal checks, a new check that differs strongly from them is refused. The refusal now also says that an earlier check may be the odd one and where the way out is: in the machine's menu, "Learn normal again" (the result screen has no such button). It still says to press the phone in the same spot. Every refused channel under "More details" uses the same wording. Detection and thresholds are unchanged.
- "Yesterday" followed the length of the gap, not the calendar. Any gap of 24 to 48 hours read "yesterday". Past the first hour it now follows the calendar date in the phone's time zone: a check from the day before today is "yesterday", even when it was under 24 hours ago, and a check from two dates back is "2 days ago", even when it was only just over 24 hours ago. Under an hour it is "just now" or minutes, never "yesterday".
- A sensor that starts but delivers nothing now ends with its own message, in English and Hindi: "The phone's vibration sensor started but gave no readings. Nothing was saved. Close other apps that use sensors or restart the phone, then try again." The screen's headline is still "Something went wrong"; before, the line under it was the general "Something went wrong while checking. Nothing was saved. Please try again."
- After the microphone permission prompt is answered, the machine page returns to the top, so the red permission card or the green allowed card is in view. The button that asks for the microphone is pinned at the bottom of a page that may be scrolled down, so the card could be out of sight and the tap seemed to do nothing.

### Known limits

- The motion and the new screens were checked on an emulator, including an update over 0.5.0 that kept the saved machine. On 20 Dec the signed 0.5.1 APK was installed fresh on one Realme 3 Pro (Android 11) and run through a short smoke test: the first-run pages, the sample machine, the English and Hindi switch, adding a machine, a 30-second check with the phone lying still (refused as expected, with the quiet-vibration hint shown while it recorded) and the notice box after leaving the app during a recording. It was not tried on a running machine, and nobody has judged how smooth the motion is on a phone. An update over an installed 0.5.0 has not been run on a real phone.
- There has been no TalkBack pass. The accessibility behaviour added here (the leaving screen hidden while it goes, the dialog heading, the name-limit line read out when typing stops) is set in code and has not been heard on a device.
- The Hindi text has not been read by a native speaker. That includes the texts new in 0.5.1: the early-baseline refusal, the silent-sensor message, the About card, the trend sentence, the dialog heading and the name-limit line.
- Nothing has been recorded on a real running machine, and every decision threshold is still an initial value, unchanged from 0.5.0. On 20 Dec one check with the Realme 3 Pro lying still was refused as too quiet ("Kaan felt almost no vibration..."), which is what the learning gate is for; the longer idle-phone retest (several checks) is still to do.

## [0.5.0] - 2026-12-20

The capture engine now leaves knocks and voices out of the average, refuses recordings with a frozen sensor or dropped audio, asks for a repeat before it says "Clearly different", and says how much evidence a flagged check has.

- Version 0.5.0 (versionCode 4). Android 8.0 or newer (minSdk 26, targetSdk 36). Permissions: microphone, high-rate sensors and vibrate (the signed app also holds one internal permission of its own name that no other app can hold). No internet permission.
- Signed APK SHA-256: `f856165249fd55deef25432900a825d5b24f9eb1c6cb34c3ab891cda32a35ab4`. Signing certificate SHA-256: `cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f` (the same key as 0.3.0 and 0.4.0). Built from `main` at 9103d6f.
- 261 automated JVM tests, 0 failures (signal core 95, decision logic and wording 153, laptop tool 13). The screens have no automated UI tests; they were checked by hand on an emulator.

### Added

- Knocks, touches and voices are left out of the average. A window (0.5 s on vibration, judged on the three axes together; 0.25 s on sound) is flagged when its level differs from the median of the 21 windows around it by more than 3 robust standard deviations and by more than half of that median. The spectrum segments that overlap a flagged window are dropped, both when a machine's normal is learned and when a check is scored. A disturbance of up to 10 windows in a row (5 s of vibration, 2.5 s of sound) is caught, also at the very start and end of a recording. A longer run can become its own reference and is then not flagged.
- A recording is refused, and is neither learned nor scored, when more than 30% of its windows are disturbed, or when fewer than three, or fewer than half, of its spectrum segments stay clean. The message is the existing one for an unsteady recording: hold the phone steady for vibration, wait for a steadier moment for sound.
- A recording is refused as unusable data when stuck readings cover more than 2% of it. On vibration that means all three axes repeating the same reading together for 8 samples or more (a frozen sensor). On sound it means one value repeating for 10 ms or longer (dropped audio). Repeated readings are not counted as a dropout where the signal is below the quality gate's steady level, such as a stopped machine or a phone lying still. A recording stuck for 98% or more of its length is not called a dropout either; it is judged as having no signal.
- A repeat rule. A check that would read "Clearly different" is shown as "A little different", and marked as waiting for a repeat, unless the check immediately before it was also flagged ("A little different" or "Clearly different"), was made within 14 days, and was made against the machine's current normal. A check scored against a normal that has since been discarded cannot confirm a new one. One odd check is not a trend.
- An evidence line on every flagged check, in English and Hindi: low, medium or strong. Low is a flagged check that no recent earlier flagged check backs up, usually the first one. Medium is a repeated change that only one of vibration and sound shows, or that moved every frequency together (which can be how the phone was held). Strong is a repeated change that both vibration and sound show and that is not a flat shift. It is a rule over what the detector saw, not a probability. It appears above the repeat advice on the result screen and in the shared record.
- Each check now stores whether it is waiting for a repeat and its evidence level, and each machine stores when its current normal was completed. Machine files saved by 0.3.0 and 0.4.0 still open with their history intact (the schema version is unchanged and the new fields have defaults).
- The laptop tool logs how the vibration is shared between the phone's three axes. The figure is for learning from real recordings and is not used to judge a check.

### Changed

- A single strong change no longer reads "Clearly different" on its own. It reads "A little different" until a repeat agrees. Two existing test assertions (CheckEngineTest and LifecycleEndToEndTest) were changed on purpose for this.
- The laptop tool's comparison table still judges each capture alone, because it is used to calibrate; the app applies the repeat rule.

### Not validated

- Nothing has been recorded on a real running machine. The thresholds (30% disturbed, 2% stuck, 3 robust standard deviations, the 14-day repeat window) are initial values checked on synthetic recordings only. The repeat rule is justified by a simulation, not by field data, and the simulation script is not kept in the repository, so its figures cannot be reproduced from it.
- A disturbance longer than 10 windows in a row can become its own reference and is then not flagged.
- The new evidence line on a freshly scored result has not been seen on a device. The emulator has no real vibration or sound.
- The Hindi text, including the new evidence lines, has not been read by a native speaker.
- The TalkBack pass and the idle-phone retest on the Realme 3 Pro are still to do.

## [0.4.0] - 2026-12-20

The redesigned interface from 0.3.0 merged with the accessibility and plain-wording work.

- Version 0.4.0 (versionCode 3). Signed APK SHA-256: `a6d9b8099bf4212c99ee204386d47ee76291cf994eef162830480e76ded3e1a3`. Signing certificate SHA-256: `cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f`. Built from `main` at 0b02f37. It installs over 0.3.0.
- 185 automated JVM tests (signal core 57, decision logic and wording 116, laptop tool 12).

### Added

- An About and limits screen, reached from the menu. It says Kaan was tried on made-up signals and a phone lying still, not on a real running machine.
- Earlier check and Later check buttons on the trend chart. The chart states a direction only from 4 or more readings.
- More screen-reader support: more headings, spoken announcements for each phase of a check, and meters, rings and steps that read as one item with a word and a range. (0.3.0 already gave each screen a title and a heading, and announced the result.)
- The language switch is announced as a group named "Language" (it was already a two-option radio control in 0.3.0), and the default language follows a phone set to Hindi.
- A longer get-ready countdown (5 s instead of 3 s) before the first three checks of a machine.
- A guided loop: after a normal check the main button records the next one, and a flagged result offers "Check again" first.
- A rejected check shows one plain problem and what to do next, with the rest behind "More details", and an "Open microphone settings" button when the microphone is the problem. Failure reasons are shown in the language chosen now.
- The get-ready screen warns to press the phone only on a part that is still and cool, and to stay clear of moving parts.

### Changed

- The wording says "normal" instead of "healthy", and "check record" instead of "health record".
- The result shows the status word once, with "from this machine's normal" under it. A normal result keeps its whole label, "Normal for this machine".
- Change rows lead with a plain sentence, with the frequency and decibel figures on a small second line.
- Dates are 24-hour and day first, with Hindi month names in Hindi. The history list and the shared record use one format.
- "See a sample machine" is pinned in the bottom bar under "Add machine" while no sample machine exists. The sample is a neutral EXAMPLE card, sorted after the real machines. Real machines are sorted by need, with changed ones first.
- The new-machine dialog says why "Add" is off until the machine is named.
- The home summary icon shows the worst status among the machines that need a look, where 0.3.0 always showed the same icon. (The wording that counts how many machines were checked and does not read as an all-clear was already in 0.3.0.)
- Text up to 200% and phones down to 360 dp wide were handled in the layouts, and checked on an Android 11 emulator.

### Not validated

- Not validated on a real running machine. The decision thresholds are initial values, and the "no machine signal" line was measured on one phone (Realme 3 Pro).
- The Hindi text has not been read by a native speaker.
- Screen-reader (TalkBack) behaviour and the idle-phone test on a real phone are still to be verified.

## [0.3.0] - 2026-12-19

The first tagged release: a prototype build.

- Version 0.3.0 (versionCode 2). Signed, R8-minified APK SHA-256: `088599c325ee53e71aee2bc66625a5670ad599f9bd11463e6df8afbf95a73272`. Signing certificate SHA-256: `cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f`. Built from `main` at b556236 (PR #4).
- 176 automated tests (signal core, decision logic, wording, laptop tool).

### Added

- The Android app. Press the phone on a pump, mill or motor for 30 seconds. It records the accelerometer and the microphone, learns that machine's own normal from 3 checks, and then shows how each check differs from that normal by frequency band. It shows what changed, not why. Everything is analysed on the phone, and the app has no internet permission. Android 8.0 or newer.
- English and Hindi, light and dark themes, onboarding, a labelled example machine, a guided 30 s check with live meters, a result that says what changed, a history and a trend chart.
- A Field recording screen that saves labelled raw recordings, and a laptop tool that analyses them.
- An Apache-2.0 licence, a launcher icon, and CI that runs the tests and builds the debug APK on every push to `main` and every pull request.

### Corrected before this first release

These were corrected in review before the first tag; no earlier tagged release had them.

- A blocked microphone is told apart from a quiet machine, and a machine's normal is tied to the microphone it was learned on.
- The quiet-machine hint follows what the phone feels now, the microphone banner clears after the permission is turned on, and "delete all" reports truthfully.
- No raw recording is kept from ordinary checks, and storage errors no longer crash the app.

### Not validated

- Not validated on a real running machine. The decision thresholds are initial values, and the "no machine signal" line was measured on one phone (Realme 3 Pro).
- The Hindi text has not been read by a native speaker.
- TalkBack announcements and the idle-phone gate test on a real phone are still to be verified.

## Before 0.3.0

Work started on 15 Dec 2026 and was merged to `main` in four pull requests between 17 and 19 Dec, without a tag: the prototype (#1), review and verify fixes (#2), real-phone fixes with the trend chart, icon and CI (#3), and the redesigned interface (#4). 0.3.0 is the first tag and contains all of it.

[Unreleased]: https://github.com/sairam0424/kaan-machine-health/compare/v0.6.0...HEAD
[0.6.0]: https://github.com/sairam0424/kaan-machine-health/compare/v0.5.1...v0.6.0
[0.5.1]: https://github.com/sairam0424/kaan-machine-health/compare/v0.5.0...v0.5.1
[0.5.0]: https://github.com/sairam0424/kaan-machine-health/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/sairam0424/kaan-machine-health/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/sairam0424/kaan-machine-health/releases/tag/v0.3.0
