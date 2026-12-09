package com.minecraft.gancity.ml;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** Bounded individual experience, kept on the mob rather than federated. */
public final class ContextualCombatMemory {
    private static final int MAX_ENTRIES = 64;
    private final List<Entry> entries = new ArrayList<>();

    public void record(String biome, boolean night, boolean grouped, String action, float reward) {
        if (!validName(biome) || !validName(action) || !Float.isFinite(reward)) return;
        Entry entry = null;
        for (Entry candidate : entries) {
            if (candidate.matches(biome, night, grouped, action)) {
                entry = candidate;
                break;
            }
        }
        if (entry == null) {
            if (entries.size() == MAX_ENTRIES) entries.remove(0);
            entry = new Entry(biome, night, grouped, action, 0, 0.0f);
        } else {
            entries.remove(entry);
        }
        entry.score = entry.samples == 0 ? Math.signum(reward)
                : 0.8f * entry.score + 0.2f * Math.signum(reward);
        entry.samples = Math.min(1_000_000, entry.samples + 1);
        entries.add(entry);
    }

    public String recommend(String biome, boolean night, boolean grouped, List<String> validActions) {
        Entry best = null;
        for (Entry entry : entries) {
            if (entry.matchesContext(biome, night, grouped) && entry.samples >= 2
                    && entry.score > 0.1f && validActions.contains(entry.action)
                    && (best == null || entry.score > best.score)) {
                best = entry;
            }
        }
        return best == null ? null : best.action;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Entry entry : entries) {
            CompoundTag item = new CompoundTag();
            item.putString("Biome", entry.biome);
            item.putBoolean("Night", entry.night);
            item.putBoolean("Grouped", entry.grouped);
            item.putString("Action", entry.action);
            item.putInt("Samples", entry.samples);
            item.putFloat("Score", entry.score);
            list.add(item);
        }
        tag.put("Entries", list);
        return tag;
    }

    public static ContextualCombatMemory load(CompoundTag tag) {
        ContextualCombatMemory memory = new ContextualCombatMemory();
        ListTag list = tag.getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(list.size(), MAX_ENTRIES); i++) {
            CompoundTag item = list.getCompound(i);
            String biome = item.getString("Biome");
            String action = item.getString("Action");
            int samples = item.getInt("Samples");
            float score = item.getFloat("Score");
            if (validName(biome) && validName(action) && samples > 0 && samples <= 1_000_000
                    && Float.isFinite(score) && score >= -1.0f && score <= 1.0f) {
                memory.entries.add(new Entry(biome, item.getBoolean("Night"), item.getBoolean("Grouped"),
                        action, samples, score));
            }
        }
        return memory;
    }

    private static boolean validName(String value) {
        return value != null && !value.isEmpty() && value.length() <= 128;
    }

    private static final class Entry {
        final String biome;
        final boolean night;
        final boolean grouped;
        final String action;
        int samples;
        float score;

        Entry(String biome, boolean night, boolean grouped, String action, int samples, float score) {
            this.biome = biome;
            this.night = night;
            this.grouped = grouped;
            this.action = action;
            this.samples = samples;
            this.score = score;
        }

        boolean matchesContext(String biome, boolean night, boolean grouped) {
            return this.biome.equals(biome) && this.night == night && this.grouped == grouped;
        }

        boolean matches(String biome, boolean night, boolean grouped, String action) {
            return matchesContext(biome, night, grouped) && this.action.equals(action);
        }
    }
}
