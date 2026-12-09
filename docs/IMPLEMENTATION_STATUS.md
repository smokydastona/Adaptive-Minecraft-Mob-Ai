# Reliability implementation status

The machine-readable companion is `IMPLEMENTATION_STATUS.json`. Each task has
an ID, priority, affected files, evidence, status and separate loader/runtime
fields. Status values are `NOT_STARTED`, `INVESTIGATING`, `IMPLEMENTED`,
`UNIT_TESTED`, `INTEGRATION_TESTED`, `RUNTIME_VERIFIED`, `BLOCKED`, and
`DEFERRED`. This is a preliminary register, not a claim that the full directive
or repository audit is complete.

| ID | Status | Evidence / remaining work |
|---|---|---|
| P0-AUDIT | INVESTIGATING | Preliminary inventory in `docs/audit/`; complete file and feature audit remains. |
| P0-REPLAY | UNIT_TESTED | Prioritized sampling, immutable snapshots, and restore are covered by shared tests; Actions run 48156854968 passed both loader suites. Runtime/performance tests remain. |
| P0-LIFECYCLE | IMPLEMENTED | Autosave leaves training active; server-stop handlers now reset loader instances for integrated-server restarts. Actions run 48156854968 built both loaders; restart/shutdown runtime tests remain. |
| P0-MODEL | UNIT_TESTED | Shared Double DQN applies Adam updates with Double-DQN targets and locked inference; DJL-prefix checkpoints, replay persistence, backup recovery, and behavioral tests passed both loader suites in Actions run 48156854968. Runtime convergence remains. |
| P0-FEDERATION | UNIT_TESTED | Worker tests cover upload bounds, legacy compatibility, replay rejection, API-key authentication, rate limiting, namespaced aggregation and quality-adjusted confidence. Shared Forge/Fabric clients persist server identities and send replay IDs. Production deployment and in-game runtime remain unverified. |
| P1-PARITY-PERFORMANCE-CI | NOT_STARTED | Behavioral parity, entity performance, persistence, release and dependency hardening remain. |
| P2-AGES | UNIT_TESTED | Individual mob genomes and parent lineage are stored in entity NBT; bounded breeding pools keyed by normalized tactic profile and generation progress are stored in world SavedData. Genome action weights can influence ML and rule-based choices. Actions run 48361380782 passed both loader builds and the genetic tests; in-game runtime remains unverified and federated genetic inheritance is not implemented. |

Baseline checks: `python3 -m unittest discover -s tests -p 'test_*.py'`
(8 passed); GitHub Actions run 48139582291 built all four 1.1.230 artifacts.
Actions run 48146004306 passed 9 Python tests, four replay tests for each
loader, all four builds, and artifact metadata checks. Test XML reports are
available as an Actions artifact. Actions run 48156854968 passed the updated
Forge and Fabric builds, Java tests, replay-test verification, companion builds,
and artifact checks. In-game scenarios, benchmarks and production deployment
have not been verified. GitHub Actions is required for loader builds.
