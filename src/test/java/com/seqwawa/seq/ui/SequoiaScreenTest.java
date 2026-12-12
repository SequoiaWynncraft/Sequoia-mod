package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class SequoiaScreenTest {
    @Test
    void everyDestinationHasOneVisibleTargetAfterEachResize() {
        Home home = new Home();
        var destinations = SequoiaSidebarNavigation.mainMenuDestinations();
        for (int height : new int[]{160, 240, 300, 450, 540, 720}) {
            float width = height * 16f / 9;
            var rows = home.fit(width, height).getRows();
            float bottom = 0;
            for (int i = 0; i < destinations.size(); i++) {
                UiBounds box = rows.get(i);
                assertTrue(box.y() > bottom && box.bottom() <= height && box.right() <= width);
                assertNull(home.hit(new UiPointer(box.centerX(), (bottom + box.y()) / 2)));
                assertEquals(destinations.get(i), home.hit(new UiPointer(box.centerX(), box.centerY())));
                bottom = box.bottom();
            }
        }
        home.fit(0, 0);
        assertNull(home.hit(UiPointer.ORIGIN));
    }

    @Test
    void keyboardWrapsAndMovingThePointerReturnsControlToTheMouse() {
        var menu = new UiMenu<>(List.of("one", "two"));
        var pointer = new UiPointer(15, 5);
        var bounds = List.of(new UiBounds(0, 0, 20, 10), new UiBounds(0, 12, 20, 10));
        assertEquals("one", menu.highlight(pointer, bounds::get));
        menu.move(true);
        assertEquals("two", menu.highlight(pointer, bounds::get));
        menu.move(false);
        assertEquals("one", menu.focused());
        assertEquals("two", menu.highlight(new UiPointer(15, 15), bounds::get));
        assertNull(menu.focused());
    }
}
