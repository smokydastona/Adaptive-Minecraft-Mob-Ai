package com.minecraft.adaptivemobai.companion.client;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.EntityHitResult;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class CompanionClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static State state;
    private static ClientPacketListener connection;
    private static ClientLevel level;
    private static int age;
    private static boolean questHud = true;
    private static boolean tierHud = true;
    private static boolean loaded;

    private record State(String target, int kills, int required, int reward, int mobId, String tier) {}

    private CompanionClient() {}

    public static void receive(byte[] bytes) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try {
            String target = buf.readUtf(128);
            int kills = buf.readVarInt();
            int required = buf.readVarInt();
            int reward = buf.readVarInt();
            int mobId = buf.readVarInt();
            String tier = buf.readUtf(128);
            if (buf.isReadable() || kills < 0 || required < 0 || kills > required || reward < 0
                    || (required == 0 && (!target.isEmpty() || kills != 0 || reward != 0))) {
                throw new IllegalArgumentException("Invalid companion snapshot");
            }
            connection = Minecraft.getInstance().getConnection();
            level = Minecraft.getInstance().level;
            state = new State(target, kills, required, reward, mobId, tier);
            age = 0;
        } finally {
            buf.release();
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!loaded) load();
        if (mc.level == null || mc.level != level || mc.getConnection() != connection) {
            state = null;
            connection = mc.getConnection();
            level = mc.level;
            age = 0;
        } else if (state != null && ++age > 100) {
            state = null;
        }
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new CompanionScreen());
    }

    public static void render(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || state == null) return;
        int y = 8;
        if (questHud && state.required > 0) {
            String target = EntityType.byString(state.target)
                    .map(type -> type.getDescription().getString()).orElse(state.target);
            String line = "Hunt: " + target + " " + state.kills + "/" + state.required;
            if (state.kills >= state.required) line += " - claim " + state.reward + " XP";
            graphics.drawString(mc.font, line, 8, y, 0xFFFFFF, true);
            y += 12;
        }
        if (tierHud && mc.hitResult instanceof EntityHitResult hit
                && hit.getEntity().getId() == state.mobId && !state.tier.isEmpty()) {
            graphics.drawString(mc.font, "Mob tier: " + state.tier, 8, y, 0xFFDD77, true);
        }
    }

    private static Path configPath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("adaptivemobai-companion.properties");
    }

    private static void load() {
        loaded = true;
        Path path = configPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (var input = Files.newBufferedReader(path)) {
            props.load(input);
            questHud = readSetting(props, "questHud");
            tierHud = readSetting(props, "tierHud");
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.error("Cannot read companion settings from {}", path, e);
        }
    }

    private static boolean readSetting(Properties props, String key) {
        String value = props.getProperty(key, "true");
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        LOGGER.warn("Invalid companion setting {}={}, using true", key, value);
        return true;
    }

    private static void save() {
        Path path = configPath();
        Properties props = new Properties();
        props.setProperty("questHud", Boolean.toString(questHud));
        props.setProperty("tierHud", Boolean.toString(tierHud));
        try {
            Files.createDirectories(path.getParent());
            try (var output = Files.newBufferedWriter(path)) {
                props.store(output, "Adaptive Mob AI companion");
            }
        } catch (IOException e) {
            LOGGER.error("Cannot save companion settings to {}", path, e);
            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.displayClientMessage(Component.literal("Could not save companion settings; see log."), false);
            }
        }
    }

    private static final class CompanionScreen extends Screen {
        private CompanionScreen() {
            super(Component.literal("Adaptive Mob AI Companion"));
        }

        @Override
        protected void init() {
            int x = width / 2 - 100;
            int y = height / 2 - 70;
            addRenderableWidget(Button.builder(Component.literal("Quest HUD: " + (questHud ? "ON" : "OFF")), button -> {
                questHud = !questHud;
                button.setMessage(Component.literal("Quest HUD: " + (questHud ? "ON" : "OFF")));
                save();
            }).bounds(x, y, 200, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Mob tier HUD: " + (tierHud ? "ON" : "OFF")), button -> {
                tierHud = !tierHud;
                button.setMessage(Component.literal("Mob tier HUD: " + (tierHud ? "ON" : "OFF")));
                save();
            }).bounds(x, y + 24, 200, 20).build());
            addCommand(x, y + 48, 98, "Generate quest", "amai quest generate");
            addCommand(x + 102, y + 48, 98, "Quest status", "amai quest status");
            addCommand(x, y + 72, 98, "Claim quest", "amai quest claim");
            addCommand(x + 102, y + 72, 98, "Abandon quest", "amai quest abandon");
            addCommand(x, y + 96, 64, "Info", "amai info");
            addCommand(x + 68, y + 96, 64, "AI stats", "amai stats");
            addCommand(x + 136, y + 96, 64, "Sync", "amai status");
        }

        private void addCommand(int x, int y, int buttonWidth, String label, String command) {
            Button button = Button.builder(Component.literal(label), b -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.getConnection() != null) mc.getConnection().sendCommand(command);
                onClose();
            }).bounds(x, y, buttonWidth, 20).build();
            button.active = Minecraft.getInstance().getConnection() != null;
            addRenderableWidget(button);
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            renderBackground(graphics);
            graphics.drawCenteredString(font, title, width / 2, height / 2 - 96, 0xFFFFFF);
            graphics.drawCenteredString(font, Component.literal(state == null
                    ? "Waiting for a supported server" : "Server connected"), width / 2, height / 2 - 84, 0xAAAAAA);
            super.render(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
