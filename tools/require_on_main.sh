#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# Release gate: the commit being released ($GITHUB_SHA, or the first argument) must be an ancestor of origin/main,
# so a tag pushed on an unreviewed side branch can never be built and signed. Needs a full-history checkout.
set -euo pipefail
sha="${1:-${GITHUB_SHA:?GITHUB_SHA not set}}"
# The full-history checkout (fetch-depth: 0) already holds origin/main. Do NOT fetch here: the checkout runs with
# persist-credentials: false, so a fetch from a private repo has no credentials and fails (first run, 2026-12-22).
if ! git rev-parse --verify --quiet refs/remotes/origin/main >/dev/null; then
  echo "origin/main is missing from the checkout (need fetch-depth: 0)" >&2
  exit 1
fi
if ! git merge-base --is-ancestor "$sha" refs/remotes/origin/main; then
  echo "Refusing to release: commit $sha is not on origin/main" >&2
  exit 1
fi
echo "OK: $sha is on origin/main"
