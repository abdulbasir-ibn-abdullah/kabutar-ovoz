#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
#
# Host test of the real text-to-speech stack (same libpiper, espeak-ng, ONNX Runtime version and pronunciation data as
# the APK). Checks the phonemes that reach the model, that every line produces sound, and that no character the app
# can send crashes the engine.
#
# Usage:  bash native/build_piper.sh --host
#         bash tools/check_tts.sh <uz_UZ-cv30fd02-medium.onnx> [out.wav]
set -euo pipefail

if [ $# -lt 1 ]; then echo "usage: $0 <voice.onnx> [out.wav]" >&2; exit 2; fi
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOOL="$ROOT/native/target-tts/host/tts_check"
CONFIG="$ROOT/app/src/main/assets/tts/uz_UZ-cv30fd02-medium.onnx.json"
DATA="$ROOT/native/prebuilt-tts/assets/tts/espeak-ng-data"
run() { "$TOOL" "$1" "$CONFIG" "$DATA" "${@:2}"; }

# text|expected phonemes. "ch" must be tʃ: old espeak-ng data gave "tS", and the voice then said "t".
CASES=(
  "choy|tʃˈɑj"
  "uch|ˈʊtʃ"
  "Chumchuq uchun uchta choynak.|tʃˈʊmtʃʊq ˌʊtʃʊn ˈʊtʃtæ tʃˈɑjnæk."
  "O'zbekcha gapiring, iltimos!|ozbˈektʃæ ɡæpˈyɾyŋ, yɫtˈymɑs!"
  "Janob, jiyda va ming so'm?|dʒˈænɑb, dʒˈyjdæ ʋˈæ mˈyŋ sˈom?"
  "Assalomu alaykum.|ˌæssæɫˈɑmʊ ælˈæjkʊm."
)
OUT="$(printf '%s\n' "${CASES[@]%%|*}" | run "$1" ${2:+--wav "$2"})"
i=0
failed=0
while IFS=$'\t' read -r text phonemes samples _; do
  want="${CASES[$i]#*|}"
  if [ "$phonemes" = "$want" ] && [ "${samples%% *}" -gt 5000 ]; then
    echo "ok    $text -> $phonemes ($samples)"
  else
    echo "FAIL  $text -> $phonemes ($samples), expected $want"
    failed=1
  fi
  i=$((i + 1))
done <<<"$OUT"
[ "$i" -eq "${#CASES[@]}" ] || { echo "FAIL  only $i of ${#CASES[@]} lines came back"; failed=1; }

# Every pair of characters TtsText can output, alone and inside a word: the engine must survive all of them.
LINES="$(python3 -I - <<'PY'
import string
chars = string.ascii_lowercase + " .,!?:;-'\"()"
for a in chars:
    print(" ".join(f"{a}{b} so{a}{b}z" for b in chars))
    print(f"{a} {a.upper()}{a.upper()}{a.upper()}")
PY
)"
N="$(wc -l <<<"$LINES")"
GOT="$(run "$1" <<<"$LINES" | wc -l)" || true
if [ "$GOT" -eq "$N" ]; then echo "ok    $N lines with all character pairs"; else echo "FAIL  engine died after $GOT of $N lines"; failed=1; fi
exit "$failed"
