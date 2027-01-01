#!/usr/bin/env python3
"""Create a conservative repo local manifest for the Launcher3QuickStep CI build.

The seed is intentionally explicit: it removes unrelated ROM/device/vendor projects
before sync, while retaining all projects in the manifest's default group. It is a
bootstrap set, not a claim that the transitive Soong closure has already been proven.
"""
from __future__ import annotations

import argparse
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

# Target/build infrastructure and the dependency families identified by the
# Launcher3QuickStep Android 16 module investigation.
SEED_PATHS = {
    "art", "bionic", "libcore", "libnativehelper",
    "build/make", "build/blueprint", "build/pesto", "build/release", "build/soong",
    "device/generic/arm64", "device/generic/common", "device/generic/trusty",
    "external/abseil-cpp", "external/auto", "external/boringssl",
    "external/conscrypt", "external/dagger2", "external/guava", "external/icu",
    "external/junit", "external/kotlinc", "external/kotlinx.coroutines",
    "external/okhttp", "external/protobuf", "external/sqlite",
    "external/tensorflow", "external/zlib",
    "frameworks/av", "frameworks/base", "frameworks/hardware/interfaces",
    "frameworks/libs/modules-utils", "frameworks/libs/systemui",
    "frameworks/native", "frameworks/proto_logging",
    "hardware/interfaces", "hardware/libhardware",
    "packages/apps/Launcher3", "packages/apps/Settings",
    "packages/modules/common", "packages/modules/IntentResolver",
    "prebuilts/build-tools", "prebuilts/clang/host/linux-x86",
    "prebuilts/go/linux-x86", "prebuilts/jdk/jdk21", "prebuilts/ndk",
    "prebuilts/rust", "prebuilts/runtime", "prebuilts/sdk", "prebuilts/tools",
    "system/apex", "system/core", "system/libfmq", "system/libziparchive",
    "system/logging", "system/media", "system/sepolicy",
}

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path,
                        help="flattened manifest produced by repo manifest -o")
    parser.add_argument("--output", required=True, type=Path,
                        help="destination local manifest XML")
    parser.add_argument("--report", type=Path,
                        help="optional JSON report")
    args = parser.parse_args()

    try:
        root = ET.parse(args.manifest).getroot()
    except (OSError, ET.ParseError) as exc:
        print(f"error: cannot parse flattened manifest: {exc}", file=sys.stderr)
        return 2

    projects = [p for p in root.findall("project") if p.get("path")]
    by_path = {p.get("path"): p for p in projects}
    missing = sorted(SEED_PATHS - set(by_path))
    if missing:
        print("error: required seed projects absent from Lunaris manifest: " +
              ", ".join(missing), file=sys.stderr)
        return 2

    # Preserve all projects explicitly marked as default in the flattened
    # manifest. This retains manifest bootstrap projects without importing
    # the hundreds of pdk-only and device-specific projects.
    selected = set(SEED_PATHS)
    for project in projects:
        groups = set((project.get("groups") or "default").split(","))
        if "default" in groups:
            selected.add(project.get("path"))

    if "packages/apps/Launcher3" not in selected:
        print("error: Launcher3 fork project was not retained", file=sys.stderr)
        return 2

    out = ET.Element("manifest")
    for path in sorted(set(by_path) - selected):
        ET.SubElement(out, "remove-project", {"path": path, "optional": "true"})
    ET.indent(out, space="  ")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(out).write(args.output, encoding="utf-8", xml_declaration=True)

    report = {
        "schema_version": 1,
        "source_project_count": len(projects),
        "selected_project_count": len(selected),
        "removed_project_count": len(projects) - len(selected),
        "selected_paths": sorted(selected),
        "seed_paths": sorted(SEED_PATHS),
        "warning": (
            "Conservative bootstrap manifest only. It is not a proven Soong "
            "transitive closure; missing module/project errors must be resolved "
            "by adding the exact owning project and rerunning the build."
        ),
    }
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: report[k] for k in (
        "source_project_count", "selected_project_count", "removed_project_count"
    )}, indent=2))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
