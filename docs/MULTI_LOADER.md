# Forge and Fabric Maintenance

Both Minecraft 1.20.1 loader variants are maintained in this repository. They produce separate JARs, not a universal JAR. Install only the variant matching the server's loader.

## Repository layout

| Path | Responsibility |
|---|---|
| `src/`, `build.gradle`, `settings.gradle`, root Gradle wrapper | Forge 47.4.0 implementation and build |
| `fabric/src/`, `fabric/build.gradle`, `fabric/settings.gradle`, Fabric Gradle wrapper | Fabric implementation and build |
| `companion/forge/`, `companion/fabric/` | Independent optional client companion builds |
| `companion/client-shared/`, `companion/shared/`, `companion/server-shared/` | Shared companion UI and server snapshot code |
| `gradle.properties` | Canonical mod version for both variants |
| `fabric/gradle.properties` | Fabric Minecraft, loader, and API dependency versions |
| `src/main/resources/assets/` | Shared assets and translations, packaged by both builds |
| `.github/workflows/` | Checks, builds, artifacts, and releases for both variants |
| `cloudflare-worker/` | Single shared federation backend |
| `tools/`, `analysis/`, `docs/` | Repository-wide tools and documentation |

The builds remain independent because the existing port has loader-specific lifecycle events, configuration, persistent entity data, and mixin integration. Fabric uses its own Loom build and wrapper; Forge uses ForgeGradle. The root Gradle settings deliberately do not include Fabric as a subproject, avoiding plugin and classpath conflicts.

## Building and releasing

GitHub Actions validates the shared language files and builds both main variants and both companions on main pushes, pull requests, development-branch pushes, and manual workflow runs. A failed build fails the combined workflow. Successful runs upload four separate artifacts; tag-triggered releases attach all four. Release tags must match the root version.

CI commands from the repository root:

```bash
# Forge
bash gradlew build --no-daemon

# Fabric: its wrapper and project directory must both be selected
bash fabric/gradlew -p fabric build --no-daemon

# Fabric pull-request checks
bash fabric/gradlew -p fabric check build --no-daemon

# Independent optional companions
bash gradlew -p companion/forge build --no-daemon
bash fabric/gradlew -p companion/fabric build --no-daemon
```

For agent work, do not run Gradle locally: commit and push, then validate through GitHub Actions. Keep local `build/` and `.gradle/` directories out of the workspace.

Both builds read the root `mod_version`. The existing main-push version bump and tag/development version selection therefore apply to both artifacts. Fabric also accepts `-Pmod_version=...` for explicit build overrides, without modifying either properties file.

## Client companion

Install the companion for the client's loader; do not install the main mod on
the client solely to use it. It adds a quest and targeted-mob tier HUD and a
rebindable **O** menu with quest commands and HUD toggles. Settings are saved
locally in `config/adaptivemobai-companion.properties`. Commands still run on
the server with its normal permissions. The main mod is required on the server
for these features, but not on clients without the companion. An old or
unsupported server leaves the HUD hidden. No player is required to install it.

The versioned, optional server-to-client channel sends the player's own quest
and the tier, if assigned, of a mob within six blocks under the player's
server-side line of sight. It sends once per second only when the remote
connection advertises the channel; Forge also requires an explicit companion
subscription. The client clears state on disconnect or world change and
expires stale data. Forge's main mod also advertises the channel when installed
on the client; the companion reuses it there to avoid duplicate registration.
Runtime compatibility, disconnect behavior and HUD parity still require
in-game verification on both loaders; successful builds alone do not prove them.

The imported Fabric locales were byte-identical to the root locales, so they now have a single source of truth. Both builds package `src/main/resources/assets/`; Fabric's loader metadata and mixins remain in `fabric/src/main/resources/`. Check or update translations once:

```powershell
./tools/sync_lang_files.ps1
```

## Maintaining behavior

**Forge/Fabric feature parity is a repository-wide requirement**, not a best-effort goal. Implement applicable features, behavior changes, bug fixes, commands, settings, and client companion functionality for both loaders in the same change. Match observable behavior, defaults, persistence, error handling, and relevant edge cases; use loader-specific APIs internally as needed. Publish matching versions together.

Before merging, contributors must inspect both implementations, exercise corresponding behavior on both loaders, and add or update focused tests for both where feasible. Record the evidence and any unverified behavior in the pull request. Both builds passing is required but does not by itself prove behavioral parity.

An exception is allowed only when a loader, Minecraft version, or optional integration makes equivalent behavior unavailable or impractical. Document the constraint, user-visible difference, affected versions, and any workaround here, and obtain maintainer approval before merging. Do not silently ship a feature for only one loader. Track unresolved gaps and remove their entries when parity is implemented and verified.

Retain integrations with loader-specific optional mods. When an equivalent alternative exists on the other loader, support that alternative where feasible; otherwise document the limitation. This exception policy was approved by the maintainer.

**Approved limitation:** Epic Fight's [Minecraft 1.20.1 release](https://modrinth.com/mod/epic-fight/version/20.14.12-mc1.20.1-forge) supports Forge. Forge can use its combat-mode, stamina, and charging signals; Fabric cannot use that Forge-only API. No equivalent Fabric integration has been verified. Fabric continues using normal equipment and combat heuristics; investigate comparable Fabric mods before implementing an alternative.

Melee path-refresh throttling, ranged-weapon handoff, and per-action federation signals are now implemented on both loaders, but equivalent in-game behavior has not yet been verified. Mob-hunt quest commands are present on both loaders, but matching runtime behavior still needs verification. Other differences between the independently maintained implementations have not yet been fully audited.

For lifecycle, registry, configuration, and event changes, use each loader's APIs. Never add Forge dependencies to the Fabric build or Fabric dependencies to the Forge build.

Maintain the backend only in `cloudflare-worker/`. There is no nested backend copy or cross-repository sync workflow. Use the root issue tracker and identify the affected loader, Minecraft version, and mod version.

## Migration provenance and retirement

Fabric was imported from `smokydastona/Adaptive-Mob-Ai-Fabric_Fork`, main commit `fd2f4def2b9f406e3298db735254f49970ebf60f` (Fabric version 1.0.40). Its original commit history is retained as a parent of the migration merge; no history was squashed. The Fabric MIT license is retained in `fabric/LICENSE`.

The imported source and loader-specific resources are retained under `fabric/`. Identical assets are shared from the root. Duplicate workflows, backend copies, analysis scripts, general documentation, and IDE metadata were removed from the imported subtree in favor of the existing root copies. Git history preserves the original files.

After both loader builds pass, the old Fabric repository is retired with a migration notice and archived, not deleted. Existing issues, releases, and tags remain there as read-only historical records; they are not automatically transferred. New development, issues, and releases belong here. Archiving does not automatically redirect old URLs.
