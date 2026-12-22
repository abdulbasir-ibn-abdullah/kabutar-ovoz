#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# Usage: tools/release_version.sh v<major>.<minor>.<patch>
# Prints two lines:  version=<major>.<minor>.<patch>  and  code=<major*10000 + minor*100 + patch>.
# Rejects anything else: suffixes, missing/extra parts, leading zeros, minor/patch > 99, major > 200, and v0.0.0
# (versionCode must be >= 1). Tested by tools/test_release_version.sh.
set -euo pipefail

tag="${1:-}"
re='^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'
if [[ ! "$tag" =~ $re ]]; then
  echo "Tag '$tag' is not v<major>.<minor>.<patch> (no leading zeros, no suffix)" >&2
  exit 1
fi
major=${BASH_REMATCH[1]}; minor=${BASH_REMATCH[2]}; patch=${BASH_REMATCH[3]}
# Length guard first, so huge numbers cannot overflow bash arithmetic.
if [ "${#major}" -gt 3 ] || [ "${#minor}" -gt 2 ] || [ "${#patch}" -gt 2 ] \
   || [ "$major" -gt 200 ] || [ "$minor" -gt 99 ] || [ "$patch" -gt 99 ]; then
  echo "minor/patch must be <= 99 and major <= 200 for versionCode" >&2
  exit 1
fi
code=$((major * 10000 + minor * 100 + patch))
if [ "$code" -lt 1 ]; then
  echo "v0.0.0 is not allowed (versionCode would be 0)" >&2
  exit 1
fi
echo "version=${major}.${minor}.${patch}"
echo "code=${code}"
