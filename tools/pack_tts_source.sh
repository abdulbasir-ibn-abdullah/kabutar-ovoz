#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
#
# Corresponding Source of the text-to-speech engine for a release (GPL-3.0 section 6): one archive per component, at
# the commits pinned in native/build_piper.sh. Run after native/build_piper.sh.
#
# Usage:  bash tools/pack_tts_source.sh <target-dir>
set -euo pipefail

if [ $# -ne 1 ]; then echo "usage: $0 <target-dir>" >&2; exit 2; fi
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
THIRD="$ROOT/native/third_party"
mkdir -p "$1"

pinned() { # <variable name in build_piper.sh>
  local value
  value="$(sed -n "s/^$1=\"\([0-9a-f]\{40\}\)\".*/\1/p" "$ROOT/native/build_piper.sh")"
  [ -n "$value" ] || { echo "cannot read $1" >&2; exit 1; }
  echo "$value"
}
pack() { # <directory under third_party> <commit>
  [ "$(git -C "$THIRD/$1" rev-parse HEAD)" = "$2" ] || { echo "$1 is not at $2" >&2; exit 1; }
  tar --exclude=.git --sort=name --owner=0 --group=0 --numeric-owner -czf "$OUT/$1-${2:0:7}-source.tar.gz" -C "$THIRD" "$1"
}
OUT="$(cd "$1" && pwd)"

PIPER="$(pinned PIPER_COMMIT)"
ESPEAK="$(pinned ESPEAK_COMMIT)"
ORT="$(pinned ORT_COMMIT)"
pack piper1-gpl "$PIPER"
# The working tree is packed on purpose: it contains the "ch" fix exactly as it was compiled.
if grep -q '^  ipa tS$' "$THIRD/espeak-ng/phsource/ph_kyrgyz"; then
  echo "espeak-ng tree is not the patched one: run native/build_piper.sh first" >&2
  exit 1
fi
pack espeak-ng "$ESPEAK"

# ONNX Runtime is used as a prebuilt library, so its source is fetched only here.
if [ "$(git -C "$THIRD/onnxruntime" rev-parse -q --verify HEAD 2>/dev/null || true)" != "$ORT" ]; then
  mkdir -p "$THIRD/onnxruntime"
  git -C "$THIRD/onnxruntime" init -q
  git -C "$THIRD/onnxruntime" fetch -q --depth 1 https://github.com/microsoft/onnxruntime "$ORT"
  git -C "$THIRD/onnxruntime" checkout -q -f FETCH_HEAD
fi
pack onnxruntime "$ORT"
ls -l "$OUT"/*-source.tar.gz
