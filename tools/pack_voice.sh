#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
#
# Prepares the text-to-speech voice for hosting (docs/MODELS.md): checks the sha256 of the original file, compresses
# it reproducibly and writes it, with its model card, with web-server friendly permissions. Uploads nothing.
#
# Usage:  bash tools/pack_voice.sh <uz_UZ-cv30fd02-medium.onnx> <target-dir>
set -euo pipefail

NAME="uz_UZ-cv30fd02-medium.onnx"
SHA256="17f58be9ccfdb33330a7cee6ebb4729458779f62fe030f8d1147f6135ba65e27" # same value as ModelCatalog.VOICE_UZ

if [ $# -ne 2 ]; then echo "usage: $0 <$NAME> <target-dir>" >&2; exit 2; fi
echo "$SHA256  $1" | sha256sum -c --quiet -
umask 022
install -d -m 0755 "$2"
chmod 0755 "$2"
gzip -9nc -- "$1" > "$2/$NAME.gz.part"
gzip -dc "$2/$NAME.gz.part" | sha256sum | grep -q "^$SHA256 "
chmod 0644 "$2/$NAME.gz.part"
mv "$2/$NAME.gz.part" "$2/$NAME.gz"
# The attribution must stay with the voice (THIRD_PARTY_NOTICES.md).
install -m 0644 "$(dirname "$0")/../app/src/main/assets/licenses/uz_UZ-cv30fd02-medium-MODEL_CARD.txt" "$2/MODEL_CARD.txt"
ls -l "$2"
sha256sum "$2/$NAME.gz"
