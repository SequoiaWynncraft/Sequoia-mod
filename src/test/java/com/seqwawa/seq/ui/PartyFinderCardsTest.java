package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PartyFinderCardsTest {

    @Test
    void aSwingingFilterChipIsHitWhereItIsDrawn() {
        UiBounds bounds = new UiBounds(0, 0, 40, 10);
        PartyFinderScreen.TagChip upright = new PartyFinderScreen.TagChip("NOG", bounds, 0);
        PartyFinderScreen.TagChip turned = new PartyFinderScreen.TagChip("NOG", bounds, 90);

        assertTrue(upright.contains(new UiPointer(35, 5)));
        assertFalse(turned.contains(new UiPointer(35, 5)), "the chip's end has swung away");
        assertTrue(turned.contains(new UiPointer(20, 20)), "and hangs below its centre");
    }
}
