package com.minecraft.gancity.fabric;

import com.minecraft.adaptivemobai.companion.server.SnapshotCapture;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class CompanionNetwork {
    private static final ResourceLocation CHANNEL = new ResourceLocation("adaptivemobai_companion", "sync_v1");

    private CompanionNetwork() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!ServerPlayNetworking.canSend(player, CHANNEL)) continue;
            var buf = PacketByteBufs.create();
            SnapshotCapture.capture(player).write(buf);
            ServerPlayNetworking.send(player, CHANNEL, buf);
        }
    }
}
