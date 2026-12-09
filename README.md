# Adaptive Mob AI

**Real machine learning for Minecraft mob behavior.**  
Mobs use adaptive tactics and optional federated learning. The experimental
Double DQN training path applies optimizer updates, but in-game convergence
remains unverified. See the [implementation status](docs/IMPLEMENTATION_STATUS.md).

**Forge and Fabric now live in this repository.** Forge sources remain in `src/`; the Fabric port is in `fabric/`. Both build from the same version in `gradle.properties` and publish separate JARs. See [multi-loader maintenance](docs/MULTI_LOADER.md) for the layout, compatibility, and migration details.

[![Minecraft Version](https://img.shields.io/badge/Minecraft-1.20.1-brightgreen.svg)](https://minecraft.net)
[![Forge Version](https://img.shields.io/badge/Forge-47.4.0+-orange.svg)](https://files.minecraftforge.net)
[![Java Version](https://img.shields.io/badge/Java-17-blue.svg)](https://openjdk.org)
[![Latest Release](https://img.shields.io/github/v/release/smokydastona/Adaptive-Minecraft-Mob-Ai)](https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai/releases)

---

## 🚀 Quick Start

1. **Download**: Get the JAR matching your loader (Forge or Fabric) from [releases](https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai/releases); install only one variant
2. **Install**: Drop in your server's `mods/` folder (server-side only, no client required)
3. **Play**: ML starts learning immediately, federation syncs automatically

That's it. Mobs adapt to player tactics and optionally share knowledge globally.

**Optional client companion:** Install the companion JAR matching your client loader.
The main mod stays on the server and is not required on the client. Press **O**
(rebindable in Controls) for quest, information and status shortcuts and HUD settings. The HUD shows
your active hunt and the tier of the targeted mob when the server supports
companion synchronization. Without a supported server, the HUD stays hidden.

---

## 🎯 Core Features

### 🧠 Machine Learning AI
- **Double DQN (experimental)**: Separate policy/target networks with background training and persisted checkpoints.
- **Persistent genetics**: Individual genomes and bounded tactic-profile breeding pools are saved with the world; see [genetic evolution](docs/FEATURES.md#genetic-evolution).
- **Real-time adaptation**: Mobs adjust tactics based on combat outcomes  
- **70+ mob types supported**: All hostile mobs (zombies, skeletons, creepers, endermen, etc.)  
- **Tier system**: ELITE, VETERAN, and ROOKIE mobs with different skill levels  
- **Performance optimized**: <2% TPS overhead with 100+ mobs (background training, 80% cache hit rate)

### 🌍 Optional Federated Learning
- **Global knowledge sharing**: All servers contribute to shared tactics database  
- **Cloudflare Worker backend**: Zero-config, auto-sync every 5-10 minutes  
- **Contributions**: Tactic and episode summaries include a persistent server identifier; see the [Worker setup](cloudflare-worker/README.md) for deployment and authentication.
- **Graceful offline mode**: Works without federation if network unavailable  
- **Live status**: https://mca-ai-tactics-api.mc-ai-datcol.workers.dev/status

### 🎯 Advanced Tactics
- **10 combat actions**: Circle strafe, tactical retreat, aggressive rush, ambush, etc.  
- **Environmental awareness**: Biome temperature, light level, nearby entities  
- **Equipment detection**: Adapts to player armor, weapons, and optional Curios equipment  
- **Curriculum learning**: Progressive difficulty increase as mobs improve

### 🔧 Server Admin Tools
```
/amai info              # System status and active features
/amai stats             # Learning progress and active AI statistics
/amai status            # Federated learning / Cloudflare sync status
/amai compat            # Compatibility report for optional mods
/amai test dialogue <type>
/amai loadout ...       # Per-player mob loadout controls
/amai quest ...         # Generate, track, claim, or abandon a mob-hunt quest
```

### 🔌 Mod Compatibility
- ✅ **Ice and Fire**: Skips dragons (have custom AI)  
- ✅ **MCA Reborn**: Optional dialogue system (soft dependency)  
- ✅ **PMMO**: Reduces stat modifiers to avoid conflicts  
- ✅ **Curios API**: Basic curio-aware combat heuristics  
- ✅ **FTB Teams**: Team-based coordination

---

## 📦 Installation

### Requirements
- **Minecraft 1.20.1**  
- **Forge 47.4.0+**, or **Fabric Loader 0.16.10+ with Fabric API 0.92.6+1.20.1**
- **Java 17**  
- **4-6GB RAM recommended** (for ML training)

### Steps
1. Download the release JAR matching your loader (Fabric JAR names include `-Fabric-`)
2. Place in server `mods/` folder  
3. Start server. DJL API and PyTorch engine libraries are included; PyTorch native libraries may download on first model use and require network access unless already cached.
4. Configure `config/adaptivemobai-common.toml` (optional)

**Note**: The main mod is server-side; clients do not need it. The optional
companion is a separate client-side JAR. Fabric companions also require Fabric API.

---

## ⚙️ Configuration

Edit `config/adaptivemobai-common.toml`:

```toml
[general]
enableMobAI = true
aiDifficulty = 1.0  # 0.5 (easy) to 3.0 (very hard)

[federation]
enabled = true
cloudApiEndpoint = "https://mca-ai-tactics-api.mc-ai-datcol.workers.dev"

[mob_types]
zombieAI = true
skeletonAI = true
creeperAI = true
# ... per-mob toggles

[performance]
maxActiveMobs = 100  # Reduce if server struggles
cacheLifetimeTicks = 10  # AI decision cache duration
```

### Modded Mob Tactics (Optional)

If you use mods that add new mobs, Adaptive Mob AI can map those modded entity types (e.g. `some_mod:bear`) to an existing vanilla tactic profile (e.g. `polar_bear`) so they get appropriate tactics.

- Config UI: Mods list → Config → **Modded Mob Tactics**
- Persisted mapping file: `config/adaptivemobai-modded-mob-tactics.json`
- Supports per-entity overrides and auto-assignment with hostile/passive fallbacks

### Per Mob AI (Vanilla/Enhanced) (Optional)

If you want certain mobs (vanilla or modded) to keep their default AI, you can disable Adaptive Mob AI injections per entity type.

- Config UI: Mods list → Config → **Per Mob AI (Vanilla/Enhanced)**
- Persisted override file: `config/adaptivemobai-per-mob-ai.json`
- When set to **Vanilla**, this mod skips goal injection for that mob

---

## 📊 Performance

**Benchmarks** (measured on dedicated server, i7-9700K):

| Mob Count | TPS | CPU | RAM | Decision Latency |
|-----------|-----|-----|-----|------------------|
| 50 mobs | 20.0 | 18% | 2.5 GB | <1ms (cached) |
| 100 mobs | 19.8 | 19% | 3.0 GB | 2.4ms (ML) |
| 200 mobs | 18.5 | 28% | 3.8 GB | 2.6ms |
| 500 mobs | 17.0 | 42% | 5.2 GB | 3.1ms |

**Optimizations**:
- Background training (never blocks game thread)  
- 80% cache hit rate (10-tick TTL)  
- Shared global model (one per server, not per mob)  
- Object pooling (1000 pre-allocated experiences)  
- Fixed replay buffer (10K max, ring buffer)

See [docs/PERFORMANCE_AND_SAFEGUARDS.md](docs/PERFORMANCE_AND_SAFEGUARDS.md) for details.

---

## 📚 Documentation

| Guide | Description |
|-------|-------------|
| [AI_MOD_README.md](docs/AI_MOD_README.md) | Complete feature reference |
| [INSTALLATION.md](docs/INSTALLATION.md) | Detailed setup guide |
| [TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) | Common issues and fixes |
| [PERFORMANCE_AND_SAFEGUARDS.md](docs/PERFORMANCE_AND_SAFEGUARDS.md) | Performance benchmarks, safety mechanisms |
| [FEDERATED_LEARNING.md](docs/FEDERATED_LEARNING.md) | How global learning works |
| [SETUP_FEDERATED_LEARNING.md](docs/SETUP_FEDERATED_LEARNING.md) | Deploy your own Cloudflare Worker |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | Code structure and design |
| [MOD_COMPATIBILITY.md](docs/MOD_COMPATIBILITY.md) | Other mod integrations |
| [SUPPORTED_MOBS.md](docs/SUPPORTED_MOBS.md) | Full mob type list |
| [RESEARCH_SOURCES.md](docs/RESEARCH_SOURCES.md) | Source ecosystem and repeatable research workflow |
| [MULTI_LOADER.md](docs/MULTI_LOADER.md) | Forge/Fabric layout, builds, and migration |

---

## 🔧 Development

### Building from Source
```bash
git clone https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai.git
cd Adaptive-Minecraft-Mob-Ai
.\gradlew build
# Output: build/libs/Adaptive-Mob-Ai-X.X.X-all.jar
```

### Running Dev Environment
```bash
.\gradlew runClient  # Test client
.\gradlew runServer  # Test server
```

### Contributing
See [.github/copilot-instructions.md](.github/copilot-instructions.md) for architecture and workflow.

**Forge/Fabric feature parity is required** for changes, including matching companion features, with documented, maintainer-approved loader limitations. Existing behavior still needs parity verification; see [MULTI_LOADER.md](docs/MULTI_LOADER.md).

---

## 🌍 Federation Status

**Live API**: https://mca-ai-tactics-api.mc-ai-datcol.workers.dev/status  
**In-game**: `/amai status`

---

## ⚠️ Known Issues

- **v1.1.79 and earlier**: Classloading deadlock at startup (✅ fixed in v1.1.80)  
- **Pre-1.1.148**: Some launchers/modpacks could exit during early Mixin init (“silent crash”). Update to v1.1.148+.
- **Pre-1.1.174**: Some modpacks could log mixin refmap/injection issues that prevented AI goal injection. Update to v1.1.174+.
See [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) for solutions.

---

## 📜 License

MIT License - See [LICENSE](LICENSE)

---

## 🙏 Credits

- **Machine Learning**: Deep Java Library (DJL) + PyTorch 0.25.0  
- **MCA Integration**: MCA Reborn by WildBamaBoy/Frydae  
- **Federated Backend**: Cloudflare Workers  
- **Development**: smokydastona

---

## 🔗 Links

- [GitHub Issues](https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai/issues)  
- [Releases](https://github.com/smokydastona/Adaptive-Minecraft-Mob-Ai/releases)  
- [MCA Reborn](https://www.curseforge.com/minecraft/mc-mods/minecraft-comes-alive-reborn)
