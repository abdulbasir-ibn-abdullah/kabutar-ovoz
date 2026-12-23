#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# Usage: tools/check_contents.sh <app.apk>            (APK)
#        tools/check_contents.sh <app.aab> base/      (app bundle)
# Fails unless the archive holds the real TinyASR engine and the text-to-speech files built in native/prebuilt-tts,
# and every native library in it has 16 KB aligned LOAD segments (Android 15+, required by Google Play).
set -euo pipefail

archive="${1:?usage: $0 <apk|aab> [prefix]}"
prefix="${2:-}"
[ -f "$archive" ] || { echo "$archive: not found" >&2; exit 1; }
root="$(cd "$(dirname "$0")/.." && pwd)"
tts="$root/native/prebuilt-tts"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fail() { echo "$archive: $*" >&2; exit 1; }

listing="$(unzip -Z1 "$archive")"
grep -qx "${prefix}lib/arm64-v8a/libkabutar_speech.so" <<<"$listing" \
  || fail "libkabutar_speech.so is missing: refusing a STUB-engine build"
unzip -p "$archive" "${prefix}lib/arm64-v8a/libkabutar_speech.so" > "$tmp/speech.so"
grep -aq 'Java_uz_oqkabutar_speech_engine_TinyAsrNative_load' "$tmp/speech.so" \
  || fail "libkabutar_speech.so does not export the TinyAsrNative JNI symbols"

# Text-to-speech: libraries, pronunciation data and license texts must be the ones just built.
for f in lib/arm64-v8a/libkabutar_tts.so lib/arm64-v8a/libonnxruntime.so; do
  unzip -p "$archive" "$prefix$f" | cmp - "$tts/jniLibs/${f#lib/}" || fail "$f differs from native/prebuilt-tts"
done
for f in tts/espeak-ng-data/uz_dict tts/espeak-ng-data/phonindex licenses/onnxruntime-ThirdPartyNotices.txt; do
  unzip -p "$archive" "${prefix}assets/$f" | cmp - "$tts/assets/$f" || fail "assets/$f differs from native/prebuilt-tts"
done
for f in LICENSE:LICENSE.txt NOTICE:NOTICE.txt THIRD_PARTY_NOTICES.md:THIRD_PARTY_NOTICES.md; do
  unzip -p "$archive" "${prefix}assets/licenses/${f#*:}" | cmp - "$root/${f%%:*}" || fail "assets/licenses/${f#*:} differs"
done
unzip -p "$archive" "${prefix}lib/arm64-v8a/libkabutar_tts.so" > "$tmp/tts.so"
grep -aq 'Java_uz_oqkabutar_speech_tts_TtsNative_load' "$tmp/tts.so" \
  || fail "libkabutar_tts.so does not export the TtsNative JNI symbols"

python3 -I - "$archive" <<'PY'
import struct, sys, zipfile

bad, seen = [], 0
with zipfile.ZipFile(sys.argv[1]) as z:
    for name in z.namelist():
        if not name.endswith(".so"):
            continue
        data = z.read(name)
        if data[:4] != b"\x7fELF":
            bad.append(f"{name}: not an ELF file")
            continue
        if data[4] != 2:  # 32-bit libraries have no 16 KB requirement
            continue
        seen += 1
        phoff = struct.unpack_from("<Q", data, 32)[0]
        phentsize, phnum = struct.unpack_from("<HH", data, 54)
        for i in range(phnum):
            off = phoff + i * phentsize
            if struct.unpack_from("<I", data, off)[0] == 1:  # PT_LOAD
                align = struct.unpack_from("<Q", data, off + 48)[0]
                if align < 16384:
                    bad.append(f"{name}: LOAD segment aligned to {align} (< 16 KB)")
if not seen:
    bad.append("no 64-bit native libraries found")
if bad:
    sys.exit("\n".join(bad))
print(f"{sys.argv[1]}: {seen} native libraries, all 16 KB aligned")
PY
echo "$archive: contents OK"
