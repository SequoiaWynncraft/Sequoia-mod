package com.seqwawa.seq.utils;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLMouse;

public final class TextInputHelper {
    private TextInputHelper() {}

    public static boolean isFind(KeyEvent event) {
        return event.shortcutKey() == InputConstants.KEYCODE_F
                && (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
    }

    public static boolean leftMouseDown(Minecraft minecraft) {
        return (SDLMouse.SDL_GetMouseState(null, null) & SDLMouse.SDL_BUTTON_LMASK) != 0;
    }

    public static String getTypedText(CharacterEvent characterEvent) {
        if (characterEvent == null
                || !characterEvent.isAllowedChatCharacter()) {
            return null;
        }
        String typedText = characterEvent.codepointAsString();
        return typedText.isEmpty() ? null : typedText;
    }
}
