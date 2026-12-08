import contextlib
import json
import os
import tempfile
import unittest
import zipfile
from pathlib import Path

from tools.check_companion_artifacts import check


class CompanionArtifactTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.original = Path.cwd()
        os.chdir(self.tmp.name)
        self.add_jar("build/libs/Adaptive-Mob-Ai-1.2.3.jar", {
            "META-INF/MANIFEST.MF": "Implementation-Version: 1.2.3\n",
        })
        self.add_jar("fabric/build/libs/main.jar", {
            "fabric.mod.json": json.dumps({"version": "1.2.3"}),
        })
        self.add_jar("companion/forge/build/libs/companion.jar", {
            "META-INF/MANIFEST.MF": "Implementation-Version: 1.2.3\n",
            "META-INF/mods.toml": '[[mods]]\nmodId="adaptivemobai_companion"\ndisplayTest="IGNORE_ALL_VERSION"\n',
        })
        self.fabric_metadata = {
            "id": "adaptivemobai_companion", "version": "1.2.3",
            "environment": "client", "depends": {"fabric-api": "*"},
        }
        self.write_fabric()

    def tearDown(self):
        os.chdir(self.original)
        self.tmp.cleanup()

    def add_jar(self, name, files):
        path = Path(name)
        path.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(path, "w") as archive:
            for entry, content in files.items():
                archive.writestr(entry, content)

    def write_fabric(self):
        self.add_jar("companion/fabric/build/libs/companion.jar", {
            "fabric.mod.json": json.dumps(self.fabric_metadata),
        })

    def test_matching_independent_companions(self):
        with contextlib.redirect_stdout(None):
            check("1.2.3")

    def test_mismatched_version_is_rejected(self):
        self.fabric_metadata["version"] = "1.2.4"
        self.write_fabric()
        with self.assertRaises(AssertionError):
            check("1.2.3")

    def test_required_main_mod_is_rejected(self):
        self.fabric_metadata["depends"]["adaptivemobai"] = "*"
        self.write_fabric()
        with self.assertRaises(AssertionError):
            check("1.2.3")


if __name__ == "__main__":
    unittest.main()
