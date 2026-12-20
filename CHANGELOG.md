# Changelog

All notable changes to Kaan are recorded here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the version numbers are the app's `versionName`.

Kaan shows what changed from a machine's own normal. It does not detect faults and it does not say why a machine changed. No release below has been validated on a real running machine, and every decision threshold in it is an initial value, not a calibrated one.

Dates are Indian Standard Time (UTC+5:30). GitHub's API lists the 0.4.0 and 0.5.0 releases as published on 19 Dec because it reports UTC.

## [Unreleased]

Nothing yet.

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

[Unreleased]: https://github.com/sairam0424/kaan-machine-health/compare/v0.5.0...HEAD
[0.5.0]: https://github.com/sairam0424/kaan-machine-health/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/sairam0424/kaan-machine-health/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/sairam0424/kaan-machine-health/releases/tag/v0.3.0
