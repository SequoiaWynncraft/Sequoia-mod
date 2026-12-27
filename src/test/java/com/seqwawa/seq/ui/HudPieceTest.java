package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.config.Setting;
import org.junit.jupiter.api.Test;

class HudPieceTest {
    private final Setting.IntSetting percent = new Setting.IntSetting("size", "test", 100, 25, 400, 5);
    private final HudPiece.Knob knob = new HudPiece.Knob("Size", "%", percent, 10, 25, 400);

    @Test
    void aCornerCanBePulledSmoothlyBetweenTheSizesThatCanBeSaved() {
        assertEquals(1, knob.set(150));
        assertEquals(150, percent.getValue());
        float between = knob.set(152);
        assertEquals(150, percent.getValue());
        assertEquals(152, percent.getValue() * between, 0.01, "what is drawn follows the pointer exactly");
        knob.set(153);
        assertEquals(155, percent.getValue());
    }

    @Test
    void aSizeStopsAtItsLimits() {
        assertEquals(1, knob.set(9_000));
        assertEquals(400, percent.getValue());
        assertFalse(knob.turns(1));
        assertTrue(knob.turns(-1));
        knob.set(1);
        assertEquals(25, percent.getValue());
        knob.turn(-1);
        assertEquals(25, percent.getValue());
    }

    @Test
    void steppingLandsOnRoundNumbers() {
        percent.setValue(133);
        knob.turn(1);
        assertEquals(140, percent.getValue());
        knob.turn(1);
        assertEquals(150, percent.getValue());
        percent.setValue(133);
        knob.turn(-1);
        assertEquals(130, percent.getValue());
    }
}
