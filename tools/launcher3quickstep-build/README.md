# Launcher3QuickStep build driver

This is the first minimal, target-specific build driver for the Launcher3 Quickstep APK. It is intentionally a thin orchestrator around Android's Soong/Make build system; it does not reimplement Java, Kotlin, AAPT2, D8/R8, resource linking, signing, or Android.bp dependency resolution.

## Scope

- Builds exactly the Soong module `Launcher3QuickStep`.
- Does not invoke a ROM product build, `m bacon`, `systemimage`, or the separate `Launcher3` APK target.
- Leaves platform dependency resolution to Soong, including generated ProtoLog sources, Room/Dagger compiler plugins, JNI packaging, manifests, resources, dexing, optimization, and platform signing.
- Copies the resulting APK to a stable artifact directory and prints SHA-256.

## Requirements

1. An initialized Android 16 / LunarisOS 16.2 source tree.
2. This fork checked out at `packages/apps/Launcher3`.
3. The Android build environment and all modules required by Soong available in that tree.
4. A supported Linux host with the Android build prerequisites installed.

The current default lunch target is `aosp_arm64-trunk_staging-eng`. Override it with `LUNCH_TARGET` when using another compatible Android 16 product configuration.

## Usage

From the root of the Launcher3 checkout:

```bash
bash tools/launcher3quickstep-build/build.sh
```

Optional settings:

- `LUNCH_TARGET`: lunch target (default: `aosp_arm64-trunk_staging-eng`).
- `LAUNCHER3QUICKSTEP_ARTIFACT_DIR`: output directory (default: `$ANDROID_BUILD_TOP/artifacts/Launcher3QuickStep`).

The only requested build target is `m Launcher3QuickStep`.

## Important limitations

This first version requires an already initialized Android source tree. It does not yet perform a sparse `repo sync`, generate a minimal manifest, or claim that a reduced repository set is sufficient. Those features depend on the verified transitive Soong module graph and must not be guessed.

The APK is the sole exported artifact. The build graph may also generate required platform-side files, such as the Quickstep ProtoLog viewer config; those are not embedded in the APK and may be needed by a ROM integration.

No successful build is claimed until this driver has been run in a complete, compatible Android build environment.
