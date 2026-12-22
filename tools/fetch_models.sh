#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
#
# Fetches the five TinyASR model files the app needs from the official TinyASR repository at the pinned commit
# 27a9038 and installs them (still gzip-compressed, unmodified) into a directory you can serve over HTTPS
# (docs/MODELS.md). Every file is checked twice: sha256 of the .gz and sha256 of the decompressed content; a mismatch
# aborts. Directories are created 0755 and files 0644 regardless of the caller's umask (a restrictive umask such as
# 027 would otherwise make the web server answer 404/403).
#
# Usage:    bash tools/fetch_models.sh <target-dir>
#           bash tools/fetch_models.sh --dry-run <target-dir>     # prints what would be done, no network, no writes
set -euo pipefail

COMMIT="27a9038d667b49350b529dfcadb45c210f98be75"
BASE="https://raw.githubusercontent.com/dkaraush/tinyasr/$COMMIT/models"

# name  sha256(.gz)  sha256(decompressed; same values as docs/MODELS.md and ModelCatalog.kt)
FILES=(
  "uz.tzf.gz 525696fb30a35ca5adb5615faec55553f451b9c2aa5401b33fa15bec2ae833b6 1d792a998e99f902e9fb5222efcbf9c0672bcd933f7b547f796dc5e29586058a"
  "en-ru-uk.tzf.gz 5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53 78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69"
  "silero_vad.onnx.gz 4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13 f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31"
  "tinylid.bin.gz 3c5a84e8ef21c8245f07a9fe1f3ea2c0bf1366b2a2db7ecc26668d491ecf8e79 fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc"
  "tinypar.tpar.gz e8b35212b43fd673de7fd86ced813fe44a2b126132a52b1c394d227e04917f4c 0a1d94dd4580a67ba3a38946ff66681e2640bf02e411604410a12b6103896ac9"
)

DRY=0
if [ "${1:-}" = "--dry-run" ]; then DRY=1; shift; fi
if [ $# -ne 1 ] || [ -z "$1" ]; then
  echo "usage: $0 [--dry-run] <target-dir>" >&2
  exit 2
fi
DEST="$1"

if [ "$DRY" = 1 ]; then
  echo "dry run: would install into $DEST (dirs 0755, files 0644) from $BASE"
  for row in "${FILES[@]}"; do
    read -r name gz raw <<<"$row"
    echo "  $name  gz=$gz  raw=$raw"
  done
  exit 0
fi

umask 022
install -d -m 0755 "$DEST"
chmod 0755 "$DEST"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

check() { echo "$2  $1" | sha256sum -c --quiet -; }

for row in "${FILES[@]}"; do
  read -r name gz raw <<<"$row"
  if [ -f "$DEST/$name" ] && check "$DEST/$name" "$gz" 2>/dev/null; then
    echo "present:  $name"
    continue
  fi
  echo "fetching: $name"
  curl -fSL --retry 3 -o "$TMP/$name" "$BASE/$name"
  check "$TMP/$name" "$gz"
  gzip -dc "$TMP/$name" > "$TMP/raw"
  check "$TMP/raw" "$raw"
  install -m 0644 "$TMP/$name" "$DEST/$name"
done
chmod 0644 "$DEST"/*.gz
echo "Done: $DEST"
ls -l "$DEST"
