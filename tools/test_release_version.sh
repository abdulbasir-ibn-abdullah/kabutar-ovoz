#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# Tests for tools/release_version.sh. Run: bash tools/test_release_version.sh
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
fail=0; n=0

ok() {  # ok <tag> <version> <code>
  n=$((n+1))
  local out rc
  out="$(bash "$here/release_version.sh" "$1" 2>/dev/null)"; rc=$?
  if [ $rc -ne 0 ] || [ "$out" != "version=$2"$'\n'"code=$3" ]; then echo "FAIL (expected ok): $1 -> rc=$rc '$out'"; fail=$((fail+1)); fi
}
bad() {  # bad <tag>
  n=$((n+1))
  if bash "$here/release_version.sh" "$1" >/dev/null 2>&1; then echo "FAIL (expected reject): '$1'"; fail=$((fail+1)); fi
}

ok v0.0.1 0.0.1 1
ok v0.2.0 0.2.0 200
ok v1.2.3 1.2.3 10203
ok v0.99.99 0.99.99 9999
ok v200.0.0 200.0.0 2000000
ok v200.99.99 200.99.99 2009999
ok v10.10.10 10.10.10 101010

bad v0.0.0
bad v1.08.0
bad v1.07.0
bad v01.2.3
bad v1.2.03
bad v1.2.3-rc1
bad v1.2.3+1
bad v1.2
bad v1.2.3.4
bad 1.2.3
bad V1.2.3
bad v1.100.0
bad v1.0.100
bad v201.0.0
bad v99999999999999999999.0.0
bad "v1.2.3 "
bad ""
bad $'v1.2.3\nx'

echo "release_version tests: $n run, $fail failed"
[ "$fail" -eq 0 ]
