#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# TinyASR (GPL-3.0-or-later, https://github.com/dkaraush/tinyasr) ni Android arm64 uchun statik kutubxona qilib
# build qiladi. Natija (git'ga kirmaydi):
#   native/prebuilt/arm64-v8a/libtinyasr.a
#   native/prebuilt/include/tinyasr.h, tinylid.h
# Shu fayllar bo'lsa Gradle CMake orqali libkabutar_speech.so (JNI) ni yig'adi va ilova haqiqiy dvigatelni ishlatadi;
# bo'lmasa ilova STUB dvigatel bilan build bo'ladi.
#
# Kerak: git, rustup + cargo (Rust >= 1.85, edition 2024). NDK bu skriptga kerak EMAS (statik kutubxona linker
# talab qilmaydi) — .so ni Gradle NDK bilan o'zi yig'adi.
#
# Ishlatish:  bash native/build_tinyasr.sh
set -euo pipefail

TINYASR_REPO="https://github.com/dkaraush/tinyasr"
# Qotirilgan versiya (kutubxona API 9). Yangilasangiz: modellar sha256'ini ModelCatalog.kt'da ham tekshiring.
TINYASR_COMMIT="27a9038d667b49350b529dfcadb45c210f98be75"
TARGET="aarch64-linux-android"

HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$HERE/third_party/tinyasr"
OUT="$HERE/prebuilt"

if [ ! -d "$SRC/.git" ]; then
  mkdir -p "$SRC"
  git -C "$SRC" init -q
  git -C "$SRC" remote add origin "$TINYASR_REPO"
  # Faqat kod: models/ (~1.3 GB) va web/ yuklanmaydi.
  git -C "$SRC" sparse-checkout set --no-cone '/*' '!/models/' '!/web/'
fi
if [ "$(git -C "$SRC" rev-parse -q --verify HEAD 2>/dev/null || true)" != "$TINYASR_COMMIT" ]; then
  git -C "$SRC" fetch -q --depth 1 --filter=blob:none origin "$TINYASR_COMMIT"
  git -C "$SRC" checkout -q FETCH_HEAD
fi
# The tree must be EXACTLY the pinned commit: drop any local edits/untracked files (a cached or tampered checkout
# must never end up in a signed binary), then verify.
git -C "$SRC" reset -q --hard "$TINYASR_COMMIT"
git -C "$SRC" clean -q -fdx
if [ "$(git -C "$SRC" rev-parse HEAD)" != "$TINYASR_COMMIT" ] || [ -n "$(git -C "$SRC" status --porcelain --untracked-files=all)" ]; then
  echo "tinyasr: checkout is not clean at $TINYASR_COMMIT" >&2
  exit 1
fi
echo "tinyasr: $(git -C "$SRC" rev-parse HEAD)"

# Upstream ships no Cargo.lock at this commit (the crate has no dependencies). We keep our own copy in the repo and
# build with --locked, so a build can never silently resolve different crate versions. Copied in AFTER the clean
# check above; it is untracked in the TinyASR checkout (and is part of the source bundle of every release).
cp "$HERE/tinyasr.Cargo.lock" "$SRC/Cargo.lock"

rustup target add "$TARGET" >/dev/null
cargo build --release --locked --features c-api --target "$TARGET" \
  --manifest-path "$SRC/Cargo.toml" --target-dir "$HERE/target"

mkdir -p "$OUT/arm64-v8a" "$OUT/include"
cp "$HERE/target/$TARGET/release/libtinyasr.a" "$OUT/arm64-v8a/libtinyasr.a"
cp "$SRC/include/tinyasr.h" "$OUT/include/tinyasr.h"
cp "$SRC/include/tinylid.h" "$OUT/include/tinylid.h"   # til aniqlash — o'sha kutubxonada
echo "Tayyor: $OUT/arm64-v8a/libtinyasr.a ($(du -h "$OUT/arm64-v8a/libtinyasr.a" | cut -f1))"
