# Initial reliability audit

Baseline: `c2200ae`, Minecraft 1.20.1, Java 17. This is a preliminary
inventory, not a complete audit of every tracked file or a security assessment.
The repository contains 1,059 tracked files, including 698 tracked files under
`cloudflare-worker/node_modules/`; those third-party files have not been audited.
No live Minecraft server, companion client, or production worker was exercised.

## Architecture and inventory

Forge lives under `src/`, Fabric under `fabric/`, with independent ForgeGradle
and Loom builds. `companion/` contains independent client addons and shared
protocol/UI sources. `cloudflare-worker/` contains the worker and Durable
Object coordinator. Root resources, version, workflows and backend are shared.
The source trees have 64 Forge and 68 Fabric Java source files. Main systems
include combat/tactics, tiers, optional integrations, quests, persistence,
federation, configuration, commands and client synchronization; their runtime
behavior and world compatibility have not been exhaustively audited.

## Baseline verification

`python3 -m unittest discover -s tests -p 'test_*.py'`: 8 tests passed.
Run 48139582291 built all four artifacts for version 1.1.230 on Actions.
That build does not verify gameplay, runtime parity, training, or deployment.
There were no tracked Java tests or Worker test scripts at baseline.
Local Gradle builds are prohibited by repository instructions.

## Findings and sequence

1. **P0 replay:** Both `PerformanceOptimizer` implementations sample using
   two iterator advances per iteration and can exhaust an odd-length buffer.
   Pooled experiences can be reused while a training batch retains their arrays.
2. **P0 lifecycle:** The static training executor is shut down by `saveModel`,
   which is also invoked for periodic autosaves. Later scheduling can fail;
   integrated-server restart needs independent verification.
3. **P0 learning:** `DoubleDQN.trainBatch` calculates TD errors and calls
   `updateStep`, but contains no gradient computation or optimizer step.
   Its inference, training, saving and initialization concurrency require
   further investigation, including DJL engine behavior.
4. **P0 federation:** `FederationCoordinator.handleUpload` parses JSON and
   checks field presence, with a bootstrap path that bypasses the normal
   duplicate check. Authentication, all upload routes, schema compatibility,
   rate limits, and production configuration need a full threat review.
5. **P1 performance:** Both tier handlers periodically scan entities for
   visual effects; lifecycle-safe alternatives and actual costs need measurement.
6. **P1 build:** Fabric uses a snapshot Loom plugin; the release workflow
   writes version bumps to `main` and has workflow-wide write permission.
   Reproducibility, dependency verification and optional integrations remain
   unverified.
7. **P1 parity and persistence:** Two source trees, model recovery, world
   migration, and companion networking need behavioral and runtime tests.
   No performance claims have been independently reproduced.

Start with bounded replay and ownership, then investigate model concurrency,
executor lifecycle, federation, persistence, performance, and shared-core
extraction. Treat the remaining stages as open until supported by evidence.
