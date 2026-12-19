package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class GatheringSearchTest {
    @Test
    void exactMatchBeatsPrefixAndSubstringAndUpdatesAfterEditing() {
        var search = new GatheringSearch(GatheringSearch.Field.RESOURCE,
                List.of(GatheringSearch.ALL, "DARK", "GOLDEN", "OLD GOLD", "GOLD"));
        search.type("gOlD");
        assertEquals("GOLD", search.current());
        search.edit(GLFW_KEY_DOWN, 2);
        search.edit(GLFW_KEY_DOWN, 2);
        assertEquals("GOLDEN", search.current());
        search.edit(GLFW_KEY_DOWN, 2);
        assertEquals("OLD GOLD", search.current());
        search.type("🪓");
        assertNull(search.current());
        search.edit(GLFW_KEY_BACKSPACE, 2);
        assertEquals("GOLD", search.current());
        search.edit(GLFW_KEY_DELETE, 2);
        assertEquals(GatheringSearch.ALL, search.current());
    }

    @Test
    void compactPopupOpensUpAndKeyboardAndMouseAgreeAfterScrolling() {
        var search = new GatheringSearch(GatheringSearch.Field.TERRITORY, List.of("A", "B", "C", "D", "E"));
        var popup = search.popup(150, 200);
        assertTrue(popup.y() >= MapSidebar.PANEL_TOP);
        assertEquals(150, popup.y() + popup.rows() * DropdownMenu.ROW_HEIGHT);
        assertFalse(search.contains(popup, 20, 150));
        for (int i = 0; i < 5; i++) search.edit(GLFW_KEY_DOWN, popup.rows());
        assertEquals("E", search.current());
        assertEquals(search.current(), search.at(popup, 20, 149));
        search.scroll(popup, 1);
        assertEquals(search.current(), search.at(popup, 20, popup.y()));
        search.setOptions(List.of());
        assertNull(search.current());
    }
}
