import tempfile
import unittest
from pathlib import Path

from tools.check_replay_test_results import EXPECTED_BY_CLASS, verify


class ReplayReportTests(unittest.TestCase):
    def test_requires_executed_passing_tests(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "TEST-replay.xml"
            cases = "".join(
                f'<testcase classname="{classname}" name="{name}()"/>'
                for classname, names in EXPECTED_BY_CLASS.items()
                for name in names
            )
            path.write_text(f"<testsuite>{cases}</testsuite>")
            verify(directory)
            path.write_text("<testsuite></testsuite>")
            with self.assertRaises(ValueError):
                verify(directory)
            path.write_text(f'<testsuite>{cases}<testcase classname="com.minecraft.gancity.ml.ContextualCombatMemoryTest" name="failed"><skipped/></testcase></testsuite>')
            with self.assertRaises(ValueError):
                verify(directory)
            path.unlink()
            with self.assertRaises(ValueError):
                verify(directory)
