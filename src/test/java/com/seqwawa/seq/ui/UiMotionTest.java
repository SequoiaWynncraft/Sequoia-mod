package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.ui.unlock.PreviewClient;
import java.awt.Color;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UiMotionTest {
    private long now;

    @BeforeEach
    void start() {
        UiMotion.setting().setValue(true);
        advance(0);
    }

    @AfterEach
    void stop() {
        UiMotion.setting().setValue(false);
        PreviewClient.releaseClock();
    }

    private void advance(int millis) {
        now += millis * 1_000_000L;
        PreviewClient.holdClock(now + 1);
        UiMotion.nextFrame();
    }

    @Test
    void aControlStartsWhereItIsAndThenMoves() {
        assertEquals(1, UiMotion.toward("a", 1, 100));
        assertEquals(1, UiMotion.toward("a", 0, 100));
        advance(50);
        float half = UiMotion.toward("a", 0, 100);
        assertTrue(half > 0 && half < 1);
        advance(60);
        assertEquals(0, UiMotion.toward("a", 0, 100));
    }

    @Test
    void somethingThatLeftTheScreenOpensAgain() {
        assertEquals(0, UiMotion.appear("b", 100));
        advance(100);
        assertEquals(1, UiMotion.appear("b", 100));
        advance(900);
        assertEquals(1, UiMotion.appear("b", 100), "a slow frame does not close it");
        for (int i = 0; i < 5; i++) advance(1);
        assertEquals(0, UiMotion.appear("b", 100));
    }

    @Test
    void colorsKeepTheirTransparency() {
        Color clear = new Color(10, 20, 30, 0), solid = new Color(110, 120, 130, 200);
        assertEquals(clear, UiMotion.tint("c", clear, 100));
        UiMotion.tint("c", solid, 100);
        advance(30);
        Color between = UiMotion.tint("c", solid, 100);
        assertTrue(between.getAlpha() > 0 && between.getAlpha() < 200);
        advance(100);
        assertEquals(solid, UiMotion.tint("c", solid, 100));
    }

    @Test
    void scrollingMovesAtOnceAndCarriesNothingToTheControlThatLandsThere() {
        var scroll = new ScrollPane();
        scroll.setMax(500);
        UiMotion.toward(UiMotion.spot("row", 10, 40), 1, 100);
        scroll.scrollBy(100);
        assertEquals(100, scroll.offset());
        advance(5);
        assertEquals(0, UiMotion.toward(UiMotion.spot("row", 10, 40), 0, 100));
    }

    @Test
    void turnedOffEverythingIsInstant() {
        UiMotion.toward("d", 0, 100);
        UiMotion.setting().setValue(false);
        assertEquals(1, UiMotion.toward("d", 1, 100));
        assertEquals(1, UiMotion.appear("e", 100));
    }
}
