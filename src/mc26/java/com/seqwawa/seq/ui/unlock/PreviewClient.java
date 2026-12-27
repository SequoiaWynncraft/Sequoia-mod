package com.seqwawa.seq.ui.unlock;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.images.ImagePreviews;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;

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
        int symbol = key >= InputConstants.KEY_A && key <= InputConstants.KEY_Z
                ? InputConstants.KEYCODE_A + key - InputConstants.KEY_A : key;
        return new KeyEvent(key, symbol, modifiers, false);
    }

    public static CharacterEvent character(int codepoint) {
        return new CharacterEvent(codepoint);
    }

    public static LevelSettings level(String name, GameType type) {
        return new LevelSettings(name, type,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
    }

    public static void chat(Minecraft mc, Component message) {
        mc.player.sendSystemMessage(message);
    }

    public static void hideHud(Minecraft mc, boolean hide) {
        if (mc.gui.hud.isHidden() != hide) mc.gui.hud.toggle();
    }

    public static ChatScreen hover(Style style, int x, int y) {
        return new ChatScreen("", false) {
            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics) {
                super.extractRenderState(graphics);
                if (!ImagePreviews.hover(graphics, style, x, y) && style.getHoverEvent() instanceof HoverEvent.ShowText text) {
                    graphics.setTooltipForNextFrame(text.value(), x, y);
                }
            }
        };
    }
}
