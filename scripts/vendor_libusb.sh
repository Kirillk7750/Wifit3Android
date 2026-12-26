#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/third_party/libusb"
VERSION="v1.0.30"
if [[ -f "$DEST/libusb/libusb.h" ]]; then
  echo "libusb $VERSION already vendored"
  exit 0
fi
rm -rf "$DEST"
mkdir -p "$ROOT/third_party"
git clone --depth 1 --branch "$VERSION" https://github.com/libusb/libusb.git "$DEST"
echo "Vendored libusb $VERSION"
