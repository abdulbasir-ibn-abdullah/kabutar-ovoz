#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# Release gate: the commit being released ($GITHUB_SHA, or the first argument) must be an ancestor of origin/main,
# so a tag pushed on an unreviewed side branch can never be built and signed. Needs a full-history checkout.
set -euo pipefail
sha="${1:-${GITHUB_SHA:?GITHUB_SHA not set}}"
git fetch --no-tags --quiet origin '+refs/heads/main:refs/remotes/origin/main'
if ! git merge-base --is-ancestor "$sha" refs/remotes/origin/main; then
  echo "Refusing to release: commit $sha is not on origin/main" >&2
  exit 1
fi
echo "OK: $sha is on origin/main"
