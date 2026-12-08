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
| P0-REPLAY | IMPLEMENTED | Shared bounded sampling and ownership tests added; Actions execution pending. |
| P0-LIFECYCLE | IMPLEMENTED | Autosave no longer terminates training; restart and shutdown runtime tests remain. |
| P0-MODEL | INVESTIGATING | Batch training computes errors but no weight update; concurrency and recovery remain unverified. |
| P0-FEDERATION | INVESTIGATING | Upload validation, abuse controls and production configuration need review. |
| P1-PARITY-PERFORMANCE-CI | NOT_STARTED | Behavioral parity, entity performance, persistence, release and dependency hardening remain. |

Baseline checks: `python3 -m unittest discover -s tests -p 'test_*.py'`
(8 passed); GitHub Actions run 48139582291 built all four 1.1.230 artifacts.
No new Java tests, in-game scenarios, benchmarks or production deployment have
yet been verified. GitHub Actions is required for loader builds.
