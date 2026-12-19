package com.seqwawa.seq.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.client.input.CharacterEvent;
import org.junit.jupiter.api.Test;

class TextInputHelperTest {
    @Test
    void usesTranslatedCharacterInsteadOfPhysicalKeyCode() {
        assertEquals("a", TextInputHelper.getTypedText(new CharacterEvent('a')));
        assertEquals("q", TextInputHelper.getTypedText(new CharacterEvent('q')));
        assertEquals("é", TextInputHelper.getTypedText(new CharacterEvent('é')));
    }

    @Test
    void acceptsComposedTextAndRejectsControlCharacters() {
        assertNull(TextInputHelper.getTypedText(new CharacterEvent(7)));
        assertEquals("@", TextInputHelper.getTypedText(new CharacterEvent('@')));
    }
}
