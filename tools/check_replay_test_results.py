#!/usr/bin/env python3
"""Require the shared replay regression tests to run for both loaders."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

EXPECTED = {
    "samplesExactlyWithoutDuplicatesAtBoundarySizes",
    "seededSamplingIsRepeatableAndIncludesAllPositions",
    "sampledExperiencesSurviveEvictionAndArrayMutation",
    "concurrentInsertionAndSamplingRemainBounded",
}


def verify(directory):
    results = list(Path(directory).glob("TEST-*.xml"))
    seen = set()
    for path in results:
        suite = ET.parse(path).getroot()
        for case in suite.findall("testcase"):
            if case.get("classname") != "com.minecraft.gancity.core.ReplayMemoryTest":
                continue
            name = case.get("name", "").split("(", 1)[0]
            if case.find("failure") is not None or case.find("error") is not None or case.find("skipped") is not None:
                raise ValueError(f"{directory}: replay test {name} did not pass")
            seen.add(name)
    missing = EXPECTED - seen
    if missing:
        raise ValueError(f"{directory}: missing replay tests: {sorted(missing)}")
    print(f"{directory}: {len(EXPECTED)} replay tests passed")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: check_replay_test_results.py FORGE_RESULTS FABRIC_RESULTS")
    for directory in sys.argv[1:]:
        verify(directory)
