import importlib.util
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import patch

SCRIPT = Path(__file__).resolve().parents[1] / "prepare_sparse_manifest.py"
SPEC = importlib.util.spec_from_file_location("prepare_sparse_manifest", SCRIPT)
SPARSE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SPARSE)


class SparseManifestTest(unittest.TestCase):
    def _manifest(self, root: Path) -> Path:
        manifest = root / "full.xml"
        xml = ET.Element("manifest")
        for path in sorted(SPARSE.SEED_PATHS):
            ET.SubElement(xml, "project", {"name": "seed/" + path.replace("/", "_"), "path": path})
        for path in sorted(SPARSE.LUNARIS_PROJECT_PATHS):
            ET.SubElement(xml, "project", {
                "name": "lunaris/" + path.replace("/", "_"), "path": path, "groups": "default"
            })
        ET.SubElement(xml, "project", {
            "name": "unrelated/default", "path": "packages/apps/Unused", "groups": "default"
        })
        ET.SubElement(xml, "project", {
            "name": "unused/project", "path": "device/unused", "groups": "pdk"
        })
        ET.ElementTree(xml).write(manifest, encoding="utf-8", xml_declaration=True)
        return manifest

    def test_keeps_seed_and_default_projects_and_removes_unrelated_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = self._manifest(root)
            output = root / "local_manifests" / "sparse.xml"
            with patch("sys.argv", ["prepare_sparse_manifest.py", "--manifest", str(manifest),
                                    "--output", str(output)]):
                self.assertEqual(SPARSE.main(), 0)
            emitted = ET.parse(output).getroot()
            removed = {node.get("path") for node in emitted.findall("remove-project")}
            self.assertIn("device/unused", removed)
            self.assertNotIn("packages/apps/Launcher3", removed)
            self.assertNotIn("axion-sdk", removed)
            self.assertIn("packages/apps/Unused", removed)

    def test_fails_closed_when_required_project_is_missing(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = root / "incomplete.xml"
            manifest.write_text('<manifest><project name="launcher" path="packages/apps/Launcher3"/></manifest>')
            output = root / "sparse.xml"
            with patch("sys.argv", ["prepare_sparse_manifest.py", "--manifest", str(manifest),
                                    "--output", str(output)]):
                self.assertEqual(SPARSE.main(), 2)
            self.assertFalse(output.exists())


if __name__ == "__main__":
    unittest.main()
