package com.seqwawa.seq.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.CharacterEvent;
import org.junit.jupiter.api.Test;

class TextInputHelperTest {
    @Test
    void usesTranslatedCharacterInsteadOfPhysicalKeyCode() {
        assertEquals("a", TextInputHelper.getTypedText(new CharacterEvent('a', 0)));
        assertEquals("q", TextInputHelper.getTypedText(new CharacterEvent('q', 0)));
        assertEquals("é", TextInputHelper.getTypedText(new CharacterEvent('é', 0)));
    }

    @Test
    void ignoresShortcutCharactersButAllowsAltGrText() {
        assertNull(TextInputHelper.getTypedText(new CharacterEvent('v', InputConstants.MOD_CONTROL)));
        assertNull(TextInputHelper.getTypedText(new CharacterEvent('v', InputConstants.MOD_SUPER)));
        assertEquals(
                "@",
                TextInputHelper.getTypedText(
                        new CharacterEvent('@', InputConstants.MOD_CONTROL | InputConstants.MOD_ALT)));
    }
}
