package com.minecraft.adaptivemobai.companion.shared;

import net.minecraft.network.FriendlyByteBuf;

/** Version-one, server-to-client companion state. */
public record Snapshot(String questTarget, int kills, int requiredKills, int rewardXp,
                       int mobId, String mobTier) {
    public static final int MAX_TEXT = 128;

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(questTarget, MAX_TEXT);
        buf.writeVarInt(kills);
        buf.writeVarInt(requiredKills);
        buf.writeVarInt(rewardXp);
        buf.writeVarInt(mobId);
        buf.writeUtf(mobTier, MAX_TEXT);
    }

    public static Snapshot read(FriendlyByteBuf buf) {
        String target = buf.readUtf(MAX_TEXT);
        int kills = buf.readVarInt();
        int required = buf.readVarInt();
        int reward = buf.readVarInt();
        int mob = buf.readVarInt();
        String tier = buf.readUtf(MAX_TEXT);
        if (kills < 0 || required < 0 || kills > required || reward < 0
                || (required == 0 && (!target.isEmpty() || kills != 0 || reward != 0))) {
            throw new IllegalArgumentException("Invalid companion quest snapshot");
        }
        return new Snapshot(target, kills, required, reward, mob, tier);
    }
}
