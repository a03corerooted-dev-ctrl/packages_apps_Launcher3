#!/usr/bin/env python3
"""Target-scoped Launcher3QuickStep build orchestration for Android 16."""
from __future__ import annotations
import argparse, hashlib, json, os, platform, shutil, subprocess, sys, zipfile
import xml.etree.ElementTree as ET
import copy
from collections import deque
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
TOOL_DIR = Path(__file__).resolve().parent
PROFILE = TOOL_DIR / "target-profile.json"

class BuildError(RuntimeError): pass

def load_json(path: Path) -> dict[str, Any]:
    try: data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc: raise BuildError(f"cannot read {path}: {exc}") from exc
    if not isinstance(data, dict): raise BuildError(f"expected JSON object: {path}")
    return data

def save_json(path: Path, value: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(json.dumps(value, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    tmp.replace(path)

def as_list(value: Any) -> list[str]:
    if isinstance(value, str): return [value]
    if isinstance(value, list): return [str(x) for x in value if isinstance(x, (str, int))]
    return []

class DependencyResolver:
    """Merge module-info and Soong Java/CC dependency indexes before graph traversal."""
    def __init__(self, paths: list[Path]):
        self.modules: dict[str, dict[str, Any]] = {}
        for path in paths:
            if not path.is_file():
                if path == paths[0]: raise BuildError(f"required module index missing: {path}")
                continue
            data = load_json(path)
            # ccdeps serializes its module map under a top-level "modules" key;
            # Java deps and module-info are top-level module-name maps.
            if isinstance(data.get("modules"), dict):
                data = data["modules"]
            for name, raw in data.items():
                if not isinstance(raw, dict): continue
                dst = self.modules.setdefault(name, {})
                for key, value in raw.items():
                    if key in ("dependencies", "required", "host_dependencies", "target_dependencies",
                               "static_libs", "shared_libs", "system_shared_libs",
                               "runtime_dependencies", "static_dependencies", "data_dependencies",
                               "path", "srcs", "installed", "class"):
                        dst[key] = sorted(set(as_list(dst.get(key)) + as_list(value)))
                    else: dst[key] = value

    def resolve(self, target: str) -> dict[str, Any]:
        if target not in self.modules:
            raise BuildError(f"{target} absent from module indexes; generate module-info and Soong dependency indexes first")
        queue, visited, unresolved, edges = deque([target]), set(), set(), {}
        while queue:
            name = queue.popleft()
            if name in visited: continue
            visited.add(name)
            item = self.modules.get(name)
            if item is None: unresolved.add(name); continue
            dependency_fields = ("dependencies", "required", "host_dependencies",
                                 "target_dependencies", "static_libs", "shared_libs",
                                 "system_shared_libs", "runtime_dependencies",
                                 "static_dependencies", "data_dependencies")
            deps = sorted({dep for field in dependency_fields for dep in as_list(item.get(field))})
            edges[name] = deps
            for dep in deps:
                if dep not in self.modules: unresolved.add(dep)
                elif dep not in visited: queue.append(dep)
        modules, module_paths, source_paths = [], set(), set()
        for name in sorted(visited):
            item = self.modules.get(name, {})
            paths, srcs = as_list(item.get("path")), as_list(item.get("srcs"))
            module_paths.update(p.strip("/") for p in paths if p and p != ".")
            source_paths.update(p.strip("/") for p in srcs if p and not p.startswith(":"))
            modules.append({"name": name, "path": paths, "srcs": srcs,
                            "dependencies": edges.get(name, []),
                            "class": as_list(item.get("class")),
                            "installed": as_list(item.get("installed"))})
        return {"schema_version": 1, "target": target, "module_count": len(modules),
                "modules": modules, "unresolved_dependencies": sorted(unresolved),
                "module_paths": sorted(module_paths), "source_paths": sorted(source_paths)}

class SourceResolver:
    """Map graph paths to repo projects and emit a conservative flattened manifest."""
    BOOTSTRAP = {"build/make", "build/soong", "build/blueprint", "build/bazel", "build/release", "prebuilts/build-tools",
                 "prebuilts/go", "prebuilts/jdk", "prebuilts/clang/host/linux-x86",
                 "prebuilts/sdk", "prebuilts/tools", "prebuilts/python"}
    def __init__(self, manifest: Path):
        try: self.root = ET.parse(manifest).getroot()
        except (OSError, ET.ParseError) as exc: raise BuildError(f"invalid manifest {manifest}: {exc}") from exc
        self.projects = [p for p in self.root.findall("project") if p.get("path") is not None]
        if not self.projects: raise BuildError("expected flattened repo manifest with <project path=...> entries")
    @staticmethod
    def norm(path: str) -> str: return path.replace("\\", "/").strip("./")
    def projects_for_path(self, path: str):
        path, ancestors, descendants = self.norm(path), [], []
        for project in self.projects:
            base = self.norm(project.get("path", ""))
            # Prefer the deepest containing checkout when manifests contain nested projects.
            if not base or path == base or path.startswith(base + "/"):
                ancestors.append((len(base), project))
            elif base.startswith(path + "/"):
                # Bootstrap prefixes may intentionally select multiple deeper projects.
                descendants.append(project)
        if ancestors:
            return [max(ancestors, key=lambda item: item[0])[1]]
        return descendants
    def resolve(self, graph: dict[str, Any], output: Path, launcher_project: dict[str, str] | None = None) -> dict[str, Any]:
        unresolved = graph.get("unresolved_dependencies", [])
        if unresolved: raise BuildError("unresolved module references; refusing incomplete manifest: " + ", ".join(unresolved[:25]))
        paths = self.BOOTSTRAP | set(as_list(graph.get("module_paths"))) | set(as_list(graph.get("source_paths")))
        selected, uncovered = {}, []
        for path in sorted(paths):
            projects = self.projects_for_path(path)
            if not projects: uncovered.append(path)
            else:
                for project in projects: selected[project.get("name", "")] = project
        if uncovered: raise BuildError("manifest has no project for graph paths: " + ", ".join(uncovered[:25]))
        out = ET.Element(self.root.tag, self.root.attrib)
        if launcher_project:
            remotes = {remote.get("name"): remote.get("fetch") for remote in self.root.findall("remote")}
            existing_fetch = remotes.get(launcher_project["remote"])
            if existing_fetch and existing_fetch != launcher_project["fetch"]:
                raise BuildError(f"manifest remote name collision: {launcher_project['remote']}")
            if not existing_fetch:
                out.append(ET.Element("remote", {
                    "name": launcher_project["remote"],
                    "fetch": launcher_project["fetch"],
                }))
        for child in list(self.root):
            if child.tag == "project":
                if child.get("name") in selected:
                    project = copy.deepcopy(child)
                    if launcher_project and self.norm(project.get("path", "")) == launcher_project["path"]:
                        project.set("name", launcher_project["name"])
                        project.set("remote", launcher_project["remote"])
                        project.set("revision", launcher_project["revision"])
                    out.append(project)
            elif child.tag in {"remote", "default", "notice", "manifest-server", "repo-hooks", "superproject", "contactinfo"}:
                out.append(copy.deepcopy(child))
        ET.indent(out, space="  ")
        output.parent.mkdir(parents=True, exist_ok=True)
        ET.ElementTree(out).write(output, encoding="utf-8", xml_declaration=True)
        emitted_projects = sorted(project.get("name", "") for project in out.findall("project"))
        return {"schema_version": 1, "manifest": str(output), "project_count": len(emitted_projects),
                "projects": emitted_projects,
                "warning": "Candidate checkout set only. Validate Soong global scanning and generated/host dependencies before using it as a complete sync manifest."}

class BuildEnvironment:
    def __init__(self, top: Path, lunch: str):
        self.top, self.lunch = top.resolve(), lunch
        if not (self.top / "build/envsetup.sh").is_file(): raise BuildError(f"Android root missing: {self.top}")
        if not (self.top / "build/soong/soong_ui.bash").is_file(): raise BuildError("Soong entry point missing")
    def run(self, command: str, capture=False) -> str:
        script = f"set -euo pipefail; source build/envsetup.sh >/dev/null; lunch {self.lunch} >/dev/null; {command}"
        p = subprocess.run(["bash", "-c", script], cwd=self.top, text=True,
                           stdout=subprocess.PIPE if capture else None,
                           stderr=subprocess.PIPE if capture else None)
        if p.returncode: raise BuildError(f"build command failed ({p.returncode}): {(p.stderr or p.stdout or '').strip()}")
        return p.stdout.strip() if capture else ""

class BuildCache:
    """Track input identity and retain Soong's native incremental OUT_DIR."""
    def __init__(self, top: Path): self.top = top
    def key(self, profile: Path, manifest: Path | None) -> str:
        h = hashlib.sha256(profile.read_bytes() + platform.platform().encode() + sys.version.encode())
        if manifest and manifest.is_file(): h.update(manifest.read_bytes())
        for rel in ("build/soong", "build/make", "packages/apps/Launcher3"):
            p = self.top / rel
            if p.exists():
                r = subprocess.run(["git", "-C", str(p), "rev-parse", "HEAD"], text=True, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
                h.update(rel.encode() + r.stdout.strip().encode())
        return h.hexdigest()
    def update(self, key: str) -> dict[str, str]:
        state_path = self.top / "out/launcher3quickstep/cache-state.json"
        old = load_json(state_path) if state_path.is_file() else {}
        state = {"fingerprint": key, "cache_status": "input-match" if old.get("fingerprint") == key else "input-changed",
                 "cache_note": "Incrementality is provided by preserved Soong/Ninja OUT_DIR; this is not a remote cache."}
        save_json(state_path, state)
        return state

class ArtifactValidator:
    def validate(self, apk: Path, destination: Path, expected_package: str | None):
        if not apk.is_file() or apk.stat().st_size == 0: raise BuildError(f"APK missing/empty: {apk}")
        with zipfile.ZipFile(apk) as z:
            names = set(z.namelist())
            if "AndroidManifest.xml" not in names: raise BuildError("APK lacks AndroidManifest.xml")
            if not any(n.startswith("classes") and n.endswith(".dex") for n in names): raise BuildError("APK lacks DEX bytecode")
        aapt = shutil.which("aapt2") or shutil.which("aapt")
        package = None
        if aapt:
            p = subprocess.run([aapt, "dump", "badging", str(apk)], text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            if p.returncode: raise BuildError(f"aapt validation failed: {p.stderr.strip()}")
            for line in p.stdout.splitlines():
                if line.startswith("package:"): package = line.split("name='", 1)[1].split("'", 1)[0]; break
        if expected_package and package and package != expected_package: raise BuildError(f"package mismatch: {package}")
        signer = shutil.which("apksigner")
        if signer:
            p = subprocess.run([signer, "verify", "--verbose", str(apk)], text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            if p.returncode: raise BuildError(f"signature verification failed: {p.stderr.strip()}")
        destination.mkdir(parents=True, exist_ok=True)
        target = destination / "Launcher3QuickStep.apk"
        shutil.copy2(apk, target)
        return {"apk": str(target), "size_bytes": target.stat().st_size,
                "sha256": hashlib.sha256(target.read_bytes()).hexdigest(), "package": package,
                "signature": "verified" if signer else "not-checked",
                "aapt_validation": "verified" if aapt else "structural-only"}

def command_index(args, profile):
    """Install the custom Soong graph exporter and materialize the target closure."""
    top = Path(args.top).resolve() if args.top else find_top(ROOT)
    env = BuildEnvironment(top, args.lunch)
    installer = TOOL_DIR / "install_soong_extension.sh"
    install = subprocess.run(["bash", str(installer), str(top)], text=True,
                             stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if install.returncode:
        raise BuildError(f"Soong extension installation failed: {(install.stderr or install.stdout).strip()}")
    print(install.stdout.strip())
    env.run("LAUNCHER3QUICKSTEP_EXPORT_GRAPH=true m nothing")
    env.run("LAUNCHER3QUICKSTEP_EXPORT_GRAPH=true m launcher3quickstep-module-graph")
    graph_path = top / "out/soong/launcher3quickstep/module-graph.json"
    graph = load_json(graph_path)
    if graph.get("target") != profile["target"] or not graph.get("target_modules"):
        raise BuildError(f"custom Soong exporter returned an invalid target graph: {graph_path}")
    if not graph.get("modules") or not graph.get("module_paths"):
        raise BuildError("custom Soong graph is empty; refusing to generate a source manifest")
    graph["source_root"] = str(top)
    output = Path(args.output)
    save_json(output, graph)
    print(f"GRAPH={output} MODULES={graph['module_count']} SOURCE_PROJECT_PATHS={len(graph['module_paths'])}")
    return graph

def find_top(start: Path) -> Path:
    for p in (start, *start.parents):
        if (p / "build/envsetup.sh").is_file(): return p
    raise BuildError(f"no Android source root above {start}")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", default=str(PROFILE))
    sub = parser.add_subparsers(dest="command", required=True)
    i = sub.add_parser("index", help="export the custom Soong target graph without building the APK")
    i.add_argument("--top"); i.add_argument("--lunch", default=os.getenv("LUNCH_TARGET", "aosp_arm64-trunk_staging-eng")); i.add_argument("--output", default="out/launcher3quickstep/dependency-graph.json")
    a = sub.add_parser("analyze"); a.add_argument("--top"); a.add_argument("--module-info", required=True); a.add_argument("--java-deps", default="out/soong/module_bp_java_deps.json"); a.add_argument("--cc-deps", default="out/soong/module_bp_cc_deps.json"); a.add_argument("--output", default="out/launcher3quickstep/dependency-graph.json")
    s = sub.add_parser("sources"); s.add_argument("--manifest", required=True); s.add_argument("--graph", required=True); s.add_argument("--output", default="out/launcher3quickstep/quickstep-manifest.xml"); s.add_argument("--report", default="out/launcher3quickstep/source-report.json")
    b = sub.add_parser("build"); b.add_argument("--top"); b.add_argument("--lunch", default=os.getenv("LUNCH_TARGET", "aosp_arm64-trunk_staging-eng")); b.add_argument("--manifest"); b.add_argument("--product-out"); b.add_argument("--artifact-dir", default="artifacts/Launcher3QuickStep")
    args = parser.parse_args()
    try:
        profile_path = Path(args.profile).resolve(); profile = load_json(profile_path)
        if profile.get("target") != "Launcher3QuickStep": raise BuildError("profile target must be Launcher3QuickStep")
        if args.command == "index":
            command_index(args, profile)
        elif args.command == "analyze":
            top = Path(args.top).resolve() if args.top else find_top(ROOT)
            module_info = Path(args.module_info)
            if not module_info.is_absolute(): module_info = top / module_info
            graph = DependencyResolver([module_info, top / args.java_deps, top / args.cc_deps]).resolve(profile["target"])
            graph["source_root"] = str(top); save_json(Path(args.output), graph)
            print(f"GRAPH={args.output} MODULES={graph['module_count']} UNRESOLVED={len(graph['unresolved_dependencies'])}")
        elif args.command == "sources":
            result = SourceResolver(Path(args.manifest)).resolve(
                load_json(Path(args.graph)), Path(args.output), profile.get("launcher_project")
            )
            save_json(Path(args.report), result); print(json.dumps(result, indent=2))
        else:
            top = Path(args.top).resolve() if args.top else find_top(ROOT)
            env = BuildEnvironment(top, args.lunch)
            manifest = Path(args.manifest).resolve() if args.manifest else None
            cache = BuildCache(top).update(BuildCache(top).key(profile_path, manifest))
            print("BUILD_CACHE=" + cache["cache_status"])
            env.run('m -j"$(nproc)" Launcher3QuickStep')
            product_out = args.product_out or env.run("get_build_var PRODUCT_OUT", capture=True)
            candidates = list(Path(product_out).rglob("Launcher3QuickStep.apk"))
            if len(candidates) != 1: raise BuildError(f"expected one APK in {product_out}; found {len(candidates)}")
            result = ArtifactValidator().validate(candidates[0], Path(args.artifact_dir), profile.get("expected_package"))
            save_json(Path(args.artifact_dir) / "artifact.json", result); print(json.dumps(result, indent=2))
        return 0
    except BuildError as exc:
        print(f"error: {exc}", file=sys.stderr); return 2

if __name__ == "__main__": raise SystemExit(main())
