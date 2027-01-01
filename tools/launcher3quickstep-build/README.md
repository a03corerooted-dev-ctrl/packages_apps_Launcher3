# Launcher3QuickStep target build system

This toolchain specializes the Android 16 build workflow around the single Soong target `Launcher3QuickStep`. Soong remains authoritative for Android.bp parsing, mutators, variants, generated sources, resources, Kotlin/Java, DEX, packaging, and signing.

## Implemented components

1. **DependencyResolver:** merges product `module-info.json` with Soong Java and C/C++ dependency indexes and traverses the transitive graph. Unknown module references block reduced-manifest generation.
2. **Target profile:** `target-profile.json` pins the Android 16 target and expected package.
3. **SourceResolver:** maps module/source paths to projects in a flattened `repo manifest -o` and emits a candidate reduced manifest. Uncovered paths fail closed.
4. **BuildEnvironment:** initializes the selected lunch target, and the executor requests only `m Launcher3QuickStep`.
5. **BuildCache / ArtifactValidator:** fingerprints selected inputs, retains native Soong/Ninja incremental `OUT_DIR`, and checks APK structure, package metadata (when `aapt2` exists), and signature (when `apksigner` exists).

## Commands

From an initialized Android 16 tree, with this repository at `packages/apps/Launcher3`:

```bash
# Generate dependency indexes and analyze the actual target closure.
python3 packages/apps/Launcher3/tools/launcher3quickstep-build/quickstep_build.py index

# Generate a candidate filtered manifest from the full flattened manifest.
repo manifest -o /tmp/lunaris-full.xml
python3 packages/apps/Launcher3/tools/launcher3quickstep-build/quickstep_build.py sources \
  --manifest /tmp/lunaris-full.xml \
  --graph out/launcher3quickstep/dependency-graph.json

# Build only Launcher3QuickStep and validate the exported APK.
bash packages/apps/Launcher3/tools/launcher3quickstep-build/build.sh
```

The `index` command runs `m nothing` with `SOONG_COLLECT_JAVA_DEPS=true` and `SOONG_COLLECT_CC_DEPS=true`, then runs `m module-info`. This generates graph metadata without requesting the APK or a ROM image. The exact cost of Soong graph generation still depends on the source tree and product configuration.

For an explicit graph read, `analyze` accepts `--module-info`, `--java-deps`, and `--cc-deps`.

## Important engineering boundary

The current implementation is a **target-scoped Soong graph adapter**, not yet a patch to Soong's internal mutator/graph-generation pipeline. It does not claim that Soong can skip parsing unrelated Android.bp files. The reduced manifest is a candidate derived from indexed module paths, not proof of a complete checkout: Soong global scanning, namespaces, defaults, generated modules, host tools, and product configuration still require validation before using it for a clean sparse sync.

The cache metadata is not a remote cache and does not save/restore archives. It preserves the normal incremental build state in `OUT_DIR`. No successful APK build or runner-capacity result is claimed until an actual Android 16 build has been run.

## Scope

- Requested target: `Launcher3QuickStep` only.
- No ROM build, `m bacon`, `systemimage`, or separate `Launcher3` APK.
- Exported artifact: `Launcher3QuickStep.apk` plus `artifact.json`.
- Default lunch target: `aosp_arm64-trunk_staging-eng`; override with `LUNCH_TARGET`.
- Artifact directory: `$ANDROID_BUILD_TOP/artifacts/Launcher3QuickStep`; override with `LAUNCHER3QUICKSTEP_ARTIFACT_DIR`.
