package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;

import com.seqwawa.seq.map.MapDisplayMode;
import org.junit.jupiter.api.Test;

class WorldMapLayoutTest {
    @Test
    void narrowViewsSwapPanelsAndLeaveTheMapAndButtonsReachable() {
        for (int width : new int[] {320, 427, 533, 640, 729}) {
            for (boolean open : new boolean[] {false, true}) {
                var layout = WorldMapLayout.fit(width, 300, true, open);
                assertEquals(open, layout.showInsights());
                assertEquals(!open, layout.showFilters());
                assertTrue(layout.map().width() >= width - WorldMapLayout.INSIGHTS_WIDTH);
                assertTrue(layout.insights().width() == 0 || layout.insights().right() <= layout.map().x());
                assertTrue(WorldMapLayout.MODE.right() < layout.toggle().x());
                assertTrue(layout.toggle().right() < layout.map().x());
                assertTrue(layout.map().contains(layout.close().centerX(), layout.close().centerY()));
            }
        }
    }

    @Test
    void wideViewsRespectTheSavedPreferenceRegardlessOfCompactSelection() {
        for (boolean compact : new boolean[] {false, true}) {
            var both = WorldMapLayout.fit(800, 450, true, compact);
            assertTrue(both.showFilters() && both.showInsights());
            assertEquals(both.map().right(), both.insights().x());
            assertTrue(both.insights().contains(both.toggle().centerX(), both.toggle().centerY()));
            var filters = WorldMapLayout.fit(800, 450, false, compact);
            assertFalse(filters.showInsights());
            assertEquals(800, filters.map().right());
            assertTrue(filters.toggle().right() < filters.map().x());
        }
    }

    @Test
    void optionRowsMatchTheOpenModeMenu() {
        var mode = WorldMapLayout.MODE;
        float x = mode.centerX();
        assertTrue(WorldMapLayout.overMode(x, mode.centerY(), false));
        assertEquals(-1, WorldMapLayout.optionAt(x, mode.centerY()));
        for (var item : MapDisplayMode.values()) {
            float y = mode.bottom() + mode.height() * (item.ordinal() + .5f);
            assertEquals(item.ordinal(), WorldMapLayout.optionAt(x, y));
            assertTrue(WorldMapLayout.overMode(x, y, true));
            assertFalse(WorldMapLayout.overMode(x, y, false));
        }
        assertEquals(-1, WorldMapLayout.optionAt(x, mode.bottom() + mode.height() * MapDisplayMode.values().length));
    }
}
