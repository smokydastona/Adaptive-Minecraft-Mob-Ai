package com.minecraft.gancity.network;

import com.minecraft.adaptivemobai.companion.server.SnapshotCapture;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class CompanionNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("adaptivemobai_companion", "sync_v1"), () -> VERSION,
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
    private static volatile Consumer<byte[]> listener;
    private static final Set<UUID> subscribers = new HashSet<>();

    private record Packet(byte[] data) {}
    private record Ready() {}

    private CompanionNetwork() {}

    public static void initialize() {
        CHANNEL.messageBuilder(Packet.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buf) -> buf.writeByteArray(packet.data()))
                .decoder(buf -> new Packet(buf.readByteArray(1024)))
                .consumerMainThread((packet, context) -> {
                    Consumer<byte[]> current = listener;
                    if (current != null) current.accept(packet.data());
                }).add();
        CHANNEL.messageBuilder(Ready.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buf) -> {})
                .decoder(buf -> new Ready())
                .consumerMainThread((packet, context) -> {
                    ServerPlayer player = context.get().getSender();
                    if (player != null) subscribers.add(player.getUUID());
                }).add();
    }

    public static void setClientListener(Consumer<byte[]> consumer) {
        listener = consumer;
    }

    public static boolean announceClient(Connection connection) {
        if (!CHANNEL.isRemotePresent(connection)) return false;
        CHANNEL.sendTo(new Ready(), connection, NetworkDirection.PLAY_TO_SERVER);
        return true;
    }

    public static void unsubscribe(UUID playerId) {
        subscribers.remove(playerId);
    }

    public static void clearSubscribers() {
        subscribers.clear();
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!subscribers.contains(player.getUUID()) || !CHANNEL.isRemotePresent(player.connection.connection)) continue;
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                SnapshotCapture.capture(player).write(buf);
                byte[] bytes = new byte[buf.readableBytes()];
                buf.readBytes(bytes);
                CHANNEL.sendTo(new Packet(bytes), player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
            } finally {
                buf.release();
            }
        }
    }
}
