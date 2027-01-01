#!/usr/bin/env bash
# Install the opt-in Launcher3QuickStep graph exporter into the local Soong checkout.
set -Eeuo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
LAUNCHER_DIR="$(cd -- "$SCRIPT_DIR/../.." && pwd -P)"
BUILD_TOP="${1:-$LAUNCHER_DIR}"
BUILD_TOP="$(cd -- "$BUILD_TOP" && pwd -P)"
SOONG_DIR="$BUILD_TOP/build/soong"
ANDROID_BP="$SOONG_DIR/Android.bp"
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
if [[ -e "$DEST" ]] && ! cmp -s "$SOURCE" "$DEST"; then
  echo "error: refusing to overwrite existing Soong file: $DEST" >&2
  exit 4
fi

# Android 16 Soong uses an explicit srcs list for the soong-android Go package.
# Add exactly one source entry; do not rewrite or replace the rest of Android.bp.
python3 - "$ANDROID_BP" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
entry = '"android/quickstep_graph_singleton.go",'
if entry not in text:
    anchor = '"android/singleton.go",'
    if text.count(anchor) != 1:
        raise SystemExit("error: expected exactly one android/singleton.go entry in Soong Android.bp")
    text = text.replace(anchor, anchor + "\n        " + entry, 1)
    path.write_text(text, encoding="utf-8")
PY

if [[ ! -e "$DEST" ]]; then
  install -m 0644 "$SOURCE" "$DEST"
fi
echo "SOONG_EXTENSION=installed"
echo "SOONG_SOURCE=$DEST"
echo "SOONG_BUILD_FILE=$ANDROID_BP"
