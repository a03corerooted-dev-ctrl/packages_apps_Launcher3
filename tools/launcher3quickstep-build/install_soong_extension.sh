#!/usr/bin/env bash
# Install the opt-in Launcher3QuickStep graph exporter into the local Soong checkout.
set -Eeuo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
LAUNCHER_DIR="$(cd -- "$SCRIPT_DIR/../.." && pwd -P)"
BUILD_TOP="${1:-$LAUNCHER_DIR}"
BUILD_TOP="$(cd -- "$BUILD_TOP" && pwd -P)"
SOONG_DIR="$BUILD_TOP/build/soong"
ANDROID_BP="$SOONG_DIR/android/Android.bp"
SOURCE="$SCRIPT_DIR/soong/quickstep_graph_singleton.go"
DEST="$SOONG_DIR/android/quickstep_graph_singleton.go"

if [[ ! -f "$SOONG_DIR/android/singleton.go" || ! -f "$ANDROID_BP" ]]; then
  echo "error: expected an AOSP Soong checkout under $SOONG_DIR" >&2
  exit 2
fi
if [[ ! -f "$SOURCE" ]]; then
  echo "error: graph exporter source missing: $SOURCE" >&2
  exit 2
fi
if ! grep -Eq '\*\.go' "$ANDROID_BP"; then
  echo "error: this Soong checkout does not glob android/*.go; refusing an unregistered source injection" >&2
  exit 3
fi
if [[ -e "$DEST" ]]; then
  if cmp -s "$SOURCE" "$DEST"; then
    echo "SOONG_EXTENSION=already-installed"
    exit 0
  fi
  echo "error: refusing to overwrite existing Soong file: $DEST" >&2
  exit 4
fi
install -m 0644 "$SOURCE" "$DEST"
echo "SOONG_EXTENSION=installed"
echo "SOONG_SOURCE=$DEST"
