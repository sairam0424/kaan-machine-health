# On-device narrator: training pipeline

Kaan's detector decides the status and how strong the evidence is. The optional **AI explanation** only words that
decision: a small model that runs on the phone turns the findings into two or three short sentences in English and Hindi.
Before anything is shown, code (`Faithfulness`) checks the reply: it checks numbers, units, direction and a list of
fault, probability and reassurance words. That is a blocklist, not a proof that the text is true. The app shows its normal
fixed text instead when the model's reply is not valid JSON, fails the check, the model cannot be loaded or run, or
generation times out. The model is not meant to decide anything, name a fault or give a percentage; the check catches
some such wording, not all of it.

## What is tested and what is not

| Part | State |
|---|---|
| Findings, prompt, checker, fallback (`domain/.../narrator`) | JVM tests. The whole JVM suite is 439 tests (`core-dsp` 95, `domain` 319, `tools` 25, counted on 20 Dec 2026 on the merge of `main` into the narrator branch), of which only some cover the narrator code; the CI run is the current figure. Run by CI on pushes to `main` and on pull requests (`.github/workflows/ci.yml`: `:core-dsp:test :domain:test :tools:test`); the latest run is not recorded here |
| `narrator-scenarios`, `narrator-check` (laptop CLI) | JVM tests, run by CI on pushes to `main` and on pull requests (`.github/workflows/ci.yml`: `:core-dsp:test :domain:test :tools:test`); the latest run is not recorded here |
| `teacher_generate.py` | 65 offline Python tests, all of them of this one script (`ml/test_teacher_generate.py`; counted and passing on 20 Dec 2026, Python 3.15 on the Mac), against a local fake endpoint only. Run by hand from the repository root: `PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s ml` (CI does not run them). **Never run against a real provider** |
| `train_lora.py`, `export_litertlm.sh` | **Not run.** Written from the Unsloth Gemma 3 (270M) notebook and Google's LiteRT docs; they only parse (`ast`, `bash -n`) |
| Loading a model file on a phone (`LiteRtTextModel`) | **Not run.** Built locally on 20 Dec 2026 (debug and release); no model has been loaded yet. A corrupt model file could still crash the app inside native code, which no fallback can catch. The app sets a flag just before each explanation it asks the model for (which includes loading the model) and just before closing the model, and clears it right after each; if the process dies while the flag is set, for any reason (a crash, the system killing the app, the user swiping it away), the next start finds the flag and switches the feature off, and it can be switched on again |
| Output quality of a fine-tuned 270M model, especially Hindi and exact numbers | **Unknown.** Research found no evidence either way; the check is a safety net, the pass rate is the thing to measure |

## The pipeline

```
narrator-scenarios  ->  teacher_generate.py  ->  narrator-check --keep  ->  train_lora.py  ->  export_litertlm.sh  ->  phone
  (synthetic findings)    (teacher models)        (faithful examples)      (Colab GPU)        (.litertlm file)
```

1. **Findings** (any machine, no network):
   `./gradlew :tools:run --args="narrator-scenarios --out $PWD/build/narrator --count 4000 --seed 1"`
   writes `build/narrator/scenarios.jsonl` (Gradle runs the tool from `tools/`, so give an absolute path). Findings are grouped into families by shape (status, evidence, channels,
   directions) and a family lives in exactly one of train / validation / test, so a test finding is never a re-numbering
   of a training one.
2. **Teachers**: `teacher_generate.py` sends each scenario's prompt to a chat model and appends the replies. With several
   `--model` flags each scenario still goes to just one of them, chosen by a stable hash of the scenario's id (so it
   keeps its teacher whatever `--splits`, `--limit` or the file order are; changing the `--model` list does move some
   scenarios), so more teachers share the work; they do not multiply the examples. Look first with `--dry-run`, then try 20 scenarios with `--limit 20` and read the
   console's meter and your provider's own usage page before sizing the run. Run these from the repository root; values in
   angle brackets are placeholders:

   ```
   export KAAN_TEACHER_KEY_FILE=$HOME/secrets/teacher.key       # chmod 600, one key and nothing else, outside this repo
   export KAAN_TEACHER_BASE_URL=https://teacher.example.com/v1   # your provider's endpoint root (https)

   # 1. sends nothing: shows the plan, an estimate and the first prompt
   python3 ml/teacher_generate.py --scenarios $PWD/build/narrator/scenarios.jsonl --out $PWD/build/narrator/replies.jsonl \
     --model <teacher-model-id> --dry-run

   # 2. a small pilot with a spend cap (add --api anthropic for an Anthropic-style endpoint)
   python3 ml/teacher_generate.py --scenarios $PWD/build/narrator/scenarios.jsonl --out $PWD/build/narrator/replies.jsonl \
     --model <teacher-model-id> --limit 20 \
     --price-in <usd per million input tokens> --price-out <usd per million output tokens> --max-spend-usd 2
   ```

   Run it again to continue: a scenario already answered (same id, model and prompt, with text in the reply) is skipped; an
   edited prompt or an empty reply is asked again, and a scenario asked twice leaves two lines that `narrator-check`
   de-duplicates by id and teacher. Only one run at a time may write a replies file: a second one stops with "another run
   is writing this file" before it sends anything (two runs would pay for every scenario twice, and each counts its own
   spend cap).
3. **Judge** (repository root again; Gradle runs the tool from `tools/`, which is why the paths are absolute):

   ```
   ./gradlew :tools:run --args="narrator-check $PWD/build/narrator/replies.jsonl --keep $PWD/build/narrator/kept.jsonl"
   ```

   It prints pass rates by split, teacher and problem, and writes only the passing train/validation examples, in chat
   format, to `kept.jsonl`. The test split is never written. In the `by split:` line, the first number next to `train`
   (passed/total) is how many training examples you have for the next step.
4. **Train** (Colab, free T4: run `pip install unsloth` in a cell first, upload `ml/train_lora.py` and `kept.jsonl`, and use
   the paths you have there; the ones below are for a machine laid out like this repository):

   ```
   python3 ml/train_lora.py --data $PWD/build/narrator/kept.jsonl --out $PWD/build/narrator/merged
   ```

   Optional flags: `--epochs`, `--batch-size`, `--learning-rate`, `--rank`, `--seed`. Before training anything it stops if
   `kept.jsonl` holds fewer than 200 **training-split** examples (validation examples do not count towards that); 200 is a
   floor, not a target.
5. **Export** (on the Mac, Python 3.12; copy the `merged` folder back from Colab first):

   ```
   ml/export_litertlm.sh $PWD/build/narrator/merged $PWD/build/narrator/export
   ```

   It refuses an output folder that already holds a `.litertlm` file, and prints the file's SHA-256 and the first 12
   characters of it (the About screen shows the same 12 after an in-app import). `KAAN_EXPORT_VENV` can point it at another
   folder for its throw-away virtual environment.
6. **Evaluate before trusting it**: **no evaluation tool exists yet.** `narrator-check` can judge replies from any model if
   you produce a `replies.jsonl` with `input` and `raw` on every line, but running the on-device model over the test-split
   scenarios is not built. Until it is, the fine-tuned model's pass rate is unmeasured. If it turns out low, the app will
   mostly show its fixed text, which is safe but pointless.

## Teacher key and licences (read before spending anything)

- The key goes in a file only you can read (`chmod 600`) **outside this repository**, named by `KAAN_TEACHER_KEY_FILE`,
  holding the key and nothing else (printable ASCII, no spaces or line breaks). The script refuses a key file other users
  can read or one that breaks that format, never prints the key, and never follows a redirect. It talks to an `https`
  endpoint; plain `http` is accepted only for `localhost` and `127.0.0.1`, for testing, and a key sent that way is not
  encrypted. It never uses a proxy (it ignores `http_proxy` and the like, because a proxy would see the key), so it will
  not work from a network where a proxy is the only way out. The key must never be in the app, in a commit, or in a chat.
- Only synthetic findings are sent: no recording, machine name or personal detail exists in them. The held-out `test`
  split is refused unless you pass `--allow-test-split`; the script trusts the `split` field of the scenarios file.
- **Spend.** Prices differ between sources (the console table and OpenRouter list prices disagree). `--max-spend-usd`
  (with `--price-in` and `--price-out`) is optional; when given, the run stops once the measured spend reaches it. It
  counts the tokens the endpoint reports, estimates about 3 characters per token when a reply reports none, and charges a
  failed attempt that may have been billed at its estimated input tokens. Up to `--workers` replies in flight can still push
  the total past the cap, so treat it as a brake, not a guarantee.
- **Rate limits.** HTTP 429 and 5xx answers, dropped connections and truncated replies are retried with back-off
  (`--retries`, 5 by default; a `Retry-After` header is honoured up to 60 seconds). Eight failed requests in a row stop the
  run; HTTP 429 does not count toward that, but 20 rate-limited requests in a row do stop it. Run again to resume.
- **Licences.** Use teachers whose licence lets you train another model on their output, for example open-weight models
  under MIT (DeepSeek V4/V4.1, GLM-5.3-Flash, MiMo V2.6 per their Hugging Face licence tags on 20 Dec 2026). A weights
  licence is not the terms of the hosted service you call, and the hackathon proxy's own terms were not read. As I read
  their terms, Claude, GPT and Gemini restrict using their output to build competing models, so do not train on those
  unless you have checked their current terms. This is a reading of public terms, not legal advice: confirm each teacher's
  licence and the service's terms yourself. The replies file records the model name you asked for (`teacher`) and the one
  the reply names (`answered_model`, when it names one). They can differ, so look at both before you keep the data.

## Getting the model onto a phone

The app has no internet permission and never downloads a model. The only way in is the in-app **Choose model file**
button (About > AI explanation), which opens the system file picker. The app accepts only a file whose name in the picker
ends in `.litertlm`, and copies it into its own private folder (`filesDir/models`).

- For a demo: `adb push narrator.litertlm /sdcard/Download/`, then pick it from Downloads in the picker.
- After an import the About screen shows the first 12 hex characters of the file's SHA-256. Compare them with the value
  `export_litertlm.sh` printed. The app does not check the file against any expected hash, so that comparison is yours
  to make; a file with a different hash is not rejected for that.

The runtime's own native library (`liblitertlm_jni.so`) exists for 64-bit ARM only, plus x86_64 in debug builds. The
release APK also contains armeabi-v7a libraries, but only so that the app still installs on 32-bit phones. On such a phone
the AI explanation cannot run: the app shows that the model file could not run, with the reason, and the feature stays idle
until you switch it off and on again or choose another file; the fixed text keeps working. A 270M model on an x86 emulator
tells you nothing about speed.

## Model choice and Gemma terms

- **Gemma 3 270M** is the planned student (about 290 MB if exported as int8; that is an estimate, not a measurement:
  `export_litertlm.sh` passes no quantisation option, so the precision and size of the first export are unknown). Google's
  stock `.litertlm` for it is gated on Hugging Face, and `train_lora.py` starts from the ungated mirror
  `unsloth/gemma-3-270m-it`. The mirror carries the same Gemma Terms of Use, so it is not a way around them. As I read the
  terms (a reading, not legal advice), a fine-tune counts as a "Model Derivative", and sharing the file would mean passing the
  use restrictions on to recipients, giving them a copy of the Gemma terms, saying that the model was modified, and carrying a
  notice such as "Gemma is provided under and subject to the Gemma Terms of Use" (check the current wording at
  https://ai.google.dev/gemma/terms). **None of these duties is implemented anywhere in this repository or the app yet**
  (there is no Gemma notice file and no link to the Gemma terms in the app), so do not hand the file to anyone before they
  are.
- If the Gemma terms are not acceptable, **Gemma 4 E2B** is reported to be Apache-2.0 and ungated (confirm that on its model
  card). Its `.litertlm` is reported to be about 2.5 GB (not checked here), which would not fit a GitHub release asset
  (2 GiB limit) and would be slow on a mid-range phone.
- The app runs on the CPU backend. As reported in google-ai-edge/LiteRT-LM issue #3280 (not reproduced here), Gemma 3 270M
  printed only padding tokens on LiteRT-LM's GPU backend unless `prefer_activation_type = "fp32"` is added to the bundle's
  `model.toml`; that only matters if you switch the backend to GPU.

## Third-party licences

The app bundles the Apache-2.0 LiteRT-LM runtime. Its `LICENSE` and `THIRD_PARTY_NOTICE.txt` are shipped inside the app
package under `assets/licenses/litertlm/`, and the About screen says so. The Gemma duties above are separate from that, and
are still not implemented.
