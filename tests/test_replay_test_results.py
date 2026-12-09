import tempfile
import unittest
from pathlib import Path

from tools.check_replay_test_results import EXPECTED, EXPECTED_GENETIC, verify


class ReplayReportTests(unittest.TestCase):
    def test_requires_executed_passing_tests(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "TEST-replay.xml"
            cases = "".join(
                f'<testcase classname="com.minecraft.gancity.core.ReplayMemoryTest" name="{name}()"/>'
                for name in EXPECTED
            )
            genetic = "".join(
                f'<testcase classname="com.minecraft.gancity.ml.GeneticBehaviorEvolutionTest" name="{name}()"/>'
                for name in EXPECTED_GENETIC
            )
            path.write_text(f"<testsuite>{cases}{genetic}</testsuite>")
            verify(directory)
            path.write_text(f"<testsuite>{cases}</testsuite>")
            with self.assertRaises(ValueError):
                verify(directory)
            path.write_text(f'<testsuite>{cases}{genetic}<testcase classname="com.minecraft.gancity.ml.GeneticBehaviorEvolutionTest" name="failed"><skipped/></testcase></testsuite>')
            with self.assertRaises(ValueError):
                verify(directory)
            path.unlink()
            with self.assertRaises(ValueError):
                verify(directory)
