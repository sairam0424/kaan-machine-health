# Kaan: the ustaad's ear for every small machine

**iQOO Builders Cup, India Edition | Track: Open Innovation | Team: Not-Human's (solo lead)**
**Status: idea stage. All code will be written during the Cup (Dec 16 to 27, 2026).**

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
2. **Learn the normal:** on a machine's first check, Kaan stores that machine's own healthy signature. No labelled fault data is needed.
3. **Score the drift:** on every later check Kaan measures how far the machine has moved from its own normal.
4. **Explain:** if it has drifted, Kaan names the frequency band that changed and what to check first (for example, "bearing-zone noise rising; check lubrication and mounting").
5. **Record:** Kaan writes a one-page health record the technician can share with the owner. The camera reads the motor nameplate (make, HP, RPM) and attaches it to the record.

**What we claim and what we do not.** Kaan detects *change from a machine's own normal*. It does not diagnose faults, and it does not replace a mechanic. It tells the owner when to call one.

## 4. Why the phone is central

| Phone capability | Role |
|---|---|
| Accelerometer (highest rate Android allows) | Contact vibration of the machine body |
| Microphone | Airborne sound of the machine |
| Camera | Reads the motor nameplate; scans placement |
| Haptics | Buzz tells the user when the phone is held steady |
| On-device NPU / GPU | Runs the anomaly model and a small on-device LLM |
| Local storage | Per-machine baseline and health history, fully offline |

Everything runs on the phone. It works in fields and mills with no signal, and no audio leaves the device.

## 5. AI approach

- **Per-machine baseline:** features from the vibration and sound signals (spectral bands, band-energy ratios) are modelled per machine, per phone, per placement. Drift is scored against that baseline. This is the "normal-only" setting studied in the DCASE anomalous-sound benchmarks.
- **On-device LLM:** a small model (Gemma-class, run with LiteRT-LM on the GPU) turns drift scores into plain-language explanations and a work order. The model is a helper for wording; the drift score comes from the signal model, not the LLM.
- **Tool-calling flow:** the assistant calls recording, comparison, nameplate-reading and logging tools in order.
- **Languages:** Hindi and English templates for the core explanations. Free-form questions are English first.

## 6. Design choices that follow documented limits

These choices come from published evidence we reviewed, not from assumption.

- Android apps targeting API 31 or higher are capped at 200 Hz for the accelerometer unless they hold the HIGH_SAMPLING_RATE_SENSORS permission (a normal permission, granted at install). We request it.
- Background apps get no accelerometer events on Android 9 and above. Kaan is therefore a **foreground 30-second check**, not an always-on monitor.
- Normal-only anomaly detection is uneven across machines (per-machine results in the MIMII benchmark range from AUC 0.45 to 1.00) and degrades when the microphone, placement or speed changes. So Kaan keeps one baseline per machine, phone and placement, and we report per-machine results honestly.
- Phone accelerometer studies show high accuracy on single machines with labelled faults in the lab, but these are not field evidence. We will test on real machines.
- Best-measured on-device LLM path today: LiteRT-LM on the GPU with a Gemma-class model. NPU routes are an optional stretch.

## 7. Five-day prototype plan (Dec 16 to 20)

| Day | Goal |
|---|---|
| 1 | Sensing and recording pipeline, feature extraction, haptic placement guide |
| 2 | Baseline learning and drift scoring, tested on fans, motors and a washing machine with seeded faults (added weight, loosened mount) |
| 3 | Nameplate scan, explanation templates, on-device LLM wording, health-record page |
| 4 | **Field test on at least 3 real pumps or mills.** Report results, including misses |
| 5 | Polish, offline test, team video |

Stack: React Native / Expo (TypeScript) with small native Android modules for high-rate sensing, audio capture and the on-device model runtime.

## 8. Validation we will publish

- Detection results on at least 3 real machines, with false alarms and misses shown.
- Time to first useful result for a new machine.
- Battery and heat during a 30-second check and during a 10-check session.
- Interviews with about 10 technicians or owners about whether a health record changes what they do.

## 9. Business viability

- **Technician-led distribution:** technicians pay a small monthly fee to run unlimited checks and issue health records to their customers.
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
| Drift score is noisy on some machines | Per-machine baseline, repeat-check averaging, show confidence, publish misses |
| Placement changes the signal | Haptic guide, on-screen marker, baseline tied to placement |
| Android limits background sensing | Foreground check by design |
| LLM output quality in Hindi is unproven | Deterministic Hindi and English templates for core text; LLM is optional wording |
| Overclaiming | No diagnosis claims; the app says "changed, check this" |

## 12. References

- DCASE 2023 Task 2, unsupervised anomalous sound detection for machine condition monitoring: https://dcase.community/challenge2023/task-first-shot-unsupervised-anomalous-sound-detection-for-machine-condition-monitoring
- MIMII dataset (normal-only anomaly detection results): https://arxiv.org/abs/1909.09347
- Phone accelerometer pump-state study (Agriculture 13(8):1544): https://www.mdpi.com/2077-0472/13/8/1544
- Phone accelerometer induction-motor dataset (Data in Brief 67, 112916): https://doi.org/10.1016/j.dib.2026.112916
- LiteRT-LM overview and on-device benchmarks: https://developers.google.com/edge/litert-lm/overview
