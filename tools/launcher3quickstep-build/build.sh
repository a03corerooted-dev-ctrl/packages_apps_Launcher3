#!/usr/bin/env bash
# Target-scoped Launcher3QuickStep build entry point.
set -Eeuo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
LAUNCHER_DIR="$(cd -- "$SCRIPT_DIR/../.." && pwd -P)"
BUILD_TOP="$LAUNCHER_DIR"
while [[ "$BUILD_TOP" != "/" && ! -f "$BUILD_TOP/build/envsetup.sh" ]]; do
  BUILD_TOP="$(dirname -- "$BUILD_TOP")"
done
if [[ ! -f "$BUILD_TOP/build/envsetup.sh" ]]; then
  echo "error: Android source root not found above $LAUNCHER_DIR" >&2
  exit 2
fi
if [[ "$(realpath --relative-to="$BUILD_TOP" "$LAUNCHER_DIR")" != "packages/apps/Launcher3" ]]; then
  echo "error: expected checkout at packages/apps/Launcher3" >&2
  exit 2
fi
PRODUCT="${LUNCH_TARGET:-aosp_arm64-trunk_staging-eng}"
OUT_DIR="${LAUNCHER3QUICKSTEP_ARTIFACT_DIR:-$BUILD_TOP/artifacts/Launcher3QuickStep}"
exec python3 "$SCRIPT_DIR/quickstep_build.py" build \
  --top "$BUILD_TOP" --lunch "$PRODUCT" --product-out "${PRODUCT_OUT:-}" \
  --artifact-dir "$OUT_DIR"
