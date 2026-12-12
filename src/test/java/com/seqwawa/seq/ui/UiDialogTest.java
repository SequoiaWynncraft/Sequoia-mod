package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UiDialogTest {
    @Test
    void theSameButtonIsClickableAfterShrinkingAndRecenteringTheDialog() {
        var submit = new UiBounds(110, 256, 80, 24);
        var full = new UiDialog(new UiBounds(140, 0, 660, 450), 300, 294);
        var compact = new UiDialog(new UiBounds(140, 0, 287, 240), 300, 294);

        assertTrue(submit.contains(full.local(new UiPointer(470, 346))));
        assertTrue(submit.contains(compact.local(new UiPointer(284, 210))));
        assertFalse(submit.contains(compact.local(new UiPointer(284, 232))));
        assertFalse(submit.contains(compact.local(new UiPointer(470, 346))));
    }
}
