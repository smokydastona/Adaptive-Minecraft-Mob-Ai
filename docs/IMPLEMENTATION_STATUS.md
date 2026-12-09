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
| P2-AGES | UNIT_TESTED | Individual genomes and bounded profile pools are persisted; both loaders exchange bounded aggregate genetic summaries when federation and learning are enabled. Actions run 48382565356 passed six genetic tests on each loader, including distinct-parent selection and new lineages. Updated Worker deployment and in-game, cross-server verification remain outstanding. |

Baseline checks: `python3 -m unittest discover -s tests -p 'test_*.py'`
(8 passed); GitHub Actions run 48139582291 built all four 1.1.230 artifacts.
Actions run 48146004306 passed 9 Python tests, four replay tests for each
loader, all four builds, and artifact metadata checks. Test XML reports are
available as an Actions artifact. Actions run 48156854968 passed the updated
Forge and Fabric builds, Java tests, replay-test verification, companion builds,
and artifact checks. In-game scenarios, benchmarks and production deployment
have not been verified. GitHub Actions is required for loader builds.
On 2026-12-09 a disposable local Wrangler emulator accepted two genetic
contributions, rejected a replay, returned an anonymous median, and retained
the aggregate across an emulator restart. This did not exercise API-key
authentication, an actual Minecraft server, or a deployed Worker.
The build workflows also require named replay, genetic and context-memory
regression tests to appear as passing results for each loader.
Fabric now reports final combat outcomes to federation, as Forge does. Both
loaders use the selected profile or entity registry ID instead of runtime Java
class names; gameplay and cross-server verification remain outstanding.

## Remaining plan

These phases are not complete merely because individual features compile or pass
unit tests. Work applies to both loaders unless explicitly noted.

1. **AI foundation:** Verify real-world convergence, checkpoint recovery and
   integrated-server restart/shutdown; complete the repository and feature audit.
   Deploy and verify federation protections against the production configuration.
2. **Genetic architecture:** Distinct-parent selection and two new lineages per
   generation help maintain diversity. Bounded mutation and crossover rates are
   configurable on both loaders. Verify genome and pool
   persistence across unloads and restarts. Current melee fitness receives zero
   damage values, so measured combat fitness is still needed.
3. **Adaptive ecosystems:** Bounded individual combat memory uses biome, time
   and nearby same-type mob context, enabled by default with a configuration
   switch. Measure the nearby-entity query and species/group behavior within
   explicit performance budgets; add diagnostics and verify gameplay parity.
4. **Genetic federation:** Support at least 1,024 eligible profiles per server
   without starvation and verify cross-server inheritance in disposable staging.
   The current first-32 export and first-128 remote retention limits do not meet
   that target. Shared API keys and self-declared server identities do not
   prevent Sybil attacks.
5. **Observability and hardening:** Measure performance budgets, verify
   lifecycle cleanup and runtime parity, improve administration diagnostics,
   and complete dependency, CI and release hardening.

The optional companion protocol, Forge/Fabric clients, documentation, and
four-artifact build integration have been implemented and built in Actions;
in-game interoperability remains unverified. The retired standalone Fabric
repository has been archived.
