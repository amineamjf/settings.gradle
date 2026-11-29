#!/usr/bin/env bash
# Pushes a folder of CI results to its own branch so they can be read without the Actions UI.
set -euo pipefail
dir="$1"; branch="$2"
work="$(mktemp -d)"
cp -r "$dir"/. "$work"/
echo "commit: $GITHUB_SHA  run: $GITHUB_RUN_ID" > "$work/RUN.txt"
cd "$work"
git init -q -b "$branch"
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git add -A
git commit -qm "CI report for $GITHUB_SHA"
git push -qf "https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}.git" "$branch"
