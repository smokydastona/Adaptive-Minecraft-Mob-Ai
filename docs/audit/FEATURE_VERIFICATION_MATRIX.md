# Feature verification matrix

Statuses describe evidence, not feature completeness. `IMPLEMENTED` means
source exists; it does not imply correctness. Runtime scenarios are unverified
unless a real supported runtime is exercised.

| Area | Source status | Behavioral evidence | Runtime |
|---|---|---|---|
| Combat tactics and mob tiers | IMPLEMENTED | Further parity tests needed | NOT_STARTED |
| Double DQN and replay | IMPLEMENTED | Shared replay tests passed on both loaders in run 48146004306; training update defect remains | NOT_STARTED |
| Model persistence | IMPLEMENTED | Recovery and compatibility need investigation | NOT_STARTED |
| Quests and commands | IMPLEMENTED | Loader behavior needs comparison | NOT_STARTED |
| Companion HUD and network | IMPLEMENTED | Artifact checks only | NOT_STARTED |
| Federation and aggregation | IMPLEMENTED | Validation and adversarial tests needed | NOT_STARTED |
| Optional mod integrations | IMPLEMENTED | Loader-specific gaps documented in `MULTI_LOADER.md` | NOT_STARTED |
| Forge/Fabric builds | IMPLEMENTED | Actions run 48139582291 succeeded | Not gameplay verification |

This matrix records the original audit baseline and does not establish a complete
feature inventory. Several baseline findings, including the training-update
defect, have since been addressed; see `../IMPLEMENTATION_STATUS.md` for current
evidence and remaining work.
