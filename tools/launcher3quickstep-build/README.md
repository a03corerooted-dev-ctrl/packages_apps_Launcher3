# Launcher3QuickStep target build system

This toolchain specializes the Android 16 build workflow around the single Soong target `Launcher3QuickStep`. Soong remains authoritative for Android.bp parsing, mutators, variants, generated sources, resources, Kotlin/Java, DEX, packaging, and signing.

## Implemented components

1. **Custom Soong graph exporter:** an opt-in Soong singleton is installed into `build/soong/android`. It walks the resolved `Launcher3QuickStep` module variants and their direct dependencies, then exports the exact transitive graph.
2. **Target profile:** `target-profile.json` pins the Android 16 target and expected package.
3. **SourceResolver:** maps every module directory in the Soong graph to projects in a flattened `repo manifest -o`, replaces the Launcher3 project with this fork and its working branch, and emits a candidate reduced manifest. Uncovered paths fail closed.
4. **BuildEnvironment / executor:** configures the selected lunch target and requests only `m Launcher3QuickStep`; it never asks for a ROM image.
5. **BuildCache / ArtifactValidator:** fingerprints selected inputs, retains native Soong/Ninja incremental `OUT_DIR`, and checks APK structure, package metadata (when `aapt2` exists), and signature (when `apksigner` exists).

## Commands

From an initialized Android 16 tree, with this repository at `packages/apps/Launcher3`:

```bash
# Export the resolved Soong target graph.
python3 packages/apps/Launcher3/tools/launcher3quickstep-build/quickstep_build.py index

# Generate a candidate filtered manifest from the full flattened manifest.
repo manifest -o /tmp/lunaris-full.xml
python3 packages/apps/Launcher3/tools/launcher3quickstep-build/quickstep_build.py sources \
  --manifest /tmp/lunaris-full.xml \
  --graph out/launcher3quickstep/dependency-graph.json

# Build only Launcher3QuickStep and validate the exported APK.
bash packages/apps/Launcher3/tools/launcher3quickstep-build/build.sh
```

The `index` command safely installs the opt-in Go singleton from `soong/quickstep_graph_singleton.go` into the local `build/soong/android` package and registers it in Soong's explicit Go source list. It then runs `m nothing` and the `launcher3quickstep-module-graph` phony target with `LAUNCHER3QUICKSTEP_EXPORT_GRAPH=true`. The exporter uses Soong's resolved module variants and dependency edges; it does not parse Android.bp files itself or invent dependency names. The output is `out/soong/launcher3quickstep/module-graph.json`.

For an explicit graph read, `analyze` accepts `--module-info`, `--java-deps`, and `--cc-deps`.

## CI source selection

The GitHub Actions APK workflow does not sync the full Lunaris manifest. Before sync,
`prepare_sparse_manifest.py` keeps the target build/toolchain seed and the specific
Lunaris providers (`axion-sdk`, `lineage-sdk`, and the relevant vendor library
repositories), then removes unrelated projects from the active local manifest.
The selected project list is attached to the build artifact as `manifest-report.json`.

This is a deliberately conservative bootstrap set, not a proven complete Soong
dependency closure. If Soong reports a missing module or project, add the exact
owning repository to the seed and rerun; do not restore the full ROM manifest.

## Important engineering boundary

The custom Soong extension adds a graph-export singleton; it does **not** prune Soong's global Android.bp parsing, mutators, or module variants. That pruning is deliberately not attempted until the exporter has been compiled and its closure compared against normal Ninja target dependencies. The reduced manifest is a candidate derived from the resolved module directories, not proof of a complete checkout: Soong global scanning, namespaces, defaults, generated modules, host tools, and product configuration still require validation before using it for a clean sparse sync. The installer modifies the local Soong checkout's `build/soong/Android.bp` and adds one Go source file; it refuses to overwrite a conflicting source file.

The cache metadata is not a remote cache and does not save/restore archives. It preserves the normal incremental build state in `OUT_DIR`. The Go singleton has not yet been compiled or exercised against the live LunarisOS 16.2 source tree, and no APK build or runner-capacity result is claimed until that integration run succeeds.

## Scope

- Requested target: `Launcher3QuickStep` only.
- No ROM build, `m bacon`, `systemimage`, or separate `Launcher3` APK.
- Exported artifact: `Launcher3QuickStep.apk` plus `artifact.json`.
- Default lunch target: `aosp_arm64-trunk_staging-eng`; override with `LUNCH_TARGET`.
- Artifact directory: `$ANDROID_BUILD_TOP/artifacts/Launcher3QuickStep`; override with `LAUNCHER3QUICKSTEP_ARTIFACT_DIR`.
