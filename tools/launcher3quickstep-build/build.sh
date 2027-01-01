#!/usr/bin/env bash
# Build only the Launcher3QuickStep APK from an initialized Android 16 tree.
set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
LAUNCHER_DIR="$(cd -- "$SCRIPT_DIR/../.." && pwd -P)"
BUILD_TOP="$LAUNCHER_DIR"
while [[ "$BUILD_TOP" != "/" && ! -f "$BUILD_TOP/build/envsetup.sh" ]]; do
  BUILD_TOP="$(dirname -- "$BUILD_TOP")"
done
if [[ ! -f "$BUILD_TOP/build/envsetup.sh" ]]; then
  echo "error: no Android source root (build/envsetup.sh) found above $LAUNCHER_DIR" >&2
  exit 2
fi

EXPECTED_REL="packages/apps/Launcher3"
ACTUAL_REL="$(realpath --relative-to="$BUILD_TOP" "$LAUNCHER_DIR")"
if [[ "$ACTUAL_REL" != "$EXPECTED_REL" ]]; then
  echo "error: expected Launcher3 at $BUILD_TOP/$EXPECTED_REL; found $LAUNCHER_DIR" >&2
  exit 2
fi

PRODUCT="${LUNCH_TARGET:-aosp_arm64-trunk_staging-eng}"
OUT_DIR="${LAUNCHER3QUICKSTEP_ARTIFACT_DIR:-$BUILD_TOP/artifacts/Launcher3QuickStep}"
PRODUCT_OUT="${PRODUCT_OUT:-}"

# Delegate Android.bp semantics and all language/resource tools to Soong.
cd "$BUILD_TOP"
# shellcheck disable=SC1091
source build/envsetup.sh
lunch "$PRODUCT"

if [[ -z "$PRODUCT_OUT" ]]; then
  PRODUCT_OUT="$(get_build_var PRODUCT_OUT)"
fi
if [[ -z "$PRODUCT_OUT" || ! -d "$PRODUCT_OUT" ]]; then
  echo "error: Soong did not provide a valid PRODUCT_OUT: $PRODUCT_OUT" >&2
  exit 3
fi

echo "Building target: Launcher3QuickStep"
m Launcher3QuickStep

mapfile -t APK_CANDIDATES < <(find "$PRODUCT_OUT" -type f -name Launcher3QuickStep.apk -print)
if [[ "${#APK_CANDIDATES[@]}" -ne 1 ]]; then
  printf "error: expected exactly one Launcher3QuickStep.apk under %s; found %s\n" "$PRODUCT_OUT" "${#APK_CANDIDATES[@]}" >&2
  printf "%s\n" "${APK_CANDIDATES[@]}" >&2
  exit 4
fi

mkdir -p "$OUT_DIR"
install -m 0644 "${APK_CANDIDATES[0]}" "$OUT_DIR/Launcher3QuickStep.apk"
if command -v sha256sum >/dev/null 2>&1; then sha256sum "$OUT_DIR/Launcher3QuickStep.apk"; fi
printf "APK=%s\n" "$OUT_DIR/Launcher3QuickStep.apk"
