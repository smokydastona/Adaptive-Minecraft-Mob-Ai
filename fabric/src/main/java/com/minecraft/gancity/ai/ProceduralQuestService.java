package com.minecraft.gancity.ai;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.minecraft.gancity.GANCityMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-side, per-player generated mob-hunt quests. */
public final class ProceduralQuestService {
    public static final class Quest {
        public String targetEntityId;
        public int requiredKills;
        public int kills;
        public int rewardXp;

        public Quest() {
        }

        private Quest(String targetEntityId, int requiredKills, int rewardXp) {
            this.targetEntityId = targetEntityId;
            this.requiredKills = requiredKills;
            this.rewardXp = rewardXp;
        }

        private Quest copy() {
            Quest copy = new Quest(targetEntityId, requiredKills, rewardXp);
            copy.kills = kills;
            return copy;
        }

        public boolean isComplete() {
            return requiredKills > 0 && kills >= requiredKills;
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type QUEST_MAP_TYPE = new TypeToken<Map<String, Quest>>() { }.getType();
    private static final Object LOCK = new Object();
    private static final List<String> TARGET_ENTITY_IDS = List.of(
        "minecraft:zombie",
        "minecraft:skeleton",
        "minecraft:spider",
        "minecraft:creeper",
        "minecraft:drowned",
        "minecraft:husk",
        "minecraft:stray",
        "minecraft:witch",
        "minecraft:enderman",
        "minecraft:pillager"
    );

    private static volatile boolean loaded;
    private static Map<String, Quest> questsByPlayer = new HashMap<>();

    private ProceduralQuestService() {
    }

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("adaptivemobai-quests.json");
    }

    public static void ensureFileExists() {
        synchronized (LOCK) {
            Path file = configFile();
            try {
                Files.createDirectories(file.getParent());
                if (!Files.exists(file)) {
                    try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                        writer.write("{}\n");
                    }
                }
            } catch (IOException e) {
                GANCityMod.LOGGER.error("Failed to create quest data file ({}): {}", file, e.toString());
            }
        }
    }

    private static void loadIfNeeded() {
        if (loaded) {
            return;
        }
        synchronized (LOCK) {
            if (loaded) {
                return;
            }
            ensureFileExists();
            Path file = configFile();
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                Map<String, Quest> loadedQuests = GSON.fromJson(reader, QUEST_MAP_TYPE);
                questsByPlayer = loadedQuests != null ? loadedQuests : new HashMap<>();
                questsByPlayer.values().removeIf(quest -> !isValid(quest));
            } catch (IOException | RuntimeException e) {
                GANCityMod.LOGGER.error("Failed to read quest data file ({}): {}", file, e.toString());
                questsByPlayer = new HashMap<>();
            } finally {
                loaded = true;
            }
        }
    }

    private static boolean isValid(Quest quest) {
        return quest != null
            && quest.targetEntityId != null
            && ResourceLocation.tryParse(quest.targetEntityId) != null
            && quest.requiredKills > 0
            && quest.kills >= 0
            && quest.kills <= quest.requiredKills
            && quest.rewardXp > 0;
    }

    private static boolean saveLocked() {
        Path file = configFile();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(questsByPlayer, QUEST_MAP_TYPE, writer);
            }
            return true;
        } catch (IOException e) {
            GANCityMod.LOGGER.error("Failed to save quest data file ({}): {}", file, e.toString());
            return false;
        }
    }

    public static boolean startQuest(UUID playerId, RandomSource random) {
        loadIfNeeded();
        synchronized (LOCK) {
            String playerKey = playerId.toString();
            if (questsByPlayer.containsKey(playerKey)) {
                return false;
            }

            List<String> availableTargets = new ArrayList<>();
            for (String id : TARGET_ENTITY_IDS) {
                ResourceLocation key = ResourceLocation.tryParse(id);
                EntityType<?> type = key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
                if (type != null && type.getCategory() == MobCategory.MONSTER) {
                    availableTargets.add(id);
                }
            }
            if (availableTargets.isEmpty()) {
                GANCityMod.LOGGER.error("No registered hostile entity types available for quest generation");
                return false;
            }

            String targetId = availableTargets.get(random.nextInt(availableTargets.size()));
            int requiredKills = 3 + random.nextInt(8);
            Quest quest = new Quest(targetId, requiredKills, 20 + requiredKills * 5);
            questsByPlayer.put(playerKey, quest);
            if (!saveLocked()) {
                questsByPlayer.remove(playerKey);
                return false;
            }
            return true;
        }
    }

    public static Quest getQuest(UUID playerId) {
        loadIfNeeded();
        synchronized (LOCK) {
            Quest quest = questsByPlayer.get(playerId.toString());
            return quest == null ? null : quest.copy();
        }
    }

    public static boolean recordKill(UUID playerId, String entityId) {
        loadIfNeeded();
        synchronized (LOCK) {
            Quest quest = questsByPlayer.get(playerId.toString());
            if (quest == null || quest.isComplete() || !quest.targetEntityId.equals(entityId)) {
                return false;
            }
            quest.kills++;
            saveLocked();
            return quest.isComplete();
        }
    }

    public static int claimQuest(UUID playerId) {
        loadIfNeeded();
        synchronized (LOCK) {
            String playerKey = playerId.toString();
            Quest quest = questsByPlayer.get(playerKey);
            if (quest == null || !quest.isComplete()) {
                return 0;
            }
            questsByPlayer.remove(playerKey);
            if (!saveLocked()) {
                questsByPlayer.put(playerKey, quest);
                return 0;
            }
            return quest.rewardXp;
        }
    }

    public static boolean abandonQuest(UUID playerId) {
        loadIfNeeded();
        synchronized (LOCK) {
            String playerKey = playerId.toString();
            Quest quest = questsByPlayer.remove(playerKey);
            if (quest == null) {
                return false;
            }
            if (!saveLocked()) {
                questsByPlayer.put(playerKey, quest);
                return false;
            }
            return true;
        }
    }

    public static String getTargetName(String entityId) {
        ResourceLocation key = ResourceLocation.tryParse(entityId);
        EntityType<?> type = key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
        return type == null ? entityId : type.getDescription().getString();
    }
}
