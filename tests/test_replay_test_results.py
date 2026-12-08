import tempfile
import unittest
from pathlib import Path

from tools.check_replay_test_results import EXPECTED, verify


class ReplayReportTests(unittest.TestCase):
    def test_requires_executed_passing_tests(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "TEST-replay.xml"
            cases = "".join(
                f'<testcase classname="com.minecraft.gancity.core.ReplayMemoryTest" name="{name}()"/>'
                for name in EXPECTED
            )
            path.write_text(f"<testsuite>{cases}</testsuite>")
            verify(directory)
            path.write_text(f'<testsuite>{cases}<testcase classname="com.minecraft.gancity.core.ReplayMemoryTest" name="failed"><skipped/></testcase></testsuite>')
            with self.assertRaises(ValueError):
                verify(directory)
            path.unlink()
            with self.assertRaises(ValueError):
                verify(directory)
