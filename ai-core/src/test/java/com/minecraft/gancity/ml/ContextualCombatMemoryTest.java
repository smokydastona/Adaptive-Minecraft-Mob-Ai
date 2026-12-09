package com.minecraft.gancity.ml;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContextualCombatMemoryTest {
    @Test
    void learnsOnlyMatchingContextAndValidActions() {
        ContextualCombatMemory memory = new ContextualCombatMemory();
        memory.record("minecraft:plains", false, false, "retreat", 1.0f);
        assertNull(memory.recommend("minecraft:plains", false, false, List.of("retreat")));
        memory.record("minecraft:plains", false, false, "retreat", 1.0f);
        assertEquals("retreat", memory.recommend("minecraft:plains", false, false, List.of("retreat")));
        assertNull(memory.recommend("minecraft:forest", false, false, List.of("retreat")));
        assertNull(memory.recommend("minecraft:plains", true, false, List.of("retreat")));
        assertNull(memory.recommend("minecraft:plains", false, true, List.of("retreat")));
        assertNull(memory.recommend("minecraft:plains", false, false, List.of("ambush")));
        for (int i = 0; i < 10; i++) memory.record("minecraft:plains", false, false, "retreat", -1.0f);
        assertNull(memory.recommend("minecraft:plains", false, false, List.of("retreat")));
    }

    @Test
    void persistenceAndEvictionKeepMemoryBounded() {
        ContextualCombatMemory memory = new ContextualCombatMemory();
        for (int i = 0; i < 65; i++) {
            memory.record("biome" + i, true, true, "ambush", 1.0f);
            memory.record("biome" + i, true, true, "ambush", 1.0f);
        }
        CompoundTag tag = memory.save();
        assertEquals(64, tag.getList("Entries", Tag.TAG_COMPOUND).size());
        ContextualCombatMemory restored = ContextualCombatMemory.load(tag);
        assertNull(restored.recommend("biome0", true, true, List.of("ambush")));
        assertEquals("ambush", restored.recommend("biome64", true, true, List.of("ambush")));
    }

    @Test
    void invalidObservationsAndStoredScoresAreIgnored() {
        ContextualCombatMemory memory = new ContextualCombatMemory();
        memory.record("plains", false, false, "ambush", Float.NaN);
        memory.record("x".repeat(129), false, false, "ambush", 1.0f);
        assertEquals(0, memory.save().getList("Entries", Tag.TAG_COMPOUND).size());
        CompoundTag bad = new CompoundTag();
        bad.putString("Biome", "plains");
        bad.putString("Action", "ambush");
        bad.putInt("Samples", 2);
        bad.putFloat("Score", Float.NaN);
        ListTag entries = new ListTag();
        entries.add(bad);
        CompoundTag tag = new CompoundTag();
        tag.put("Entries", entries);
        assertNull(ContextualCombatMemory.load(tag).recommend("plains", false, false, List.of("ambush")));
    }
}
