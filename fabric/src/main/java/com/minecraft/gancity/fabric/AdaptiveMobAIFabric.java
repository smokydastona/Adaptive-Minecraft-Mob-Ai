package com.minecraft.gancity.fabric;

import com.minecraft.gancity.GANCityMod;
import com.minecraft.gancity.ai.ProceduralQuestService;
import com.minecraft.gancity.command.GANCityCommand;
import com.minecraft.gancity.event.MobTierAssignmentHandler;
import com.minecraft.gancity.mca.MCADialogueHandler;
import com.minecraft.gancity.mca.VillagerChatHandler;
import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;


import java.lang.reflect.Proxy;

/**
 * Fabric entrypoint.
 */
public final class AdaptiveMobAIFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        GANCityMod.bootstrap();
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (source.getEntity() instanceof Player player) {
                String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
                if (ProceduralQuestService.recordKill(player.getUUID(), entityId)) {
                    player.sendSystemMessage(Component.literal("Quest complete! Use /amai quest claim to collect your XP reward."));
                }
            }
        });

        // Register commands via reflection to avoid hard-linking callback parameter types.
        // This keeps the entrypoint resilient across mapping/tooling variations.
        tryRegisterCommands();

        ServerLifecycleEvents.SERVER_STARTING.register(server -> GANCityMod.onServerStarting());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> GANCityMod.onServerStopping());

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            GANCityMod.onServerTick(server);
            MobTierAssignmentHandler.onServerTick(server);
            CompanionNetwork.tick(server);
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                MCADialogueHandler.onUseEntity(player, world, hand, entity));

        VillagerChatHandler.tryRegisterFabricChatHooks();
    }

    private static void tryRegisterCommands() {
        try {
            Class<?> callbackInterface = Class.forName("net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback");
            Object event = callbackInterface.getField("EVENT").get(null);

            Object listener = Proxy.newProxyInstance(
                callbackInterface.getClassLoader(),
                new Class<?>[]{callbackInterface},
                (proxy, method, args) -> {
                    if (!"register".equals(method.getName()) || args == null || args.length < 1) {
                        return null;
                    }

                    Object dispatcherObj = args[0];
                    if (dispatcherObj instanceof CommandDispatcher<?> dispatcher) {
                        @SuppressWarnings("unchecked")
                        CommandDispatcher<CommandSourceStack> typed = (CommandDispatcher<CommandSourceStack>) dispatcher;
                        GANCityCommand.register(typed);
                    }

                    return null;
                }
            );

            // Fabric Event#register is generic; erases to register(Object) in most implementations.
            try {
                event.getClass().getMethod("register", Object.class).invoke(event, listener);
            } catch (NoSuchMethodException ignored) {
                event.getClass().getMethod("register", callbackInterface).invoke(event, listener);
            }
        } catch (Throwable t) {
            // Do not crash the mod if command API isn't present or signature changed.
            GANCityMod.LOGGER.warn("Command registration hook failed (commands may be unavailable): {}", t.toString());
        }
    }

}
