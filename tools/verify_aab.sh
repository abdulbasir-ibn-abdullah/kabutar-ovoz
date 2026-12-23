#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# Usage: tools/verify_aab.sh <app.aab> <expected certificate SHA-256, hex without colons>
# An app bundle carries a JAR signature (apksigner cannot read it): every entry must be signed, by exactly one
# certificate, and that certificate must be the expected one. Prints only the certificate digest.
set -euo pipefail

aab="${1:?usage: $0 <aab> <sha256>}"
expected="$(tr -d ': ' <<<"${2:?usage: $0 <aab> <sha256>}" | tr 'a-f' 'A-F')"
[ -f "$aab" ] || { echo "$aab: not found" >&2; exit 1; }
export LC_ALL=C
en=(-J-Duser.language=en -J-Duser.country=US)

if ! out="$(jarsigner "${en[@]}" -verify "$aab" 2>&1)"; then
  echo "$aab: signature verification failed" >&2
  exit 1
fi
# jarsigner exits 0 for unsigned archives and for entries added after signing: read what it says.
if ! grep -q '^jar verified\.' <<<"$out" || grep -qi 'unsigned entries' <<<"$out"; then
  echo "$aab: not signed, or it contains unsigned entries" >&2
  exit 1
fi
certs="$(keytool "${en[@]}" -printcert -jarfile "$aab")"
digests="$(sed -n 's/^[[:space:]]*SHA256:[[:space:]]*//p' <<<"$certs" | tr -d ': ' | tr 'a-f' 'A-F' | sort -u)"
echo "AAB signer certificate SHA-256: $digests"
if [ "$digests" != "$expected" ]; then
  echo "$aab: certificate does not match the expected release certificate" >&2
  exit 1
fi
