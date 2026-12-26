#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
git clone --filter=blob:none https://github.com/OliverRhyme/wifit3-termux.git "$TMP/wifit3"
git -C "$TMP/wifit3" checkout 64be4a3eb8762434f60c7aa3d65e4a51cb464a80
mkdir -p "$ROOT/app/src/main/python"
if [ -d "$TMP/wifit3/src/wifit3" ]; then
  rm -rf "$ROOT/app/src/main/python/wifit3"
  cp -R "$TMP/wifit3/src/wifit3" "$ROOT/app/src/main/python/wifit3"
fi
cp "$TMP/wifit3/LICENSE" "$ROOT/THIRD_PARTY_WIFIT3_LICENSE" 2>/dev/null || true
echo "Pinned Wifit3 source vendoring complete (where source layout matched)."
