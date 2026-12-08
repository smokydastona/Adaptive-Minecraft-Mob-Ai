# Adaptive Mob AI - Fabric

This is the Fabric implementation maintained in the shared Adaptive Mob AI repository. It replaces development in `smokydastona/Adaptive-Mob-Ai-Fabric_Fork`.

Requires Minecraft 1.20.1, Java 17, Fabric Loader 0.16.10+, and Fabric API 0.92.6+1.20.1. Mod Menu is optional for client configuration; clients do not need this mod to join a server using it.

Download the `Adaptive-Mob-Ai-Fabric-<version>.jar` from the [combined releases](https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai/releases), or the Fabric artifact in the combined repository's Actions run. Do not install the Forge JAR alongside it.

The build uses the version in `../gradle.properties`. Source, mixins, loader metadata, and dependencies remain Fabric-specific. All workflows and the Cloudflare Worker are owned by the repository root.

See [multi-loader maintenance](../docs/MULTI_LOADER.md) for build commands, feature differences, migration provenance, and contributor guidance. File issues in the [combined issue tracker](https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai/issues), specifying Fabric and the Minecraft version.
