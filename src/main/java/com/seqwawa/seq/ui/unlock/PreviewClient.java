package com.seqwawa.seq.ui.unlock;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;

public final class PreviewClient {
    private static final long RUNNING = Long.MIN_VALUE;

    private static volatile long held = RUNNING;
    private static volatile long ahead;
    private static volatile boolean clockRead;
    public static volatile boolean pressed;
    public static volatile int keys;

    public static long nanos() {
        clockRead = true;
        long frozen = held;
        return frozen == RUNNING ? System.nanoTime() + ahead : frozen;
    }

    public static boolean clockRead() {
        return clockRead;
    }

    public static void holdClock(long nanos) {
        held = nanos;
    }

    public static void releaseClock() {
        long frozen = held;
        if (frozen == RUNNING) return;
        ahead = frozen - System.nanoTime();
        held = RUNNING;
    }

    public static KeyEvent key(int key, int modifiers) {
        return new KeyEvent(key, 0, modifiers);
    }

    public static CharacterEvent character(int codepoint) {
        return new CharacterEvent(codepoint, 0);
    }

    public static LevelSettings level(String name, GameType type) {
        return new LevelSettings(name, type, false, Difficulty.PEACEFUL, true,
                new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
    }

    public static void chat(Minecraft mc, Component message) {
        mc.gui.getChat().addMessage(message);
    }

    public static void hideHud(Minecraft mc, boolean hide) {
        mc.options.hideGui = hide;
    }

    public static ChatScreen hover(Style style, int x, int y) {
        return new ChatScreen("", false) {
            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                super.render(graphics, mouseX, mouseY, delta);
                graphics.renderComponentHoverEffect(font, style, x, y);
            }
        };
    }
}
