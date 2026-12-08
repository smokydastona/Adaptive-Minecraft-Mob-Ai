# Forge and Fabric Maintenance

Both Minecraft 1.20.1 loader variants are maintained in this repository. They produce separate JARs, not a universal JAR. Install only the variant matching the server's loader.

## Repository layout

| Path | Responsibility |
|---|---|
| `src/`, `build.gradle`, `settings.gradle`, root Gradle wrapper | Forge 47.4.0 implementation and build |
| `fabric/src/`, `fabric/build.gradle`, `fabric/settings.gradle`, Fabric Gradle wrapper | Fabric implementation and build |
| `gradle.properties` | Canonical mod version for both variants |
| `fabric/gradle.properties` | Fabric Minecraft, loader, and API dependency versions |
| `src/main/resources/assets/` | Shared assets and translations, packaged by both builds |
| `.github/workflows/` | Checks, builds, artifacts, and releases for both variants |
| `cloudflare-worker/` | Single shared federation backend |
| `tools/`, `analysis/`, `docs/` | Repository-wide tools and documentation |

The builds remain independent because the existing port has loader-specific lifecycle events, configuration, persistent entity data, and mixin integration. Fabric uses its own Loom build and wrapper; Forge uses ForgeGradle. The root Gradle settings deliberately do not include Fabric as a subproject, avoiding plugin and classpath conflicts.

## Building and releasing

GitHub Actions validates the shared language files and builds both variants on main pushes, pull requests, development-branch pushes, and manual workflow runs. A failed loader build fails the combined workflow. Successful runs upload separate Forge and Fabric artifacts. Existing tag-triggered releases attach both variants; this migration does not create tags.

CI commands from the repository root:

```bash
# Forge
bash gradlew build --no-daemon

# Fabric: its wrapper and project directory must both be selected
bash fabric/gradlew -p fabric build --no-daemon

# Fabric pull-request checks
bash fabric/gradlew -p fabric check build --no-daemon
```

For agent work, do not run Gradle locally: commit and push, then validate through GitHub Actions. Keep local `build/` and `.gradle/` directories out of the workspace.

Both builds read the root `mod_version`. The existing main-push version bump and tag/development version selection therefore apply to both artifacts. Fabric also accepts `-Pmod_version=...` for explicit build overrides, without modifying either properties file.

The imported Fabric locales were byte-identical to the root locales, so they now have a single source of truth. Both builds package `src/main/resources/assets/`; Fabric's loader metadata and mixins remain in `fabric/src/main/resources/`. Check or update translations once:

```powershell
./tools/sync_lang_files.ps1
```

## Maintaining behavior

This consolidation preserves the existing implementations rather than rewriting the port. It does not promise identical features. The Forge-only quest system and recent melee path-refresh change were not present in the imported Fabric revision and remain Forge-only. Forge-only integrations, including Epic Fight, must not be advertised as Fabric features without an implemented and tested port.

For loader-independent AI, ML, or protocol changes, inspect both source trees and apply the change to both where appropriate. For lifecycle, registry, configuration, and event changes, use each loader's APIs. Never add Forge dependencies to the Fabric build or Fabric dependencies to the Forge build.

Maintain the backend only in `cloudflare-worker/`. There is no nested backend copy or cross-repository sync workflow. Use the root issue tracker and identify the affected loader, Minecraft version, and mod version.

## Migration provenance and retirement

Fabric was imported from `smokydastona/Adaptive-Mob-Ai-Fabric_Fork`, main commit `fd2f4def2b9f406e3298db735254f49970ebf60f` (Fabric version 1.0.40). Its original commit history is retained as a parent of the migration merge; no history was squashed. The Fabric MIT license is retained in `fabric/LICENSE`.

The imported source and loader-specific resources are retained under `fabric/`. Identical assets are shared from the root. Duplicate workflows, backend copies, analysis scripts, general documentation, and IDE metadata were removed from the imported subtree in favor of the existing root copies. Git history preserves the original files.

After both loader builds pass, the old Fabric repository is retired with a migration notice and archived, not deleted. Existing issues, releases, and tags remain there as read-only historical records; they are not automatically transferred. New development, issues, and releases belong here. Archiving does not automatically redirect old URLs.
