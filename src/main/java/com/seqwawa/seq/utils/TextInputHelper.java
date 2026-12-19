package com.seqwawa.seq.utils;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

public final class TextInputHelper {
    private TextInputHelper() {}

    public static boolean isFind(KeyEvent event) {
        return event.key() == InputConstants.KEY_F
                && (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
    }

    public static boolean leftMouseDown(Minecraft minecraft) {
        return GLFW.glfwGetMouseButton(minecraft.getWindow().handle(), InputConstants.MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    public static String getTypedText(CharacterEvent characterEvent) {
        if (characterEvent == null
                || isShortcutModified(characterEvent)
                || !characterEvent.isAllowedChatCharacter()) {
            return null;
        }
        String typedText = characterEvent.codepointAsString();
        return typedText.isEmpty() ? null : typedText;
    }

    private static boolean isShortcutModified(CharacterEvent characterEvent) {
        int modifiers = characterEvent.modifiers();
        boolean superDown = (modifiers & InputConstants.MOD_SUPER) != 0;
        boolean controlDown = (modifiers & InputConstants.MOD_CONTROL) != 0;
        boolean altDown = (modifiers & InputConstants.MOD_ALT) != 0;
        return superDown || controlDown && !altDown;
    }
}
