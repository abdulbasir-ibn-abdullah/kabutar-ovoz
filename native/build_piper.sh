#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
#
# Builds the text-to-speech engine for Android arm64: libpiper (piper1-gpl, GPL-3.0-or-later) + espeak-ng
# (GPL-3.0-or-later) + ONNX Runtime (MIT, Microsoft's unmodified Android library). Output (not in git):
#   native/prebuilt-tts/jniLibs/arm64-v8a/libkabutar_tts.so, libonnxruntime.so
#   native/prebuilt-tts/assets/licenses/...             license texts of these components
#   native/prebuilt-tts/assets/tts/espeak-ng-data/...   pronunciation data (Uzbek + English)
# Gradle packages them when they exist; without them the app builds with text-to-speech disabled.
#
# Everything downloaded is pinned: git commits, and sha256 for the ONNX Runtime archive.
# Needs: git, curl, unzip, python3, a host C/C++ compiler, Android SDK with NDK and CMake 3.22.1.
#
# Usage:  bash native/build_piper.sh          # Android libraries + data
#         bash native/build_piper.sh --host   # also native/target-tts/host/tts_check (Linux x86-64, see tts/tts_check.cpp)
set -euo pipefail

PIPER_REPO="https://github.com/OHF-Voice/piper1-gpl"
PIPER_VERSION="1.9.2"
PIPER_COMMIT="d38c23a6bfcd8f35341a01f44136883a622402bd" # tag v1.9.2
ESPEAK_REPO="https://github.com/espeak-ng/espeak-ng"
ESPEAK_COMMIT="212928b394a96e8fd2096616bfd54e17845c48f6" # the commit piper 1.9.2 itself uses
# 1.22.0 on purpose (the version libpiper 1.9.2 defaults to). Newer Android builds contain a telemetry client
# (seen in 1.27.0 and 1.32.0; the 1.32.0 AAR even adds a TelemetryInitializer provider). Read docs/RESEARCH.md
# before changing it.
ORT_VERSION="1.22.0"
ORT_ANDROID_URL="https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ORT_VERSION/onnxruntime-android-$ORT_VERSION.aar"
ORT_ANDROID_SHA256="04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2"
ORT_COMMIT="f217402897f40ebba457e2421bc0a4702771968e" # tag v1.22.0: license texts here, source in tools/pack_tts_source.sh
ORT_LICENSE_SHA256="2f07c72751aed99790b8a4869cf2311df85a860b22ded05fa22803587a48922c"
ORT_NOTICES_SHA256="e9e90971a8e75a9a8ac0c6412e29c1202d079998389915aa485f46c816c3b4cc"
ORT_LINUX_URL="https://github.com/microsoft/onnxruntime/releases/download/v$ORT_VERSION/onnxruntime-linux-x64-$ORT_VERSION.tgz"
ORT_LINUX_SHA256="8344d55f93d5bc5021ce342db50f62079daf39aaafb5d311a451846228be49b3"

ABI="arm64-v8a"
MIN_SDK=24
NDK_VERSION="${NDK_VERSION:-27.0.12077973}"
CMAKE_VERSION="3.22.1"
JOBS="${JOBS:-2}"

HOST_TOOL=0
case "${1:-}" in
  "") ;;
  --host) HOST_TOOL=1 ;;
  *) echo "usage: $0 [--host]" >&2; exit 2 ;;
esac

HERE="$(cd "$(dirname "$0")" && pwd)"
THIRD="$HERE/third_party"
WORK="$HERE/target-tts"
OUT="$HERE/prebuilt-tts"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f "$HERE/../local.properties" ]; then
  SDK="$(sed -n 's/^sdk\.dir=//p' "$HERE/../local.properties")"
fi
NDK="$SDK/ndk/$NDK_VERSION"
CMAKE="$SDK/cmake/$CMAKE_VERSION/bin/cmake"
NINJA="$SDK/cmake/$CMAKE_VERSION/bin/ninja"
for f in "$NDK/build/cmake/android.toolchain.cmake" "$CMAKE" "$NINJA"; do
  if [ ! -e "$f" ]; then echo "Missing $f (install NDK $NDK_VERSION and CMake $CMAKE_VERSION; set ANDROID_HOME)" >&2; exit 1; fi
done

# --- Sources: exactly the pinned commit, no local edits ---
fetch_commit() { # <dir> <repo> <commit>
  local dir="$1" repo="$2" commit="$3"
  if [ ! -d "$dir/.git" ]; then
    mkdir -p "$dir"
    git -C "$dir" init -q
    git -C "$dir" remote add origin "$repo"
  fi
  if [ "$(git -C "$dir" rev-parse -q --verify HEAD 2>/dev/null || true)" != "$commit" ]; then
    git -C "$dir" fetch -q --depth 1 origin "$commit"
    git -C "$dir" checkout -q -f FETCH_HEAD
  fi
  git -C "$dir" reset -q --hard "$commit"
  git -C "$dir" clean -q -fdx
  if [ "$(git -C "$dir" rev-parse HEAD)" != "$commit" ] || [ -n "$(git -C "$dir" status --porcelain --untracked-files=all)" ]; then
    echo "$dir: checkout is not clean at $commit" >&2
    exit 1
  fi
}
fetch_commit "$THIRD/piper1-gpl" "$PIPER_REPO" "$PIPER_COMMIT"
fetch_commit "$THIRD/espeak-ng" "$ESPEAK_REPO" "$ESPEAK_COMMIT"

# Same fix as piper1-gpl#400 (espeak-ng#2727): Uzbek takes "ch" from the Kyrgyz phoneme table, whose `ipa tS` line
# prints a literal "S". The voice has no such symbol, so without the fix "ch" is spoken as "t".
python3 -I - "$THIRD/espeak-ng/phsource/ph_kyrgyz" <<'PY'
import sys
path = sys.argv[1]
text = open(path, encoding="utf-8").read()
for name in ("tS", "dZ", "S", "N", "X"):
    line = f"\n  ipa {name}\n"
    if line not in text:
        sys.exit(f"ph_kyrgyz: 'ipa {name}' not found; espeak-ng changed, check the patch")
    text = text.replace(line, "\n")
open(path, "w", encoding="utf-8").write(text)
PY

# --- ONNX Runtime ---
download() { # <url> <sha256> <file>
  if [ -f "$3" ] && echo "$2  $3" | sha256sum -c --quiet - 2>/dev/null; then return; fi
  mkdir -p "$(dirname "$3")"
  curl -fsSL --retry 3 --proto '=https' --proto-redir '=https' -o "$3.part" "$1"
  echo "$2  $3.part" | sha256sum -c --quiet -
  mv "$3.part" "$3"
}
ORT_AAR="$THIRD/onnxruntime-android/$ORT_VERSION.aar"
download "$ORT_ANDROID_URL" "$ORT_ANDROID_SHA256" "$ORT_AAR"
rm -rf "$WORK/ort-android"
mkdir -p "$WORK/ort-android"
unzip -q "$ORT_AAR" "jni/$ABI/libonnxruntime.so" 'headers/*' -d "$WORK/ort-android" # the AAR's Java part is not used

# --- Host espeak-ng compiles the pronunciation data ---
rm -rf "$WORK/data"
"$CMAKE" -S "$THIRD/espeak-ng" -B "$WORK/espeak-host" -G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_BUILD_TYPE=Release \
  -DENABLE_TESTS=OFF -DUSE_ASYNC=OFF -DUSE_MBROLA=OFF -DUSE_LIBSONIC=OFF -DUSE_LIBPCAUDIO=OFF -DUSE_KLATT=OFF \
  -DUSE_SPEECHPLAYER=OFF -DSONIC_LIB=unused -DSONIC_INC="$THIRD/espeak-ng" >/dev/null
"$CMAKE" --build "$WORK/espeak-host" --target espeak-ng-bin -j "$JOBS"
ESPEAK_HOST="$WORK/espeak-host/src/espeak-ng"
DATA="$WORK/data/espeak-ng-data"
mkdir -p "$DATA/lang/trk" "$DATA/lang/gmw" "$DATA/voices" "$WORK/data/dictsource"
cp "$THIRD/espeak-ng/espeak-ng-data/lang/trk/uz" "$DATA/lang/trk/uz"
cp "$THIRD/espeak-ng/espeak-ng-data/lang/gmw/en" "$DATA/lang/gmw/en"
cp -r "$THIRD/espeak-ng/phsource" "$WORK/data/phsource"
# English is needed too: espeak-ng switches to it for symbols and words that Uzbek rules cannot read, and it CRASHES
# (segmentation fault) when that dictionary is missing.
cp "$THIRD/espeak-ng/dictsource/"{uz,en}_{rules,list} "$WORK/data/dictsource/"
export ESPEAK_DATA_PATH="$WORK/data"
(cd "$WORK/data/phsource" && "$ESPEAK_HOST" --compile-intonations && "$ESPEAK_HOST" --compile-phonemes) >"$WORK/data/compile.log" 2>&1 \
  || { cat "$WORK/data/compile.log" >&2; exit 1; }
(cd "$WORK/data/dictsource" && "$ESPEAK_HOST" --compile=uz && "$ESPEAK_HOST" --compile=en) >>"$WORK/data/compile.log" 2>&1 \
  || { cat "$WORK/data/compile.log" >&2; exit 1; }

# Gate: "ch" must be tʃ. A build that would say "toy" for "choy" never reaches an APK.
CH="$("$ESPEAK_HOST" -v uz -q --ipa 'choy' | tr -d ' \n')"
unset ESPEAK_DATA_PATH
if [ "$CH" != "tʃˈɑj" ]; then echo "Uzbek 'choy' is pronounced '$CH' instead of 'tʃˈɑj': refusing to build" >&2; exit 1; fi
echo "espeak-ng data: choy -> $CH"

# --- Android library ---
COMMON=(-G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_BUILD_TYPE=Release -DPIPER_VERSION="$PIPER_VERSION"
  -DPIPER_DIR="$THIRD/piper1-gpl" -DESPEAK_DIR="$THIRD/espeak-ng")
"$CMAKE" -S "$HERE/tts" -B "$WORK/android-$ABI" "${COMMON[@]}" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$ABI" \
  -DANDROID_PLATFORM="android-$MIN_SDK" -DANDROID_STL=c++_static \
  -DCMAKE_C_FLAGS="-ffile-prefix-map=$HERE=native" -DCMAKE_CXX_FLAGS="-ffile-prefix-map=$HERE=native" \
  -DORT_LIB="$WORK/ort-android/jni/$ABI/libonnxruntime.so" -DORT_INCLUDE="$WORK/ort-android/headers" >/dev/null
"$CMAKE" --build "$WORK/android-$ABI" --target kabutar_tts -j "$JOBS"

rm -rf "$OUT"
install -d "$OUT/jniLibs/$ABI" "$OUT/assets/tts/espeak-ng-data/lang/"{trk,gmw}
STRIP="$(echo "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip)"
"$STRIP" --strip-unneeded -o "$OUT/jniLibs/$ABI/libkabutar_tts.so" "$WORK/android-$ABI/libkabutar_tts.so"
cp "$WORK/ort-android/jni/$ABI/libonnxruntime.so" "$OUT/jniLibs/$ABI/libonnxruntime.so"
for f in phontab phonindex phondata intonations uz_dict en_dict lang/trk/uz lang/gmw/en; do
  cp "$DATA/$f" "$OUT/assets/tts/espeak-ng-data/$f"
done

# License texts travel inside the APK (assets/licenses); the Android AAR of ONNX Runtime does not contain its own.
LIC="$OUT/assets/licenses"
install -d "$LIC"
for row in "LICENSE $ORT_LICENSE_SHA256" "ThirdPartyNotices.txt $ORT_NOTICES_SHA256"; do
  read -r name sha <<<"$row"
  download "https://raw.githubusercontent.com/microsoft/onnxruntime/$ORT_COMMIT/$name" "$sha" "$THIRD/onnxruntime-licenses/$name"
  cp "$THIRD/onnxruntime-licenses/$name" "$LIC/onnxruntime-${name%.txt}.txt"
done
cp "$THIRD/piper1-gpl/COPYING" "$LIC/piper1-gpl-COPYING.txt"
cp "$THIRD/espeak-ng/COPYING" "$LIC/espeak-ng-COPYING.txt"
cp "$THIRD/espeak-ng/COPYING.UCD" "$LIC/espeak-ng-COPYING.UCD.txt"

# 16 KB page alignment of every library (Android 15+).
READELF="$(dirname "$STRIP")/llvm-readelf"
for so in "$OUT/jniLibs/$ABI"/*.so; do
  while read -r align; do
    if [ $((align)) -lt 16384 ]; then echo "$so: LOAD segment aligned to $align (< 16 KB)" >&2; exit 1; fi
  done < <("$READELF" -lW "$so" | awk '$1 == "LOAD" { print $NF }')
done

# --- Host check tool ---
if [ "$HOST_TOOL" = 1 ]; then
  ORT_TGZ="$THIRD/onnxruntime-linux/$ORT_VERSION.tgz"
  download "$ORT_LINUX_URL" "$ORT_LINUX_SHA256" "$ORT_TGZ"
  rm -rf "$WORK/ort-linux"
  mkdir -p "$WORK/ort-linux"
  tar -xzf "$ORT_TGZ" -C "$WORK/ort-linux" --strip-components=1
  "$CMAKE" -S "$HERE/tts" -B "$WORK/host" "${COMMON[@]}" \
    -DORT_LIB="$WORK/ort-linux/lib/libonnxruntime.so.1" -DORT_INCLUDE="$WORK/ort-linux/include" >/dev/null
  "$CMAKE" --build "$WORK/host" --target tts_check -j "$JOBS"
  echo "Host tool: $WORK/host/tts_check"
fi

echo "Done: $OUT"
(cd "$OUT" && find . -type f -printf '%10s  %p\n' | sort -k2)
