import importlib.util
import json
import tempfile
import unittest
import zipfile
from unittest.mock import patch
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "quickstep_build.py"
SPEC = importlib.util.spec_from_file_location("quickstep_build", SCRIPT)
BUILD = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(BUILD)


class DependencyResolverTest(unittest.TestCase):
    def test_merges_indexes_and_resolves_transitive_closure(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "module-info.json").write_text(json.dumps({
                "Launcher3QuickStep": {"dependencies": ["QuickstepLib"], "path": ["packages/apps/Launcher3"]},
                "QuickstepLib": {"dependencies": ["TensorFlowJNI"], "path": ["packages/apps/Launcher3"]},
            }))
            (root / "java.json").write_text(json.dumps({
                "QuickstepLib": {"dependencies": ["RoomRuntime"], "srcs": ["packages/apps/Launcher3/quickstep/A.java"]},
                "RoomRuntime": {"path": ["prebuilts/sdk/current/androidx/m2repository/androidx/room"]},
            }))
            (root / "cc.json").write_text(json.dumps({
                "modules": {"TensorFlowJNI": {"path": ["external/tensorflow"], "srcs": ["external/tensorflow/jni.cc"]}}
            }))
            graph = BUILD.DependencyResolver([root / "module-info.json", root / "java.json", root / "cc.json"]).resolve("Launcher3QuickStep")
            self.assertEqual(graph["module_count"], 4)
            self.assertEqual(graph["unresolved_dependencies"], [])
            self.assertIn("external/tensorflow", graph["module_paths"])

    def test_unknown_dependency_is_not_silently_dropped(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "module-info.json").write_text(json.dumps({
                "Launcher3QuickStep": {"dependencies": ["missing-module"]}
            }))
            graph = BUILD.DependencyResolver([root / "module-info.json", root / "none-java.json", root / "none-cc.json"]).resolve("Launcher3QuickStep")
            self.assertEqual(graph["unresolved_dependencies"], ["missing-module"])


class SourceResolverTest(unittest.TestCase):
    def test_emits_only_projects_covering_graph_and_bootstrap_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = root / "manifest.xml"
            manifest.write_text("""<manifest>
              <remote name="origin" fetch="https://example.invalid"/>
              <default remote="origin" revision="refs/heads/main"/>
              <project name="platform/build" path="build"/>
              <project name="platform/soong" path="build/soong"/>
              <project name="platform/prebuilts" path="prebuilts"/>
              <project name="device/launcher" path="packages/apps/Launcher3"/>
              <project name="unused/repo" path="unused"/>
            </manifest>""")
            graph = {"unresolved_dependencies": [], "module_paths": ["packages/apps/Launcher3"],
                     "source_paths": ["packages/apps/Launcher3/quickstep/src/A.java"]}
            result = BUILD.SourceResolver(manifest).resolve(graph, root / "minimal.xml")
            emitted = (root / "minimal.xml").read_text()
            self.assertNotIn("unused/repo", emitted)
            self.assertIn("device/launcher", emitted)
            self.assertGreater(result["project_count"], 1)

    def test_rewrites_launcher_project_to_the_build_fork(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = root / "manifest.xml"
            manifest.write_text("""<manifest>
              <remote name="origin" fetch="https://example.invalid"/>
              <default remote="origin" revision="refs/heads/16.2"/>
              <project name="upstream/Launcher3" path="packages/apps/Launcher3"/>
              <project name="platform/build" path="build"/>
              <project name="platform/prebuilts" path="prebuilts"/>
            </manifest>""")
            graph = {"unresolved_dependencies": [], "module_paths": ["packages/apps/Launcher3"],
                     "source_paths": []}
            fork = {"path": "packages/apps/Launcher3", "name": "packages_apps_Launcher3",
                    "remote": "quickstep-fork", "fetch": "https://github.com/a03corerooted-dev-ctrl",
                    "revision": "refs/heads/16.2-transition-coordination"}
            output = root / "quickstep.xml"
            BUILD.SourceResolver(manifest).resolve(graph, output, fork)
            emitted = output.read_text()
            self.assertIn('name="packages_apps_Launcher3"', emitted)
            self.assertIn('remote="quickstep-fork"', emitted)
            self.assertIn('refs/heads/16.2-transition-coordination', emitted)
            self.assertNotIn('name="upstream/Launcher3"', emitted)

    def test_refuses_unresolved_graph(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = root / "manifest.xml"
            manifest.write_text('<manifest><project name="p" path="packages/apps/Launcher3"/></manifest>')
            with self.assertRaises(BUILD.BuildError):
                BUILD.SourceResolver(manifest).resolve({"unresolved_dependencies": ["unknown"]}, root / "out.xml")


class ArtifactValidatorTest(unittest.TestCase):
    def test_checks_apk_structure_and_exports_hash(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            apk = root / "input.apk"
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("AndroidManifest.xml", b"manifest")
                archive.writestr("classes.dex", b"dex")
            with patch.object(BUILD.shutil, "which", return_value=None):
                result = BUILD.ArtifactValidator().validate(apk, root / "artifacts", None)
            self.assertEqual(Path(result["apk"]).name, "Launcher3QuickStep.apk")
            self.assertEqual(len(result["sha256"]), 64)


if __name__ == "__main__":
    unittest.main()
