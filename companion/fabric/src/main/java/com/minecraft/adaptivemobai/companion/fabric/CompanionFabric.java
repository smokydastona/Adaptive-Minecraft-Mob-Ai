package com.minecraft.adaptivemobai.companion.fabric;

import com.minecraft.adaptivemobai.companion.client.CompanionClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

public final class CompanionFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.adaptivemobai_companion.open", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_O, "key.categories.misc"));
        ClientPlayNetworking.registerGlobalReceiver(
                new ResourceLocation("adaptivemobai_companion", "sync_v1"),
                (client, handler, buf, responseSender) -> {
                    if (buf.readableBytes() > 1024) throw new IllegalArgumentException("Oversized companion packet");
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    client.execute(() -> {
                        if (client.getConnection() == handler) CompanionClient.receive(bytes);
                    });
                });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            CompanionClient.tick();
            while (key.consumeClick()) {
                if (client.level != null && client.screen == null) CompanionClient.open();
            }
        });
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> CompanionClient.render(graphics));
    }
}
