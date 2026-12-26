#!/usr/bin/env bash
# Lays out CI_R as the local draft directory is laid out, with a clone at the commit under test.
set -euo pipefail
mkdir -p "$CI_R/wt" "$CI_R/scratch/probe-cov" "$CI_R/triage-2026-12"
cp -r ci-verify/bin "$CI_R/triage-2026-12/"
chmod +x "$CI_R"/triage-2026-12/bin/*.sh "$CI_R"/triage-2026-12/bin/chains/*.sh
git clone -q "$GITHUB_WORKSPACE" "$CI_R/wt/fix-1549"
git -C "$CI_R/wt/fix-1549" checkout -q --detach "$HEAD_SHA"
git -C "$CI_R/wt/fix-1549" worktree add -q --detach "$CI_R/wt/probe-cov" "$HEAD_SHA"
