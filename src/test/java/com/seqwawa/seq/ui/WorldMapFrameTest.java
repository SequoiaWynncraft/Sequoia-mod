package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.seqwawa.seq.map.MapViewport;
import org.junit.jupiter.api.Test;

class WorldMapFrameTest {
    @Test
    void tooltipsStayInsideMapWhenInsightsAreExpandedOrCollapsed() {
        assertEquals(512, frame(520, 700, 740, 100).tooltipBounds(230, 8).x());
        assertEquals(734, frame(742, 700, 960, 100).tooltipBounds(230, 8).x());
    }

    @Test
    void narrowMapFitsTheTooltipBetweenSidebarsAndFlipsItAboveTheBottomEdge() {
        var box = frame(100, 300, 320, 294).tooltipBounds(230, 8);
        assertEquals(238, box.x());
        assertEquals(322, box.right());
        assertTrue(box.bottom() < 294);
    }

    @Test
    void shortIngredientMapKeepsThePointerAndFocusBannerClear() {
        for (int x : new int[]{240, 380, 520}) {
            var box = frame(300, 120, x, 69).tooltipBounds(250, 58);
            assertTrue(box.width() > 0 && box.x() >= 238 && box.right() <= 522);
            assertTrue(box.y() >= 58 && box.bottom() <= 112);
            assertFalse(box.contains(x, 69));
        }
    }

    private WorldMapFrame frame(float mapWidth, float height, float mouseX, float mouseY) {
        return new WorldMapFrame(1000, height, mouseX, mouseY,
                new MapViewport(0, 0, 1, 230, 0, mapWidth, height), false);
    }
}
