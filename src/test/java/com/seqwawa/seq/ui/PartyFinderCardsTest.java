package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class PartyFinderCardsTest {
    @Test
    void pickOneRaidCombineSeveralAndRestoreAll() {
        var filter = new PartyFinderScreen.RaidFilter();
        var mixed = List.of("Nest of the Grootslangs", "The Nameless Anomaly");
        var nexus = List.of("Nexus of Light");
        filter.toggle(4);
        assertTrue(filter.matches(mixed));
        assertFalse(filter.matches(nexus));
        filter.toggle(2);
        assertTrue(filter.matches(mixed));
        assertTrue(filter.matches(nexus));
        filter.toggle(4);
        assertFalse(filter.matches(mixed));
        filter.toggle(0);
        assertTrue(filter.matches(mixed));
        assertTrue(filter.checked(0));
        filter.toggle(2);
        filter.toggle(2);
        assertTrue(filter.matches(mixed));
        assertTrue(filter.checked(0));
    }

    @Test
    void raidChoicesStayReachableInShortWindows() {
        var trigger = new UiBounds(320, 39, 70, 22);
        for (int height : List.of(150, 240, 450)) {
            var menu = PartyFinderScreen.raidMenu(trigger, height);
            assertTrue(menu.x() >= SequoiaSidebarNavigation.WIDTH);
            assertTrue(menu.y() >= 0);
            assertTrue(menu.bottom() <= height);
            assertTrue(menu.height() >= 7 * 14);
        }
    }
}
