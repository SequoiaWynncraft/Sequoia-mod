package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import org.junit.jupiter.api.Test;

class TextFieldTest {

    @Test
    void typingAddsToTheEndAndBackspaceTakesTheLastCharacterOff() {
        TextField field = new TextField();
        field.focus();

        assertTrue(field.type("ha"));
        assertTrue(field.type("lo"));
        assertEquals("halo", field.text());
        assertTrue(field.backspace());
        assertEquals("hal", field.text());
    }

    @Test
    void nothingToTypeOrDeleteLeavesTheTextAlone() {
        TextField field = new TextField();
        field.focus();

        assertFalse(field.backspace());
        assertFalse(field.type(""));
        assertFalse(field.type(null));
        assertEquals("", field.text());
    }

    @Test
    void aFieldWithoutFocusIgnoresTypingAndBackspace() {
        TextField field = new TextField();
        field.focus();
        field.type("Notes");
        field.blur();

        assertFalse(field.type("x"));
        assertFalse(field.backspace());
        assertEquals("Notes", field.text());
    }

    @Test
    void focusComesAndGoes() {
        TextField field = new TextField();
        assertFalse(field.focused());

        field.focus();
        assertTrue(field.focused());
        field.blur();
        assertFalse(field.focused());
    }

    @Test
    void backspaceRemovesAnEntireSupplementaryCharacter() {
        TextField field = new TextField();
        field.focus();
        field.type("a🌲");
        assertTrue(field.backspace());
        assertEquals("a", field.text());
    }

    @Test
    void searchKeepsTheFilterOnEnterAndClearsItByMouseOrEscape() {
        var field = new TextField();
        var box = new UiBounds(15, 20, 120, 22);
        var resets = new java.util.concurrent.atomic.AtomicInteger();
        assertTrue(field.searchKey(PreviewClient.key(InputConstants.KEY_F, InputConstants.MOD_CONTROL), resets::incrementAndGet));
        assertTrue(field.type("tna"));
        assertTrue(field.searchKey(PreviewClient.key(InputConstants.KEY_RETURN, 0), resets::incrementAndGet));
        assertFalse(field.focused());
        assertEquals("tna", field.text());
        assertTrue(field.clickSearch(box, new UiPointer(126, 28), resets::incrementAndGet));
        assertEquals("", field.text());
        assertTrue(field.clickSearch(box, new UiPointer(20, 28), resets::incrementAndGet));
        assertTrue(field.type("tcc"));
        assertTrue(field.searchKey(PreviewClient.key(InputConstants.KEY_ESCAPE, 0), resets::incrementAndGet));
        assertEquals("", field.text());
        assertFalse(field.focused());
        assertEquals(2, resets.get());
    }
}
