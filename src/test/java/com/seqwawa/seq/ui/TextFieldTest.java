package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
