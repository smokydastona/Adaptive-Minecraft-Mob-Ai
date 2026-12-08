package com.minecraft.adaptivemobai.companion.forge;

import com.minecraft.adaptivemobai.companion.client.CompanionClient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class ClientHooks {
    private static final KeyMapping KEY = new KeyMapping("key.adaptivemobai_companion.open",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "key.categories.misc");

    private record Packet(byte[] data) {}
    private record Ready() {}
    private static Predicate<Connection> announce;
    private static Connection announcedConnection;

    private ClientHooks() {}

    static void initialize() {
        if (ModList.get().isLoaded("adaptivemobai")) {
            try {
                Class<?> network = Class.forName("com.minecraft.gancity.network.CompanionNetwork");
                network.getMethod("setClientListener", Consumer.class).invoke(null, (Consumer<byte[]>) CompanionClient::receive);
                Method method = network.getMethod("announceClient", Connection.class);
                announce = connection -> {
                    try {
                        return (boolean) method.invoke(null, connection);
                    } catch (IllegalAccessException | InvocationTargetException e) {
                        LogUtils.getLogger().error("Failed to announce companion connection", e);
                        announce = null;
                        return false;
                    }
                };
            } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
                LogUtils.getLogger().warn("Installed Adaptive Mob AI does not provide companion synchronization", e);
            }
        } else {
            SimpleChannel channel = NetworkRegistry.newSimpleChannel(
                    new ResourceLocation("adaptivemobai_companion", "sync_v1"), () -> "1",
                    NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));
            channel.messageBuilder(Packet.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                    .encoder((packet, buf) -> buf.writeByteArray(packet.data()))
                    .decoder(buf -> new Packet(buf.readByteArray(1024)))
                    .consumerMainThread((packet, context) -> CompanionClient.receive(packet.data())).add();
            channel.messageBuilder(Ready.class, 1, NetworkDirection.PLAY_TO_SERVER)
                    .encoder((packet, buf) -> {})
                    .decoder(buf -> new Ready())
                    .consumerMainThread((packet, context) -> {}).add();
            announce = connection -> {
                if (!channel.isRemotePresent(connection)) return false;
                channel.sendTo(new Ready(), connection, NetworkDirection.PLAY_TO_SERVER);
                return true;
            };
        }
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ClientHooks::registerKeys);
        MinecraftForge.EVENT_BUS.addListener(ClientHooks::tick);
        MinecraftForge.EVENT_BUS.addListener(ClientHooks::render);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CompanionClient.tick();
        var listener = Minecraft.getInstance().getConnection();
        Connection connection = listener == null ? null : listener.getConnection();
        if (connection != announcedConnection) {
            announcedConnection = null;
            if (connection != null && announce != null && announce.test(connection)) announcedConnection = connection;
        }
        while (KEY.consumeClick()) {
            if (Minecraft.getInstance().level != null && Minecraft.getInstance().screen == null) CompanionClient.open();
        }
    }

    private static void render(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) {
            CompanionClient.render(event.getGuiGraphics());
        }
    }
}
