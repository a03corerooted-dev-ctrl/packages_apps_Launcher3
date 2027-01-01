# Launcher3QuickStep target build system

This toolchain specializes the Android 16 build workflow around the single Soong target `Launcher3QuickStep`. It keeps Soong authoritative for Android.bp parsing, mutators, variants, generated sources, resource processing, Kotlin/Java compilation, DEX, packaging, and platform signing. It does not attempt to replace those tools.

## Implemented components

1. **DependencyResolver** merges the product `module-info.json` with Soong's `module_bp_java_deps.json` and `module_bp_cc_deps.json`, then traverses the transitive module graph. Unknown dependencies are reported and block manifest generation.
2. **Target profile** in `target-profile.json` pins the Android 16 target name and expected APK package.
3. **SourceResolver** maps graph module/source paths to projects in a flattened `repo manifest -o` file and emits a candidate reduced manifest. It refuses uncovered paths and unresolved module references.
4. **BuildEnvironment** initializes the Android build environment and requests only `m Launcher3QuickStep`. The target-scoped frontend does not bypass Soong's global configuration or dependency semantics.
5. **BuildCache / ArtifactValidator** fingerprint inputs while retaining Soong/Ninja's native incremental `OUT_DIR`; validate APK structure, package metadata when `aapt2` is available, and signature when `apksigner` is available.

## Commands

From an initialized Android 16 source tree, with this repository at `packages/apps/Launcher3`:

```bash
# 1. Generate Soong/Make dependency indexes using the normal Android build environment.
source build/envsetup.sh
lunch aosp_arm64-trunk_staging-eng
m module-info
m module_bp_java_deps module_bp_cc_deps

# 2. Analyze the actual target closure.
python3 packages/apps/Launcher3/tools/launcher3quickstep-build/quickstep_build.py analyze

# 3. Generate a candidate filtered manifest from a flattened full manifest.
repo manifest -o /tmp/lunaris-full.xml
python3 packages/apps/Launcher3/tools/launcher3quickstep-build/quickstep_build.py sources \
  --manifest /tmp/lunaris-full.xml \
  --graph out/launcher3quickstep/dependency-graph.json

# 4. Build and validate the APK.
bash packages/apps/Launcher3/tools/launcher3quickstep-build/build.sh
```

The analyzer accepts explicit paths with `--module-info`, `--java-deps`, and `--cc-deps`. Product output location differs by lunch target; pass the matching `--module-info` path when the default generic product path does not exist.

## Important engineering boundary

The current implementation is a **target-scoped Soong graph adapter**, not yet a patch to Soong's internal mutator/graph-generation pipeline. It does not claim that Soong can skip parsing unrelated Android.bp files. The reduced manifest is a candidate derived from indexed module paths, not proof of a complete checkout: Soong's global scanning, namespaces, defaults, generated modules, host tools, and product configuration must still be validated on the target branch before using it for a clean sync.

The cache metadata is not a remote cache and does not save/restores large archives. It preserves the normal incremental build state in `OUT_DIR`. No successful APK build or runner-capacity result is claimed until an actual Android 16 build has been run.

## Scope

- Requested build target: `Launcher3QuickStep` only.
- No ROM build, `m bacon`, `systemimage`, or separate `Launcher3` APK.
- Exported artifact: `Launcher3QuickStep.apk` plus `artifact.json`.
- Default lunch target: `aosp_arm64-trunk_staging-eng`; override with `LUNCH_TARGET`.
- Default artifact directory: `$ANDROID_BUILD_TOP/artifacts/Launcher3QuickStep`; override with `LAUNCHER3QUICKSTEP_ARTIFACT_DIR`.
