#!/usr/bin/env python3
"""Require shared replay and genetic regression tests to run for both loaders."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

EXPECTED = {
    "samplesExactlyWithoutDuplicatesAtBoundarySizes",
    "seededSamplingIsRepeatableAndIncludesAllPositions",
    "sampledExperiencesSurviveEvictionAndArrayMutation",
    "concurrentInsertionAndSamplingRemainBounded",
}
EXPECTED_GENETIC = {
    "genomeSerializationPreservesIdentityTraitsAndLineage",
    "persistedSpeciesPoolRemainsBoundedAndContinuesItsLineage",
    "generationAdvancesAfterCombatThresholdAndInvalidStoredGenomeIsRejected",
    "breedingUsesDistinctParentsAndIntroducesNewLineages",
    "configuredRatesControlBreedingAndRejectInvalidValues",
    "federatedSummaryIsAnonymousValidatedAndInfluencesOffspring",
    "rejectsInvalidProfileBeyondRetentionLimit",
}
EXPECTED_BY_CLASS = {
    "com.minecraft.gancity.core.ReplayMemoryTest": EXPECTED,
    "com.minecraft.gancity.ml.GeneticBehaviorEvolutionTest": EXPECTED_GENETIC,
    "com.minecraft.gancity.ml.ContextualCombatMemoryTest": {
        "learnsOnlyMatchingContextAndValidActions",
        "persistenceAndEvictionKeepMemoryBounded",
        "invalidObservationsAndStoredScoresAreIgnored",
    },
}


def verify(directory):
    results = list(Path(directory).glob("TEST-*.xml"))
    seen = {classname: set() for classname in EXPECTED_BY_CLASS}
    for path in results:
        suite = ET.parse(path).getroot()
        for case in suite.findall("testcase"):
            classname = case.get("classname")
            if classname not in EXPECTED_BY_CLASS:
                continue
            name = case.get("name", "").split("(", 1)[0]
            if case.find("failure") is not None or case.find("error") is not None or case.find("skipped") is not None:
                raise ValueError(f"{directory}: {classname}.{name} did not pass")
            seen[classname].add(name)
    for classname, expected in EXPECTED_BY_CLASS.items():
        missing = expected - seen[classname]
        if missing:
            raise ValueError(f"{directory}: missing {classname} tests: {sorted(missing)}")
        print(f"{directory}: {len(expected)} {classname} tests passed")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: check_replay_test_results.py FORGE_RESULTS FABRIC_RESULTS")
    for directory in sys.argv[1:]:
        verify(directory)
