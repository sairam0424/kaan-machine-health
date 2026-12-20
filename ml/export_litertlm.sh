#!/usr/bin/env bash
# Turn the merged 16-bit folder from train_lora.py into one .litertlm file the app can load.
#
# NOT RUN YET. Written from Google's LiteRT docs and the Unsloth notebook; the first run is an experiment. The script
# passes no quantisation option, so whether the file comes out int8 (and how big it is) depends on the tool's default.
# Uses Python 3.12 (the version the research notes were verified with) in its own virtual environment on purpose:
# litert-torch pins different versions of torch and transformers than training does. Keep 20 GB of disk free on the Mac.
#
# usage: ml/export_litertlm.sh <merged model folder> <output folder>
#
# What it does: 1) refuses an output folder that already holds a .litertlm file, 2) installs pinned tools into a
# throw-away venv (rebuilt when the pins below change), 3) dry run (checks the model converts, writes nothing), 4) the real
# export, 5) prints the size, the SHA-256, and its first 12 characters. After you import the file in the app (About >
# AI explanation > Choose model file) the screen shows the same first 12 characters, so you can compare them by eye.
# The app does not check the file against any expected hash: the comparison is yours to make.
set -euo pipefail

MERGED_DIR="${1:?usage: export_litertlm.sh <merged model folder> <output folder>}"
OUT_DIR="${2:?usage: export_litertlm.sh <merged model folder> <output folder>}"
VENV="${KAAN_EXPORT_VENV:-$HOME/.cache/kaan-litert-export-venv}"
# Only these are pinned; torch and the other transitive dependencies are whatever pip resolves. transformers is capped
# because newer releases changed internals the converter reads.
PIN_LIST=("litert-torch==0.11.1" "litert-lm==0.21.0" "transformers<5.21")
PINS="${PIN_LIST[*]}"

[ -f "$MERGED_DIR/config.json" ] || { echo "error: $MERGED_DIR has no config.json (is it the merged_16bit folder?)" >&2; exit 2; }
# A leftover file would otherwise be picked up and hashed as if it were this export. (find -H: an output folder that is
# itself a symbolic link is followed, here and in the result lookup below; plain find would not look inside it.)
if [ -d "$OUT_DIR" ] && [ -n "$(find -H "$OUT_DIR" -name '*.litertlm' -type f)" ]; then
  echo "error: $OUT_DIR already contains a .litertlm file; give an empty or new output folder" >&2
  exit 2
fi
command -v python3.12 >/dev/null || { echo "error: python3.12 not found (brew install python@3.12)" >&2; exit 2; }
# --clear below empties the venv folder, so it is only ever used on a folder that is absent, empty, or marked as made by this
# script. Any other folder, even another project's virtual environment, is refused.
# The marker is a file BESIDE the folder, not inside it, for two reasons: `venv --clear` deletes everything inside the
# folder (a marker there would go with it), and written before the venv is created it survives an interrupted creation,
# so the next run can simply redo it. (If you delete the folder by hand, delete "$VENV.made-by-kaan-export" too.)
VENV="${VENV%/}"
[ -n "$VENV" ] || { echo "error: KAAN_EXPORT_VENV must not be empty or /" >&2; exit 2; }
VENV_MARKER="$VENV.made-by-kaan-export"
if [ -e "$VENV" ] && [ ! -f "$VENV_MARKER" ] && [ -n "$(ls -A "$VENV")" ]; then
  echo "error: $VENV exists and was not created by this script; set KAAN_EXPORT_VENV to another path (or empty that folder yourself)" >&2
  exit 2
fi
mkdir -p "$OUT_DIR"

if [ ! -f "$VENV_MARKER" ] || [ ! -x "$VENV/bin/litert-torch" ] || [ "$(cat "$VENV/.pins" 2>/dev/null || true)" != "$PINS" ]; then
  mkdir -p "$(dirname "$VENV")"
  printf 'created by ml/export_litertlm.sh\n' > "$VENV_MARKER"  # first: see the note above
  python3.12 -m venv --clear "$VENV"
  # Do NOT install tensorflow-cpu on macOS: it is not needed and breaks the install there.
  "$VENV/bin/pip" install --upgrade pip
  "$VENV/bin/pip" install "${PIN_LIST[@]}"
  printf '%s\n' "$PINS" > "$VENV/.pins"
fi

echo "== dry run (nothing is written) =="
"$VENV/bin/litert-torch" export_hf --model="$MERGED_DIR" --output_dir="$OUT_DIR" --dry_run=True

echo "== export =="
"$VENV/bin/litert-torch" export_hf --model="$MERGED_DIR" --output_dir="$OUT_DIR"

FILES="$(find -H "$OUT_DIR" -name '*.litertlm' -type f | sort)"
[ -n "$FILES" ] || { echo "error: no .litertlm file was written to $OUT_DIR" >&2; exit 1; }
if [ "$(printf '%s\n' "$FILES" | wc -l | tr -d ' ')" -ne 1 ]; then
  echo "error: the export wrote more than one .litertlm file; pick the right one by hand:" >&2
  printf '%s\n' "$FILES" >&2
  exit 1
fi
FILE="$FILES"
SHA="$(shasum -a 256 "$FILE" | cut -d ' ' -f 1)"
echo "== result =="
ls -l "$FILE"
echo "SHA-256: $SHA"
echo "The app's About screen will show: ${SHA:0:12}"
echo "To try it on a phone: adb push \"$FILE\" /sdcard/Download/, then in the app use Choose model file and pick it (the name must end in .litertlm). See ml/README.md."
