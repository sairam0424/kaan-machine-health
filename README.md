# Kaan: the ustaad's ear for every small machine

[![ci](https://github.com/sairam0424/kaan-machine-health/actions/workflows/ci.yml/badge.svg)](https://github.com/sairam0424/kaan-machine-health/actions/workflows/ci.yml)

**iQOO Builders Cup, India Edition | Track: Open Innovation | Team: Not-Human's (solo lead)**
**Status: working prototype (19 Dec 2026). Built and tested on synthetic recordings, an emulator and a real phone (idle). Not yet validated on real machines: see [section 3a](#3a-what-exists-today).**

> Hold your phone to a pump, mill or motor for 30 seconds. Kaan learns that machine's normal, then tells you when it changes.

*Kaan (कान) means "ear" in Hindi. An ustaad is the master mechanic who can tell a sick machine by its sound.*

## 1. The problem

Small machines run India's livelihoods: borewell pumps, flour and rice mills, workshop motors, compressors, sewing and cutting machines. Most of them run until they break.

- Industrial condition-monitoring sensors cost too much and need installation, so small owners do not buy them.
- The real "sensor" is an experienced mechanic who can hear that something has changed. That skill is scarce and not always nearby.
- When the mechanic is not around, the first warning is a breakdown at the worst moment: sowing season, an order deadline, a market day.

## 2. Who has it

- **Machine owners:** farmers with borewell pumps, mill and workshop owners, small manufacturers.
- **Service technicians (mistris):** one technician looks after dozens of machines and has no record of how each one has changed over time.

## 3. What Kaan does

1. **Check (30 seconds):** the user holds the phone against the machine. Kaan records contact vibration and sound.
2. **Learn the normal:** the first 3 checks, taken while the machine runs normally, become that machine's own baseline. From the second check on, a check that differs strongly from the earlier ones is refused, so a bad check is unlikely to become "normal". The first check has nothing to compare with: it is guarded only by a signal floor measured on one phone (see the limits below). No labelled fault data is needed.
3. **Score the drift:** on every later check Kaan measures how far the machine has moved from its own normal, per frequency band, and reports Normal, A little different, Clearly different, or No signal. One odd check is not a trend, so "Clearly different" is shown only when the check before it (within two weeks, against the machine's current normal) was also flagged; the first time a check looks that strong it is shown as "A little different" and asks for a repeat. A flagged check also carries an evidence line: low, medium or strong, saying whether it is the first check that stands out or a repeat, and whether vibration and sound both show it. It is a rule over what the detector saw, not a probability.
4. **Explain:** if it has drifted, Kaan names the channel and frequency range that changed, by how many dB, and offers generic places to look first (for example "belts, coupling and loose parts"). These pointers are heuristics keyed on the frequency range; they are not findings about the machine.
5. **Record:** Kaan builds a one-page record (machine, today's result, recent history) that the technician can share as text. Reading the motor nameplate with the camera is planned, not built.

**What we claim and what we do not.** Kaan detects *change from a machine's own normal*. It does not diagnose faults, and it does not replace a mechanic. It tells the owner when to call one.

### 3a. What exists today

| Built and tested | Planned, not built |
|---|---|
| Signal core in pure Kotlin: FFT, Welch spectra, band powers, anti-aliasing, quality gate | Nameplate scan with the camera |
| Per-machine baseline, drift scoring, baseline consistency check | A trained on-device model for the optional AI explanation (the plumbing is built; no model file exists yet) |
| Android app (Kotlin, Jetpack Compose): onboarding, a sample machine, guided 30-second check with live signal meters, result with what changed, history and trend chart, share, an About and limits screen, English / Hindi, light and dark | Placement guidance and per-placement baselines (today: one baseline per machine, "use the same spot") |
| Lab screen to record raw field data, and a laptop tool that analyses it with the same code | PDF export |
| Knock, voice and frozen-sensor handling: disturbed stretches are left out of the average, and a recording with more than 30% disturbed stretches or more than 2% frozen readings is refused; "Clearly different" needs a flagged check before it; an evidence line on flagged checks | A test of whether a learned audio model beats the current detector, on real recordings |
| Optional, off-by-default **AI explanation** plumbing (see [`ml/README.md`](ml/README.md)): a small on-device model can word a flagged check; its reply must pass a code gate (labelled numbers, units, direction, channel, a blocklist of fault and reassurance words) or the fixed text is shown. Laptop commands make and judge training data. **Never run with a real model on a phone** | |
| 388 automated JVM tests and 58 Python tests for the `ml/` scripts; runs on an emulator and on a real phone | Calibration and validation on real machines (due before the final) |

Known limits, stated plainly:

- **The decision thresholds are initial values, not calibrated.** Independent review simulations suggest a healthy machine may show "a little different" fairly often if hand placement varies by about 3 dB. Calibrating them on real recordings is the next step; the laptop tool has a `scatter` command for exactly that.
- **The knock, voice, frozen-sensor and repeat rules use initial values from other fields, not from running machines.** A stretch of 0.5 s (vibration) or 0.25 s (sound) counts as disturbed when its level differs from the median of the 21 stretches around it (itself included; shifted inward at the two ends so none is counted twice) by more than half of that median and by more than three robust standard deviations. A recording is refused when more than 30% of its stretches are disturbed, or fewer than half of its spectrum segments stay clean, or (when there is a signal) more than 2% of the vibration sits in runs of 8 or more samples in which all three accelerometer axes repeat one reading, or more than 2% of the audio sits in runs of 10 ms or more in which it repeats one value. A disturbance longer than about 10 stretches (5 s of vibration, 2.5 s of sound) is not flagged by this test; a strong one is caught only by the older steadiness test. All of these were checked on synthetic recordings only, and whether the frozen-sensor test can misfire on a phone with a coarser accelerometer is untested (the sensor's resolution is not recorded yet). In our own simulation of the decision rules (independent per-band scatter of 1 dB plus a flat placement shift of 3 dB that differs on every check, so a model and not a measurement; the simulation script is not kept in this repository, so these figures cannot be reproduced from it), a healthy machine with three baseline checks showed "Clearly different" on about 4.8% of single checks and about 1.8% with the repeat rule, and "a little different" or worse on about 23% of single checks and about 7% of two in a row. A hold that is wrong the same way every time defeats the rule. The trend chart plots the raw score, so a first strong change sits above the "clearly different" line under an "a little different" marker until a repeat confirms it. The per-axis energy share that the laptop tool prints is logged only; it does not affect any result.
- **Nothing has been recorded on a real running machine yet.** The emulator has no real vibration or sound, so a successful check is covered by tests only. On a real phone (Realme 3 Pro, Android 11) we measured that the accelerometer delivers about 400 Hz, the 48 kHz microphone works, and an idle phone on a table shows a vibration floor of about 0.04 m/s². The vibration quality gate now uses that floor: while Kaan learns a machine's normal, a recording within 1.5x of it is refused ("no machine signal"), so a stopped machine cannot become "normal"; and a still phone is no longer told it "moved too much", because steadiness is not judged on sensor noise. The 0.04 and the 1.5 come from one phone at one sensor rate, and the 1.5 is a judgement, not a calibrated value; none of this says anything yet about a running machine.
- **The signal floor will differ on other phones.** A sensor roughly 1.6x noisier than the Realme's would let a stopped machine pass the learning gate, and a very quiet but running machine (a small fan) can be refused as "no machine signal". The planned fix is a one-time idle calibration on each phone, not built yet. Scoring a later check keeps the lower gate on purpose, so a machine that was switched off is recorded; on a real phone that usually shows as "clearly different, lower than normal" rather than "no signal", because a stopped phone still has its own noise.
- **The automated tests cover the signal and decision code, not the screens.** The 388 JVM tests cover the signal core, the decision logic, the wording, the laptop tool and the AI-explanation gate and data tools (the 58 Python tests cover only the `ml/` scripts, against a local fake endpoint, and CI does not run them). The model runtime and the model-file import in the app (`LiteRtTextModel`, `NarratorService`) have no automated test. The Compose screens, the permission flow, Back-button behaviour, screen-reader announcements and the live "very little vibration" hint on a phone are checked by hand on a device and an emulator, not by an automated UI test; the live hint's timing and the sample-machine guard in the app controller have no automated test. All test recordings are synthetic or phone-noise; none is a real running machine.
- **The AI explanation is experimental and unproven.** It is off by default and does nothing without a model file that the owner copies onto the phone (Kaan has no internet permission and never downloads one). No model has been trained or loaded yet, so how well a small model writes Hindi and copies exact numbers is unknown; the gate only narrows what it may say, it does not prove the text true, and a model file that crashes the native runtime can still crash the app (the app then switches the feature off on the next start).
- **The Hindi text has not been read by a native speaker** (this includes the strings of the AI explanation screen).
- **A change can have many causes** (a different press, a neighbouring machine, load). Kaan says what changed, not why.

## 4. Why the phone is central

| Phone capability | Role |
|---|---|
| Accelerometer (asks for 500 Hz; the Realme 3 Pro delivered about 400 Hz) | Contact vibration of the machine body |
| Microphone | Airborne sound of the machine |
| Haptics | Short buzz when recording starts and ends |
| Local storage | Per-machine baseline and health history, fully offline |
| Camera (planned) | Reads the motor nameplate |
| On-device processor (optional, experimental) | A small on-device model can word a flagged check: off by default, runs on the CPU, no model file exists yet (see the AI explanation limit below). NPU and GPU routes: not tried |

Everything runs on the phone. It works in fields and mills with no signal, and nothing is uploaded: the app has no internet permission. Ordinary checks keep only the machine's spectra and history, never a recording. The Lab screen is the exception: it saves a raw microphone and accelerometer recording on request, tells the user so, and has a "Delete all recordings" button.

## 5. AI approach

- **Per-machine baseline (built):** the vibration and sound are reduced to band levels in overlapping log-spaced frequency bands (vibration: the three axes summed, so the phone's orientation does not matter). Each machine keeps the band levels of its first 3 healthy checks, and later checks are scored per band against their mean and spread. This is the "normal-only" setting studied in the DCASE anomalous-sound benchmarks. There is one baseline per machine, so the user is asked to press the phone in the same spot each time.
- **Languages (built):** Hindi and English text from fixed templates. The Hindi has not been reviewed by a native speaker.
- **On-device LLM (experimental, off by default; plumbing built, no trained model):** a small model (Gemma-class, LiteRT-LM runtime on the CPU) can word a flagged check. The status and the evidence level still come from the detector, never from the model, and every reply must pass a code gate or the fixed text is shown. The Realme 3 Pro (2019) is not expected to run such a model, so templates stay the default.

## 6. Design choices that follow documented limits

These choices come from published evidence we reviewed, not from assumption.

- Android apps targeting API 31 or higher are capped at 200 Hz for the accelerometer unless they hold the HIGH_SAMPLING_RATE_SENSORS permission (a normal permission, granted at install). We request it.
- Background apps get no accelerometer events on Android 9 and above. Kaan is therefore a **foreground 30-second check**, not an always-on monitor.
- Normal-only anomaly detection is uneven across machines (per-machine results in the MIMII benchmark range from AUC 0.45 to 1.00) and degrades when the microphone, placement or speed changes. So Kaan keeps a separate baseline for every machine, stores the sensor and microphone settings with it and refuses a check made with different settings, and we will report per-machine results honestly.
- Phone accelerometer studies show high accuracy on single machines with labelled faults in the lab, but these are not field evidence. We will test on real machines.
- On-device LLM path in published benchmarks (not measured on our phones): LiteRT-LM on the GPU with a Gemma-class model. Kaan's narrator uses the CPU backend; an upstream issue reports that a Gemma 3 270M bundle printed only padding tokens on the GPU backend (as reported, not reproduced here). NPU routes are an optional stretch.

## 7. Prototype plan (Dec 16 to 20) and where it stands

| Day | Goal | Status |
|---|---|---|
| 1 | Sensing and recording pipeline, feature extraction | Done (steady-placement haptic guide dropped; start and end buzz only) |
| 2 | Baseline learning and drift scoring | Done on synthetic signals; tested on a fan, motor or washing machine: **not yet** |
| 3 | Explanation templates, record page | Done. Nameplate scan: **not built**. Optional AI wording: plumbing built, **no trained model, never run on a phone** |
| 4 | **Field test on at least 3 real pumps or mills.** Report results, including misses | **Not yet** |
| 5 | Polish, offline test, team video | In progress |

Stack: Kotlin and Jetpack Compose. The signal core, domain logic and laptop tool are plain JVM modules, so the same code runs on the phone and on a laptop. (The first plan said React Native / Expo; it changed because high-rate sensing and raw audio capture are simpler and more predictable in native Android.)

## 7a. Build, test and run

Requires JDK 21 and the Android SDK (platform 37, build-tools 36). Put `sdk.dir=<path>` in `local.properties` or set `ANDROID_HOME`.

```
./gradlew :core-dsp:test :domain:test :tools:test   # 388 tests, no phone needed
./gradlew :app:assembleDebug                         # app/build/outputs/apk/debug/app-debug.apk
./gradlew :tools:run --args="analyze <capture-folder>"
./gradlew :tools:run --args="evaluate --baseline A --baseline B --baseline C <check-folders...>"
./gradlew :tools:run --args="scatter <healthy-folders...>"   # how much healthy repeats differ
```

Field recordings come from the app's Lab screen. They are saved under `/sdcard/Android/data/app.kaan/files/captures` and can be analysed with the commands above. Getting them off the phone: `adb pull` of that folder is refused for the adb shell user on some Android 11+ builds (it was refused on the API 30 emulator until `adb root`), so check your phone first; the Lab screen's recordings can also be copied over USB file transfer where the phone allows it.

## 8. Validation we will publish

- Detection results on at least 3 real machines, with false alarms and misses shown.
- Time to first useful result for a new machine.
- Battery and heat during a 30-second check and during a 10-check session.
- Interviews with about 10 technicians or owners about whether a check record changes what they do.

## 9. Business viability

- **Technician-led distribution:** technicians pay a small monthly fee to run unlimited checks and issue check records to their customers.
- **Extensions:** equipment lenders, insurers, and dealers who want machine-health history.
- **Why it can stay cheap:** no hardware to ship, no cloud inference cost, nothing to install on the machine.
- These are hypotheses to test during the prototype week, not results.

## 10. How it differs from what exists

- **Dedicated industrial sensors:** accurate but costly and installed per machine. Kaan uses the phone the technician already owns.
- **Home-appliance sound apps:** target smart-home users and plug control. Kaan targets technicians and livelihood machines, fuses contact vibration with sound, and keeps a per-machine history.
- **General anomaly-sound research:** needs lab microphones. Kaan is built and tested on a commodity phone.

## 11. Risks and how we handle them

| Risk | Handling |
|---|---|
| Drift score is noisy on some machines | Per-machine baseline from 3 checks with a floor on the spread; poor recordings and inconsistent baseline checks are refused. Calibration on real machines is still to do; publish misses |
| Placement changes the signal | The app asks for the same spot each time, and a flat shift across all frequencies is flagged as "may be placement". No placement marker or per-placement baseline yet |
| Android limits background sensing | Foreground check by design |
| LLM output quality in Hindi is unproven | The default is fixed Hindi and English templates (Hindi still needs a native read); the optional AI explanation is off by default, has no trained model yet, and every reply must pass a code gate or the fixed text is shown |
| Overclaiming | No diagnosis claims; the app says what changed, not why |

## 11a. Design of the app

The interface was designed from five evidence reviews, and each rule below traces to what survived verification there:

- **Status never rests on colour alone.** Every state is a different shape with a mark and a word (circle and tick: normal; triangle and bang: a little different; diamond and bang: clearly different; open ring: no signal). The same shapes mark the trend chart, and the two threshold lines differ by dash pattern as well as colour. (WCAG 1.4.1, Android accessibility guidance.)
- **Large, bilingual, one thumb.** 56 dp buttons and tiles, a 56 dp language switch, a 64 dp primary action pinned to the bottom, 18 sp main text with about 1.5x line height for Devanagari, and an English / Hindi switch on every screen except the live recording. The Hindi text is still unreviewed by a native speaker.
- **Guided capture.** A drawn placement picture, a countdown ring, then a progress ring with live vibration and sound meters and a gentle hint if no vibration is felt. A rejected check says which channel failed and why, and nothing is saved.
- **Honest results.** The answer comes first in plain words, then what changed per frequency band with a direction arrow and dB. A flagged check asks for a repeat before anyone acts, and every scored result screen states that Kaan can raise false alarms and miss real problems, and says the "look first" pointers are guesses from the frequency range.
- **A way in without a machine.** A clearly labelled sample machine (example data, cannot be checked) lets anyone see a full result, the trend and the history. The microphone permission is asked only when the first check is recorded.

## 12. References

- DCASE 2023 Task 2, unsupervised anomalous sound detection for machine condition monitoring: https://dcase.community/challenge2023/task-first-shot-unsupervised-anomalous-sound-detection-for-machine-condition-monitoring
- MIMII dataset (normal-only anomaly detection results): https://arxiv.org/abs/1909.09347
- Phone accelerometer pump-state study (Agriculture 13(8):1544): https://www.mdpi.com/2077-0472/13/8/1544
- Phone accelerometer induction-motor dataset (Data in Brief 67, 112916): https://doi.org/10.1016/j.dib.2026.112916
- LiteRT-LM overview and on-device benchmarks: https://developers.google.com/edge/litert-lm/overview
