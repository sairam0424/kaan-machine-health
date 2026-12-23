# Kaan: the ustaad's ear for every small machine

[![ci](https://github.com/sairam0424/kaan-machine-health/actions/workflows/ci.yml/badge.svg)](https://github.com/sairam0424/kaan-machine-health/actions/workflows/ci.yml)

**iQOO Builders Cup, India Edition | Track: Open Innovation | Team: Not-Human's (solo lead)**
**Status: working prototype, release 0.6.0 (23 Dec 2026; [get the app](#get-the-app), or the [v0.6.0 release page](https://github.com/sairam0424/kaan-machine-health/releases/tag/v0.6.0)). Built and tested on synthetic recordings and an emulator; an earlier build was also run on one real phone (idle), and 0.5.1 had a short smoke test on that phone on 20 Dec (screens and one check lying still; see section 3a). 0.6.0 has been checked on an emulator only. Not yet validated on real machines: see [section 3a](#3a-what-exists-today).**

**0.6.0 has a new look ("Ink and Signal") and accessibility work.** How a check is judged has not changed since 0.5.0. See [what is new in 0.6.0](#what-is-new-in-060-23-dec-2026).

> Hold your phone to a pump, mill or motor for 30 seconds. Kaan learns that machine's normal, then tells you when it changes.

*Kaan (कान) means "ear" in Hindi. An ustaad is the master mechanic who can tell a sick machine by its sound.*

## Get the app

Kaan 0.6.0 is a prototype for Android phones. You install it from a signed APK on the GitHub release page. It has not been tried on a real running machine yet (see [section 3a](#3a-what-exists-today)).

- **Release page:** https://github.com/sairam0424/kaan-machine-health/releases/tag/v0.6.0 (version name 0.6.0, version code 6, published 23 Dec 2026). The earlier release v0.5.1 (version code 5, the previous look) stays available at https://github.com/sairam0424/kaan-machine-health/releases/tag/v0.5.1.
- **File:** `app-release.apk`, 1,672,777 bytes: https://github.com/sairam0424/kaan-machine-health/releases/download/v0.6.0/app-release.apk. The release also carries `kaan-0.6.0-sha256.txt`.
- **Needs:** Android 8.0 (API 26) or newer, with an accelerometer and a microphone. A phone whose vibration sensor delivers less than about 95 Hz, or whose microphone records at less than 32 kHz, is told it is too slow for Kaan and cannot check machines.
- **No account, no internet:** there is nothing to sign up for, and the app does not ask for the internet permission, so it cannot upload anything on its own (you can still share a check record as text yourself).
- **Permissions, three that matter to you (and no internet):** the microphone, asked the first time a check (or a Field recording) is started, not when the app opens; high-rate sensors, a normal permission granted at install, without which Android 12 and newer limits the accelerometer to 200 Hz; and vibration, for the short buzz when a check starts and ends. The signed app also holds one internal permission of its own name (`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, added by an AndroidX library), which only this app can use.
- **Source and licence:** this repository, Apache License 2.0. To build it yourself, see [section 7a](#7a-build-test-and-run).

### Check the file before you install it

The SHA-256 of the 0.6.0 `app-release.apk` is:

```
5c85d4c3da3bdabd9e1344a99635f184d4a6073dc71ba6e8d19bdf165ef5dbfb
```

(The files of earlier releases have their own SHA-256, given in the [CHANGELOG](CHANGELOG.md).)

Compute it on the downloaded file and compare it character by character:

```
shasum -a 256 app-release.apk                      # macOS
sha256sum app-release.apk                          # Linux
Get-FileHash app-release.apk -Algorithm SHA256     # Windows PowerShell
```

GitHub's record of the asset carries the same digest. A matching checksum shows that the file is the one that was published. It does not show that the app is safe, or that it has been tried on a real machine.

To see which key signed it, run `apksigner verify --print-certs app-release.apk` (`apksigner` comes with the Android SDK build-tools). The signer certificate SHA-256 should be:

```
cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f
```

0.3.0, 0.4.0, 0.5.0, 0.5.1 and 0.6.0 are all signed with this certificate. It is the project's own signing key, not one vouched for by a store, so it shows that a file comes from the same signer as the earlier releases, not who that signer is.

### Install, or update over an older version

1. Download `app-release.apk` on the phone, or copy it over from a computer.
2. Open it. Android may ask you to allow installs from the app you opened it with (the browser or the file manager). From Android 8.0 this is a setting per app, and you can turn it off again afterwards.
3. If an earlier release is already installed, install over it and do not uninstall first. All releases use the same signing certificate and 0.6.0 has the highest version code (6), so Android treats it as an update and the machines saved on the phone are kept. 0.6.0 adds one value to a saved machine (where the history of its current normal starts); files saved by earlier versions load as they are. We checked the upgrade from 0.5.1 to 0.6.0 on an emulator, and saved machines and their history were kept; the upgrades from 0.4.0 to 0.5.0 and from 0.5.0 to 0.5.1 were checked the same way. A direct upgrade from 0.3.0, and any upgrade on a real phone, were not checked (the phone used for the smoke test had a debug build, which Android cannot update, so 0.5.1 was installed fresh there). A unit test covers loading a check record saved before the repeat rule existed. Uninstalling deletes the saved machines: they live only on the phone and backup is switched off.

## What is new in 0.6.0 (23 Dec 2026)

0.6.0 changes how Kaan looks and what it gives a screen reader. How a check is judged has not changed since 0.5.0. The full list is in the [CHANGELOG](CHANGELOG.md).

- **A new look, "Ink and Signal".** Warm paper and ink, with colour kept for status. Each of the four answers has its own shape, word and colour. New typefaces for English and Hindi, and a light look first ([section 11a](#11a-design-of-the-app)). 0.5.1 followed the phone's dark mode; 0.6.0 opens in the light look until you choose Dark or the phone's setting under Appearance in the home menu.
- **A picture of each result.** On the machine cards and the result, the machine's usual range is a hatched band, with the changes Kaan recorded for the latest check drawn over it. After a Normal check the line is just the machine's average.
- **A clearer check screen and trend.** A dial with one tick per second, meters that stay in view on a small phone at normal text size, and a trend chart whose newest point says "Today" or "Latest".
- **Accessibility and fixes.** For screen readers, a "Last 5 seconds" line during a recording (not tried with TalkBack); the quiet-vibration hint stays in view at larger text; a machine whose normal was learned again is no longer shown with results from the old one; Stop and Cancel behave more reliably.

**What is not verified in 0.6.0:**

- It was checked on an Android 11 emulator only. It has not been installed on a real phone.
- No check has been recorded on a real running machine. 345 JVM tests of the signal code, decision code and laptop tool, 29 JVM tests of the look and 31 instrumented tests on an emulator pass on the release source. Every decision value is still an initial value, not calibrated.
- TalkBack has not been run, and the Hindi text has not been read by a native speaker.
- With the quiet-vibration hint showing, the Sound meter is below the fold at text size 1.3x on a 360 x 640 phone.
- Updating was tried only from 0.5.1 on an emulator, not from 0.3.0 or 0.4.0 directly and not on a real phone.

## What is new in 0.5.1 (20 Dec 2026)

0.5.1 adds short, calm motion to the screens and fixes found in independent reviews of 0.5.0. Nothing that decides a result changed: the thresholds, the knock and frozen-sensor tests, the repeat rule and the evidence rule are as in 0.5.0, and Kaan still shows change from a machine's own normal, never a fault. The full list is in the [CHANGELOG](CHANGELOG.md).

- **Motion.** Screens slide in the direction you move (a check and its result fade instead), the English / Hindi switch slides, the verdict shape settles in once on a fresh result, buttons and tappable cards shrink slightly while pressed, the countdown digit and the live meters move like a counter and a meter, and the trend chart and change bars draw in. When the phone has animations switched off, the app's own transitions are skipped and draw-ins start finished.
- **A refused check while the normal is still being learned.** With only one or two normal checks on file, a new check that differs strongly is refused. The message now says an earlier check may be the odd one, and where the way out is: "Learn normal again" in the machine's menu.
- **"Yesterday" follows the calendar.** A check from the day before today reads "yesterday" even when it was under 24 hours ago, and one from two dates back reads "2 days ago".
- **Machine names stop at 40 characters.** The cut does not split an emoji or a letter from its vowel sign.
- **A sensor that gives no readings** now ends with its own message, which also says nothing was saved, instead of "Something went wrong".
- **Smaller changes.** The machine page returns to the top after the microphone prompt, so the permission card is in view. The machine screen shows the same evidence line as the result screen under a flagged check. About and limits has a card on why Kaan asks you to check again. The trend caption says a point above the solid line can still read "A little different". The notice dialog has a heading and an OK button in the chosen language.

**What is not verified in 0.5.1:**

- The motion and the new screens were checked on an emulator. On 20 Dec the signed 0.5.1 APK was installed fresh on one Realme 3 Pro (Android 11) and run through a short smoke test: the first-run pages, the sample machine, the English and Hindi switch, adding a machine, a 30-second check with the phone lying still (refused as expected, with the quiet-vibration hint shown while it recorded) and the notice box after leaving the app during a recording. It was not tried on a running machine, and nobody has judged how smooth the motion is on a phone.
- No check has been recorded on a real running machine. 300 JVM tests pass on the release tree (core-dsp 95, domain 192, tools 13), and none of them runs a screen. Every decision value is still an initial value, not calibrated.
- A TalkBack pass, and a re-test of an idle phone on a table (Realme 3 Pro), have not been done. The Hindi text, including the texts new in 0.5.1, has not been read by a native speaker.

## What is new in 0.5.0 (20 Dec 2026)

0.5.1 includes everything in this section, which first shipped in 0.5.0 (still available as an earlier release); the numbers below are the 0.5.0 numbers.

0.5.0 changes how a check is judged. It does not change what Kaan claims: it still shows change from a machine's own normal, never a fault. The constants are in Known limits under [section 3a](#3a-what-exists-today); this is the short list.

- **Knocks and voices are left out of the average.** The recording is cut into short stretches (0.5 s for vibration, 0.25 s for sound). A stretch whose level jumps far away from the stretches around it is left out of the spectrum average, together with the spectrum segments that touch it. If more than 30% of the stretches are disturbed, or too few clean segments remain, the check is refused with a try-again message and nothing is saved. A disturbance longer than about 10 stretches (5 s of vibration, 2.5 s of sound) is not caught by this test.
- **A frozen sensor or dropped audio is refused.** All three accelerometer axes repeating one reading for 8 or more samples in a row, or the audio repeating one value for 10 ms or more, counts as stuck. When there is a signal, more than 2% stuck refuses the check, with the message "The phone returned unusable data. Try again."
- **A first strong change waits for a repeat.** A check that would read "Clearly different" is shown as "A little different" and asks for a repeat, unless the check immediately before it, made against the machine's current normal within the previous 14 days, was also flagged.
- **A flagged check carries an evidence line**, in English and Hindi: low (the first flagged check), medium (it repeated, but only one of vibration and sound shows it, or every frequency moved together) or strong (it repeated, both show it, and it is not a flat shift). It is a fixed rule over what the detector saw, not a probability and not written by a language model. It also appears in the text a technician shares.
- **Start and end of a recording.** The knock test keeps its comparison window full at both ends of a recording (shifted inward, not mirrored). A ten-stretch disturbance at the very start is caught and an eleven-stretch one is not, as the tests show.

**What is not verified in 0.5.0:**

- No check has been recorded on a real running machine. The new rules were tried on synthetic recordings and in unit tests: 261 JVM tests pass on the release tree (core-dsp 95, domain 153, tools 13), and none of them runs a screen.
- Every value (stretch lengths, the 30% and 2% limits, the 14 days, the evidence rule) is an initial value, not calibrated on running machines.
- The evidence line on a freshly scored result has not been seen on a device, and the Hindi text, including that line, has not been read by a native speaker.
- The 0.5.0 screens were checked on an emulator only. A re-test of an idle phone on a table (Realme 3 Pro) with the new engine, and a TalkBack pass, have not been done.

## 1. The problem

Small machines run India's livelihoods: borewell pumps, flour and rice mills, workshop motors, compressors, sewing and cutting machines. Many of them are run until they break; this is our starting premise, not something we measured.

- Industrial condition-monitoring sensors cost too much and need installation, so small owners do not buy them.
- The real "sensor" is an experienced mechanic who can hear that something has changed. That skill is scarce and not always nearby.
- When the mechanic is not around, the first warning is a breakdown at the worst moment: sowing season, an order deadline, a market day.

## 2. Who has it

- **Machine owners:** farmers with borewell pumps, mill and workshop owners, small manufacturers.
- **Service technicians (mistris):** one technician looks after dozens of machines and has no record of how each one has changed over time.

## 3. What Kaan does

1. **Check (30 seconds):** the user holds the phone against the machine. Kaan records contact vibration and sound.
2. **Learn the normal:** the first 3 checks, taken while the machine runs normally, become that machine's own baseline. From the second check on, a check that differs strongly from the earlier ones is refused, so a bad check is unlikely to become "normal". The first check has nothing to compare with, so it is guarded by the quality checks only (including a signal floor measured on one phone; see the limits below), not by a comparison with earlier checks. No labelled fault data is needed.
3. **Score the drift:** on every later check Kaan measures how far the machine has moved from its own normal, per frequency band, and reports Normal, A little different, Clearly different, or No signal. One odd check is not a trend, so "Clearly different" is shown only when the check before it (within two weeks, against the machine's current normal) was also flagged; the first time a check looks that strong it is shown as "A little different" and asks for a repeat. A flagged check also carries an evidence line: low, medium or strong, saying whether it is the first check that stands out or a repeat, whether vibration and sound both show it, and whether every frequency moved together (which pressing the phone differently can also do). "Strong" needs a repeat, both channels and no flat shift; a first flagged check is always "low". It is a rule over what the detector saw, not a probability.
4. **Explain:** if it has drifted, Kaan names the channel and frequency range that changed, by how many dB, and, only when the result is "Clearly different" and the strongest change is an increase, offers a generic place to look first (for example "Look first at belts, the coupling and loose parts."). These pointers are heuristics keyed on the channel and frequency range of the strongest change; they are not findings about the machine.
5. **Record:** Kaan builds a one-page record (machine, today's result, recent history) that the technician can share as text. Reading the motor nameplate with the camera is planned, not built.

**What we claim and what we do not.** Kaan detects *change from a machine's own normal*. It does not diagnose faults, and it does not replace a mechanic. It shows the owner what changed from the machine's own normal and, when a change repeats, suggests asking a mechanic; that advice has not been tested on a running machine.

### 3a. What exists today

| Built and tested | Planned, not built |
|---|---|
| Signal core in pure Kotlin: FFT, Welch spectra, band powers, anti-aliasing, quality gate | Nameplate scan with the camera |
| Per-machine baseline, drift scoring, baseline consistency check | On-device LLM wording (today the text is fixed English and Hindi templates) |
| Android app (Kotlin, Jetpack Compose): onboarding, a sample machine, guided 30-second check with live signal meters, result with what changed, history and trend chart, share, an About and limits screen, English / Hindi, light and dark | Placement guidance and per-placement baselines (today: one baseline per machine, "use the same spot") |
| Field recording screen to record raw field data, and a laptop tool that analyses it with the same code | PDF export |
| Knock, voice and frozen-sensor handling: disturbed stretches are left out of the average, and a recording with more than 30% disturbed stretches or more than 2% frozen readings is refused; "Clearly different" needs a flagged check before it; an evidence line on flagged checks | A test of whether a learned audio model beats the current detector, on real recordings |
| In 0.6.0 (0.5.1 was gated on 300 tests and had no instrumented test): 345 automated JVM tests and 29 more JVM tests of the look (all run by CI), and 31 instrumented screen-reader and layout checks run by hand (not in CI); 0.6.0 has been run on an emulator only; 0.5.1 had a short smoke test on one real phone; earlier builds ran on that phone idle | Calibration and validation on real machines |

Known limits, stated plainly:

- **The decision thresholds are initial values, not calibrated.** Independent review simulations suggest a healthy machine may show "a little different" fairly often if hand placement varies by about 3 dB. They have not been calibrated on real recordings; the laptop tool has a `scatter` command that measures how much repeat checks of an unchanged machine differ band by band (to check the 2 dB spread floor) and an `evaluate` command that scores recordings against a baseline with the current thresholds.
- **The knock, voice, frozen-sensor and repeat rules use initial values from other fields, not from running machines.** A stretch of 0.5 s (vibration) or 0.25 s (sound) counts as disturbed when its level differs from the median of the 21 stretches around it (itself included; shifted inward at the two ends so none is counted twice) by more than half of that median and by more than three robust standard deviations. A recording is refused when more than 30% of its stretches are disturbed, or fewer than half of its spectrum segments stay clean, or (when there is a signal) more than 2% of the vibration sits in runs of 8 or more samples in which all three accelerometer axes repeat one reading, or more than 2% of the audio sits in runs of 10 ms or more in which it repeats one value. A disturbance longer than about 10 stretches (5 s of vibration, 2.5 s of sound) is not flagged by this test; a strong one is caught only by the older steadiness test. All of these were checked on synthetic recordings only, and whether the frozen-sensor test can misfire on a phone with a coarser accelerometer is untested (the sensor's resolution is not recorded yet). In our own simulation of the decision rules (independent per-band scatter of 1 dB plus a flat placement shift of 3 dB that differs on every check, so a model and not a measurement; the simulation script is not kept in this repository, so these figures cannot be reproduced from it), a healthy machine with three baseline checks showed "Clearly different" on about 4.8% of single checks and about 1.8% with the repeat rule, and "a little different" or worse on about 23% of single checks and about 7% of two in a row. A hold that is wrong the same way every time defeats the rule. The trend chart plots the raw score, so a first strong change sits above the "clearly different" line under an "a little different" marker until a repeat confirms it. The per-axis energy share that the laptop tool prints is logged only; it does not affect any result.
- **Nothing has been recorded on a real running machine yet.** The emulator has no real vibration or sound, so a successful check is covered by tests only. On a real phone (Realme 3 Pro, Android 11) we measured that the accelerometer delivers about 400 Hz, the 48 kHz microphone works, and an idle phone on a table shows a vibration floor of about 0.04 m/s². The vibration quality gate now uses that floor: while Kaan learns a machine's normal, a recording below 1.5x of it (0.06 m/s²) is rejected as too quiet (the app says "Kaan felt almost no vibration, about what the phone gives off lying still"), so a stopped machine cannot become "normal"; and a still phone is no longer told it "moved too much", because steadiness is not judged on sensor noise. The 0.04 and the 1.5 come from one phone at one sensor rate, and the 1.5 is a judgement, not a calibrated value; none of this says anything yet about a running machine. The other quality-gate values are placeholders as well: the minimum level when scoring a later check (0.003 m/s² for vibration, 0.002 of full scale for sound), the steadiness limit (the standard deviation of the one-second levels may be at most half of their mean) and the clipping limit (more than 0.1% of the sound samples at or near full scale refuses the check). The microphone has no learning floor of its own, only that placeholder minimum.
- **The signal floor will differ on other phones.** A sensor roughly 1.6x noisier than the Realme's would let a stopped machine pass the learning gate, and a very quiet but running machine (a small fan) can be rejected as too quiet. The planned fix is a one-time idle calibration on each phone, not built yet. Scoring a later check keeps the lower gate on purpose, so a machine that was switched off is recorded. "No signal" appears only when the average band level falls by 15 dB or more in both vibration and sound. A smaller drop is scored like any other change: the first such check reads "A little different", and "Clearly different" only after a repeat. Which of these a switched-off machine produces on a real phone has not been tested (a stopped phone still has its own noise).
- **The automated tests cover the signal and decision code, and only a few screen-reader facts about the screens.** From 0.6.0: the 345 JVM tests are tests of the signal core, the decision logic, the wording (including the spoken recording progress), the scan-cancel rules, which checks count as current after "Learn normal again", the storage of machines and the laptop tool. 31 instrumented tests (`app/src/androidTest`, run by hand on an Android 11 emulator; CI neither runs nor compiles them) check the semantics a screen reader is given by a few pieces, and two layout rules (the shared screen frame's pinned bottom bar stays capped at double text size, and on the check screen the quiet-vibration hint sits in that pinned bar, under Cancel, at large text; the rest of the recording body still scrolls at larger text, see the known limit below): the recording screen's live regions, the ring and level meters, a screen's title and heading, the 56 dp and 64 dp control sizes, the language choice and a selectable tile, and, from the new look, the tick dial, the learning picture, the Appearance choices, the key under the voice print at double text size and the check screen on a 360 x 640 phone (both meters clear of the fade above the pinned bar, with the hint and Cancel in view, at normal text in English and Hindi; the Vibration meter and Cancel at 1.3x). They say nothing about how a phrase sounds in English or Hindi. The Compose screens as a whole, the permission flow, Back-button behaviour and the live "very little vibration" hint on a phone are checked by hand on a device and an emulator. The controller's use of the new cancel rules (the dropped recording at the very end, the sliced wait, the tap guard) has no automated test: the rules themselves are tested, and the tap guard and the quick Cancel were checked by hand on an emulator, the dropped recording was not. Screen-reader (TalkBack) behaviour has not been tested on a device yet, including whether TalkBack speaks the recording progress line. The motion added in 0.5.1 was checked on an emulator, and a short smoke test on one real phone on 20 Dec went through the screens and one check lying still; nobody has judged how smooth the motion is on a phone. The live hint's timing and the sample-machine guard in the app controller have no automated test. All test recordings are synthetic or phone-noise; none is a real running machine.
- **The Hindi text has not been read by a native speaker.**
- **The recording screen's body still scrolls at larger text sizes.** On an emulator with the test phone's 1080 x 2340 screen, at 2.0x text the meters are partly below the fold; the ring, the "very little vibration" hint and Cancel stay in view (from 1.3x the hint sits in the pinned bar, under Cancel). The ring's text keeps its normal size on purpose so it fits the ring. A phone pressed on a machine cannot be scrolled, so anything the user needs to see must be in the pinned part; the meters are not. Not heard with TalkBack on a device.
- **A change can have many causes** (a different press, a neighbouring machine, load). Kaan says what changed, not why.

### 3b. From the first pitch to this build

The Round 1 idea described more than this build contains. For each item, this is what release 0.6.0 does, where the code is, and what is not shown.

| Round 1 idea | In 0.6.0 | Evidence in the code | Not shown |
|---|---|---|---|
| Accelerometer at the highest rate | Partly | `ScanSession` calls `ImuRecorder.start()`, which asks for a fixed 500 Hz (a 2,000 µs period); the manifest holds `HIGH_SAMPLING_RATE_SENSORS` | It does not ask for the sensor's own maximum. The one real phone tried (Realme 3 Pro) delivered about 400 Hz |
| Microphone | Built | `AudioRecorder` records with the UNPROCESSED source when the phone offers it, otherwise MIC | Tried on one phone (48 kHz), never beside a running machine |
| Camera reads the nameplate | Not built | The manifest has no camera permission and the app code has no camera call | Planned only |
| Haptics guide placement | Partly | The phone buzzes 60 ms when a check starts and 200 ms when it ends (`buzz(60)`, `buzz(200)` in `AppController`) | No placement guidance: the steady-placement haptic guide was dropped (section 7). The app asks in words to press the same spot each time |
| On-device LLM wording | Not built | Result text is fixed English and Hindi templates (`Explainer`); no model or model runtime is among the libraries in section 11b | Whether the test phone can run such a model has not been tried |
| Shareable health record | Built, as text | `AppController.shareReport` sends a one-page record as plain text through Android's share sheet; since 0.4.0 it is called a "check record" | No PDF export (planned). No technician feedback on it is reported here |
| Learns normal with no fault data | Built | A machine's normal is the mean and spread of the band levels of its first 3 checks (`CheckEngine.BASELINE_CHECKS`, `BaselineModel`); no labelled fault data is used | Starting values, not calibrated; tried on synthetic recordings and unit tests, never on a running machine |
| Names the band that changed | Built | A flagged check lists up to 2 changed bands per channel with the Hz range and the dB change (`ChangeNote`, `Explainer`) | It says what changed, not why. Whether a named band matches a real fault is untested |

### 3c. What the numbers mean

Kaan compares each frequency band with the same band in this machine's own first checks, in decibels (dB) of band power. Two limits follow from the code in 0.6.0:

- **Frequencies it can see.** The vibration channel has 12 bands from 3 Hz up to 0.4 times the rate it is analysed at. A phone that delivers at least 380 Hz is analysed at 400 Hz, so the vibration bands stop at 160 Hz; a phone that delivers 190 Hz up to 380 Hz stops at 80 Hz, and one that delivers 95 Hz up to 190 Hz stops at 40 Hz. Vibration above the top band is not part of the band comparison. The sound channel has 16 bands from 60 Hz up to 16 kHz (or 0.4 times the microphone rate when that is lower; a microphone under 32 kHz is refused).
- **The smallest change that can show.** A check leaves "Normal" only when one band, or the bands taken together, moved far compared with the spread of that machine's own first checks, and that spread counts as at least 2 dB. With the spread at that floor, the smallest change that reaches "A little different" is 4 dB in every band at once, or 5 dB in a single band. The smallest that reaches the "Clearly different" level is 6 dB in every band at once, or 8 dB in a single band, and the app shows "Clearly different" only after a repeat (section 3). A machine whose own checks differ more needs a bigger change. These cut-offs are starting values, not calibrated on running machines.

## 4. Why the phone is central

| Phone capability | Role |
|---|---|
| Accelerometer (asks for 500 Hz; the Realme 3 Pro delivered about 400 Hz) | Contact vibration of the machine body |
| Microphone | Airborne sound of the machine |
| Haptics | A 60 ms buzz when recording starts and a 200 ms buzz when it ends |
| Local storage | Per-machine baseline and check history, fully offline |
| Camera (planned) | Reads the motor nameplate |
| On-device NPU / GPU (planned) | A small on-device LLM for wording; not in the prototype |

Everything runs on the phone. It needs no mobile signal or network to run a check, and nothing is uploaded: the app has no internet permission. It has not yet been tried on a running machine in a field or a mill. The app's own manifest declares three permissions: `RECORD_AUDIO` (asked the first time a check or a Field recording is started), `HIGH_SAMPLING_RATE_SENSORS` (a normal permission, granted at install) and `VIBRATE`; there is no `INTERNET`. The merged manifest of the signed APK also holds one internal signature-level permission named after the app (`app.kaan.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, added by an AndroidX library), which no other app can hold. It also declares an accelerometer and a microphone as required hardware, and sets `allowBackup=false`, which opts the app out of Android backup. Ordinary checks keep only the machine's spectra and history, never a recording. The Field recording screen (called the Lab screen in the code) is the exception: it saves a raw microphone and accelerometer recording on request, tells the user so, and has a "Delete all recordings" button.

## 5. AI approach

Plainly: the detector that is built is a per-machine statistical baseline (band levels compared with the mean and spread of the machine's own first 3 checks), not a trained neural network. Nothing is learned beforehand from other machines. The learned-model parts are planned and marked as planned below.

- **Per-machine baseline (built):** the vibration and sound are reduced to band levels in overlapping log-spaced frequency bands (vibration: the three axes summed, so the phone's orientation does not matter). Each machine keeps the band levels of its first 3 checks, taken while it runs normally, and later checks are scored per band against their mean and spread. This is the "normal-only" setting studied in the DCASE anomalous-sound benchmarks (the setting is the same; Kaan's own method has not been run on DCASE or MIMII data). There is one baseline per machine, so the user is asked to press the phone in the same spot each time.
- **Robust capture and the repeat rule (built, 0.5.0):** before band levels are averaged, Kaan looks for knocks, touches and voices. It measures the level of each short stretch of the recording (0.5 s of vibration, 0.25 s of sound) and, with a standard robust outlier test (a Hampel rule: the level of each stretch against the median of the stretches around it), leaves out any stretch that jumps away from them, together with the spectrum segments it touches. A recording is refused when too much of it was disturbed, or (when there is a signal) when a frozen sensor or dropped audio shows up as one repeated reading. After scoring, a check that would read "Clearly different" is shown as "A little different" unless the check immediately before it (made against the machine's current normal, within 14 days) was also flagged, and every flagged check gets a low, medium or strong evidence line. That line follows a fixed rule over what the detector saw: how many checks in a row stand out, and whether vibration and sound both show it. None of this is a trained model. It is classical signal statistics, the evidence line is not a probability, and the values are initial ones tried on synthetic recordings only (see Known limits).
- **Languages (built):** Hindi and English text from fixed templates. The Hindi has not been reviewed by a native speaker.
- **On-device LLM (planned, not in the prototype):** a small model (Gemma-class, LiteRT-LM on the GPU) could turn drift scores into wording and a work order. The drift score would still come from the signal model, never from the LLM. Whether the test phone (Realme 3 Pro) can run such a model has not been tried, so templates stay the default.

## 6. Design choices that follow documented limits

These choices come from published evidence we reviewed, not from assumption.

- Android apps targeting API 31 or higher are capped at 200 Hz for the accelerometer unless they hold the HIGH_SAMPLING_RATE_SENSORS permission (a normal permission, granted at install). We request it.
- Background apps get no accelerometer events on Android 9 and above. Kaan is therefore a **foreground 30-second check**, not an always-on monitor.
- Normal-only anomaly detection is uneven across machines (per-machine results in the MIMII benchmark range from AUC 0.45 to 1.00) and degrades when the microphone, placement or speed changes. So Kaan keeps a separate baseline for every machine, stores the sensor and microphone settings with it and refuses a check made with different settings. There are no per-machine results from real machines.
- Phone accelerometer studies show high accuracy on single machines with labelled faults in the lab, but these are not field evidence. Kaan has not been tested on real machines.
- Best-measured on-device LLM path today: LiteRT-LM on the GPU with a Gemma-class model. NPU routes are an optional stretch.

## 7. Prototype plan (Dec 16 to 20) and where it stands

| Day | Goal | Status |
|---|---|---|
| 1 | Sensing and recording pipeline, feature extraction | Done (steady-placement haptic guide dropped; start and end buzz only) |
| 2 | Baseline learning and drift scoring | Done on synthetic signals. v0.5.0 (20 Dec) added knock, voice and frozen-sensor handling and a rule that a first strong change waits for a repeat. Tested on a running fan, motor or washing machine: **not yet** |
| 3 | Explanation templates, record page | Done. Nameplate scan and LLM wording: **not built** |
| 4 | **Field test on at least 3 real pumps or mills.** Report results, including misses | **Not done.** As of 20 Dec 2026 no check has been recorded on a real running machine |
| 5 | Polish, offline test, team video | UI polish shipped in v0.4.0, the capture rules in v0.5.0 and a motion pass with review fixes in v0.5.1 (all 20 Dec); v0.6.0 (23 Dec) brought the new look. A TalkBack pass and the idle-phone retest on the Realme 3 Pro have not been done. The app has no internet permission, so it cannot use a network. |

Stack: Kotlin and Jetpack Compose. The signal core, domain logic and laptop tool are plain JVM modules, so the same code runs on the phone and on a laptop. (The first plan said React Native / Expo; it changed because high-rate sensing and raw audio capture are simpler and more predictable in native Android.)

Releases so far, all signed with the same certificate (dates in IST): v0.3.0 (19 Dec), v0.4.0 (20 Dec, the two UI lines merged), v0.5.0 (20 Dec, robust capture: knocks and voices left out of the average, frozen-sensor and dropout refusal, a first strong change shown as "A little different" until a repeat agrees, a low, medium or strong evidence line in English and Hindi), v0.5.1 (20 Dec, a motion pass and review fixes; the judging rules are unchanged) and v0.6.0 (23 Dec, the new look and accessibility work; the judging rules are unchanged). v0.5.0 was gated on 261 JVM tests (95 core-dsp, 153 domain, 13 tools) and v0.5.1 on 300 (95 core-dsp, 192 domain, 13 tools), each with no failures; neither of those two had an automated UI test. v0.6.0 was checked with 345 and 29 JVM tests and, by hand on an emulator, 31 instrumented tests.

## 7a. Build, test and run

Built and tested in CI with JDK 21 (the code targets Java 17) and the Android SDK (platform 37, build-tools 36). Put `sdk.dir=<path>` in `local.properties` or set `ANDROID_HOME`. The app is versionName 0.6.0 (versionCode 6), with minSdk 26 (Android 8.0), targetSdk 36 and compileSdk 37; the build uses Gradle 9.3.1 (from the wrapper), Android Gradle Plugin 9.1.1 and Kotlin 2.2.10.

```
./gradlew :core-dsp:test :domain:test :tools:test   # 345 tests, no phone needed
./gradlew :app:testDebugUnitTest                     # 29 tests of the look: contrast, colour-blind distance, voice print, label placement, mixed-script text, theme choice (CI runs them too)
ANDROID_SERIAL=<emulator-serial> ./gradlew :app:connectedDebugAndroidTest   # 31 accessibility and layout tests, on one emulator (refuses to start unless ANDROID_SERIAL names an emulator)
./gradlew :app:assembleDebug                         # app/build/outputs/apk/debug/app-debug.apk
./gradlew :tools:run --args="analyze <capture-folder>"
./gradlew :tools:run --args="evaluate --baseline A --baseline B --baseline C <check-folders...>"
./gradlew :tools:run --args="scatter <healthy-folders...>"   # how much healthy repeats differ
```

**Release build.** `./gradlew :app:assembleRelease` builds the release app with R8 code shrinking and resource shrinking on (`app/build.gradle.kts`). The signing key is never read from the repository. The build signs the release only when the environment variable `KAAN_KEYSTORE_FILE` is set, and then reads the key store password, key alias and key password from `KAAN_KEYSTORE_PASSWORD`, `KAAN_KEY_ALIAS` and `KAAN_KEY_PASSWORD`. Without `KAAN_KEYSTORE_FILE` the release app is produced unsigned and cannot be installed. A phone accepts an update only if it is signed with the same certificate as the installed copy; v0.3.0, v0.4.0, v0.5.0, v0.5.1 and v0.6.0 share one (SHA-256 `cd0a676b48e727d677c22d94d99d8479bc570b8d08440228245bc802cc14503f`). The signed v0.6.0 `app-release.apk` on the GitHub release is 1,672,777 bytes with SHA-256 `5c85d4c3da3bdabd9e1344a99635f184d4a6073dc71ba6e8d19bdf165ef5dbfb`; a checksum file, `kaan-0.6.0-sha256.txt`, is attached to the same release.

Continuous integration (`.github/workflows/ci.yml`) runs `:core-dsp:test :domain:test :tools:test`, `:app:testDebugUnitTest` and `:app:assembleDebug` on every push to `main` and every pull request, on JDK 21; it does not build or sign a release, and it neither runs nor compiles the instrumented accessibility tests. Set `ANDROID_SERIAL` when you run those, and use an emulator: without it Gradle installs the debug app and the test app on every connected device, an existing Kaan install signed with a different key (such as the release build) blocks the install until it is uninstalled, and when the run finishes Gradle removes the debug app and the test app again, which deletes their data. The test libraries and the test host activity (`ui-test-manifest`, one empty exported activity) are debug and test dependencies only; the release app has none of them.

Field recordings come from the app's Field recording screen (called the Lab screen in the code), opened from the menu on the machine list. Each one is 30 seconds of raw accelerometer and microphone data. It is not scored against any machine's normal; the screen shows only a short summary of signal level and quality. The newest 80 recordings are kept and older ones are deleted automatically, and the screen has a "Delete all recordings" button. They are saved under `/sdcard/Android/data/app.kaan/files/captures` and can be analysed with the commands above. Getting them off the phone: `adb pull` of that folder is refused for the adb shell user on some Android 11+ builds (it was refused on the API 30 emulator until `adb root`), so check your phone first; the Field recording screen's recordings can also be copied over USB file transfer where the phone allows it.

## 8. Validation still needed

- Detection results on at least 3 real machines, with false alarms and misses shown. Not done yet: no check has been recorded on a real running machine.
- Time to first useful result for a new machine.
- Battery and heat during a 30-second check and during a 10-check session.
- Interviews with five to ten technicians or owners about whether a check record changes what they do.

## 9. Business viability

- **Technician-led distribution:** a technician could use the app on their own phone and share check records with customers. How, or whether, to charge is undecided: the app has no account and no internet permission, so it cannot bill anyone, and there is no price or evidence of demand here.
- **Extensions:** equipment lenders, insurers, and dealers who want a record of each machine's checks.
- **Why it can stay cheap:** no hardware to ship, no cloud inference cost, nothing to install on the machine.
- These are hypotheses still to be tested, not results. This section reports no price, no interview and no measurement.

## 10. How it differs from what exists

- **Dedicated industrial sensors:** accurate but costly and installed per machine. Kaan uses the phone the technician already owns.
- **Home-appliance sound apps:** target smart-home users and plug control. Kaan targets technicians and livelihood machines, records contact vibration and sound together, and keeps a per-machine history.
- **General anomaly-sound research:** includes benchmark datasets such as DCASE and MIMII, used in the same normal-only setting (Kaan's own method has not been run on them); phone-accelerometer studies on single machines also exist (section 6 and the references). Kaan targets a commodity phone on livelihood machines; so far it has been checked on synthetic recordings, an emulator and an idle real phone, not on a running machine.

## 11. Risks and how we handle them

| Risk | Handling |
|---|---|
| Drift score is noisy on some machines | Per-machine baseline from 3 checks with a floor on the spread; poor recordings and inconsistent baseline checks are refused. Since v0.5.0, knocks and voices are left out of the average, a recording with a frozen sensor or too many disturbed stretches is refused, and a first strong change is shown as "A little different" until a repeat agrees. Not calibrated on real machines |
| A knock, a voice or a frozen sensor during a check | Short stretches that jump away from their neighbours are left out of the average. A recording with more than 30% disturbed stretches, too few clean segments, or (when there is a signal) more than 2% frozen or dropped readings is refused, and nothing is saved. The values are initial and were tried on synthetic recordings only. The same rule could leave out a real short burst from the machine itself (not tested), and a long or steady disturbance can still pass: see Known limits |
| Placement changes the signal | The app asks for the same spot each time, and when every frequency band moved about the same, the result adds a note that pressing the phone differently can do this and asks for a repeat held the same way. No placement marker or per-placement baseline yet |
| Android limits background sensing | Foreground check by design |
| LLM output quality in Hindi is unproven | No LLM in the prototype: fixed Hindi and English templates (Hindi still needs a native read) |
| Overclaiming | No diagnosis claims; the app says what changed, not why |
| Signal floor measured on one phone | While Kaan learns a machine's normal it refuses a recording whose vibration RMS is below 1.5 times 0.04 m/s² (0.06 m/s²), a floor measured on one Realme 3 Pro lying still on a table. Other phones may differ, so a stopped machine could pass on a noisier phone, or a very quiet running machine be refused. A one-time idle calibration per phone is planned, not built |

## 11a. Design of the app

The interface was designed from five evidence reviews, and each rule below traces to what survived verification there:

- **Ink and Signal: colour means status, and nothing else.** The page, cards, text, buttons and edges are warm paper and ink; only the four status colours carry colour (a petrol teal in the light look and a steel blue in the dark one for normal, amber, a deep red, and a grey for no signal), apart from the amber bar in the logo mark and the Delete actions, which reuse the "clearly different" colour (a pink in the dark look) and always carry words. A failure of the app itself (no microphone, a file that cannot be read) is a plain inset card, never in the colour of "clearly different", chosen to stay apart for colour-blind readers (closest pair about 16.6 in the light look and 16.4 in the dark one, measured as CIEDE2000 after a Machado 2009 simulation of protan, deutan and tritan vision; the earlier green, amber, red and slate set had pairs at 1.8 and 2.6). The app starts in the light look, which reads best in sunlight; Appearance in the home menu switches to dark or to the phone's own setting. The contrast of every text pair (4.5:1), of every control edge and status line (3:1; the quiet hairlines that only separate and the hatching are not held to 3:1) and these distances are checked by the tests in `app/src/test` (`:app:testDebugUnitTest`), which the CI workflow runs after the domain tests.
- **Status never rests on colour alone.** Every state is a different shape with a mark and a word (circle and tick: normal; triangle with a dark edge and a bang: a little different; diamond and bang: clearly different; broken ring and dash: no signal, and the same broken ring also marks a refused check that saved nothing). The same shapes mark the trend chart, whose usual zone is hatched and whose "clearly different" line is dashed, with both named on the chart. (WCAG 1.4.1, Android accessibility guidance.)
- **The voice print.** A machine's usual shape (the average and spread of its own normal checks, band by band) is drawn as a hatched band, with the latest check as a line over it and the parts of the line outside the band, above it for a stronger band and below it for a weaker one, filled in the status colour. Vibration is on the left and sound on the right. It appears on each machine card, the status card and the result. While a machine learns, each normal check adds one line, and the band appears with the third. A saved check keeps only its most changed bands (up to two per channel), not its whole spectrum, so the latest line is the usual shape with those recorded changes applied, not the whole of the latest measurement; a Normal check records no change, so its line sits in the middle of the band. It is decoration for the eye; the shape, the word and the sentences carry the answer.
- **Large, bilingual, one thumb.** Buttons and tiles at least 56 dp tall, a language switch at least 56 dp tall, a primary action at least 64 dp tall pinned to the bottom, 18 sp for instructions and buttons, 16 sp for body text and 14 sp for dates and small details (Hindi keeps the same sizes for instructions, buttons and body text but with taller lines, 1.5x or more, so Devanagari marks have room; the state word, names and small text are one or two points larger). English is set in Atkinson Hyperlegible Next and Hindi in Noto Sans Devanagari, both variable fonts under the SIL Open Font License 1.1; English typed inside a Hindi screen keeps the Latin face. There is an English / Hindi switch on every screen except the check in progress (countdown, recording and analysing); the Field recording screen is in English apart from its privacy notice. The Hindi text is still unreviewed by a native speaker.
- **Guided capture.** A drawn placement picture, a countdown ring, then a dial of 30 ticks (one per second, with "of 30 seconds" under it) with a live line of what the phone feels and two meters of 24 cells each, and a tip, in a slot at least as tall as the hint, that turns into a plain, ink-coloured hint if no vibration is felt (never the amber of a status). A rejected check says which channel failed and why, and nothing is saved.
- **Screen readers.** The ring and meters are set up to be read as one item each and are not marked as live regions, so they are not announced as they change (that would be read out every second); this is checked in the semantics tree, not with TalkBack. A hidden polite line gives the progress instead: "30 seconds to go", then "10 seconds done, 20 to go" and "20 seconds done, 10 to go" (and the same in Hindi). 0.6.0 adds "Last 5 seconds". Whether TalkBack actually speaks that line has not been confirmed on a device.
- **One orientation.** The app is locked to portrait: the phone is pressed flat on the machine and the recording ring is sized from the screen height. WCAG asks apps not to restrict orientation unless it is essential, so this is a known limit and not an accessibility feature.
- **Honest results.** The answer comes first in plain words, then what changed per frequency band with a direction arrow and dB. A flagged check asks for a repeat before anyone acts, and every scored result screen states that Kaan can raise false alarms and miss real problems, and says the "look first" pointers are guesses from the frequency range.
- **A way in without a machine.** A clearly labelled sample machine (example data, cannot be checked) lets anyone see a full result, the trend and the history; "See a sample machine" is pinned under "Add machine" at the bottom of the home screen on first run (no machines on file), and is a home-menu item after that until the sample machine is in the list. The microphone permission is asked the first time a check (or a Field recording) is started, not at install or first launch.

## 11b. Third-party software in the app

Kaan's own code is Apache-2.0 (see `LICENSE`). The app also ships two typefaces under the SIL Open Font License 1.1 (Atkinson Hyperlegible Next, copyright 2020-2024 The Atkinson Hyperlegible Next Project Authors; Noto Sans Devanagari, copyright 2022 The Noto Project Authors), cut down (the Latin one to ASCII, Latin-1 and a little punctuation, the Devanagari one to the Devanagari block with digits and punctuation); the licence texts are in `app/src/main/assets/licenses/` and the notice is on the About screen. The app also ships these libraries, all under the Apache License 2.0: Jetpack Compose (BOM 2026.12.00: UI, Foundation, Material 3), AndroidX Activity Compose 1.13.0 and AndroidX Core KTX 1.20.0, the Kotlin standard library, and kotlinx.serialization JSON 1.9.0. The laptop tool and the signal and decision tests add only Kotlin's own test library; the app's own JVM tests (`app/src/test`) add `kotlin-test` and JUnit 4 as well; the instrumented tests (debug and test builds only, never the release app) add the AndroidX Compose UI test libraries (`ui-test-junit4` and `ui-test-manifest`, version-managed by the same Compose BOM) and what they depend on, including the AndroidX test runner and JUnit 4. The app has no internet permission, so none of these libraries can reach a network from the phone.

## 12. References

- DCASE 2023 Task 2, unsupervised anomalous sound detection for machine condition monitoring: https://dcase.community/challenge2023/task-first-shot-unsupervised-anomalous-sound-detection-for-machine-condition-monitoring
- MIMII dataset (normal-only anomaly detection results): https://arxiv.org/abs/1909.09347
- Phone accelerometer pump-state study (Agriculture 13(8):1544): https://www.mdpi.com/2077-0472/13/8/1544
- Phone accelerometer induction-motor dataset (Data in Brief 67, 112916): https://doi.org/10.1016/j.dib.2026.112916
- LiteRT-LM overview and on-device benchmarks: https://developers.google.com/edge/litert-lm/overview
