package com.seqwawa.seq.ui;

import static com.seqwawa.seq.ui.SequoiaSidebarNavigation.Destination.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SequoiaSidebarNavigationTest {
    @Test
    void navigationAndProfileShareTargetsAtBothUiScales() {
        for (boolean authorized : new boolean[] {false, true}) {
            var items = SequoiaSidebarNavigation.destinations(authorized);
            for (float height : new float[] {150, 200, 240, 300, 360, 450, 540, 720}) {
                for (boolean scores : new boolean[] {false, true}) {
                    var menu = MenuSidebar.fit(height, items.size(), true, scores);
                    float last = 0;
                    for (int i = 0; i < items.size(); i++) {
                        UiBounds row = menu.row(i);
                        assertTrue(row.y() > last && row.height() >= 10);
                        assertEquals(items.get(i), SequoiaSidebarNavigation.destinationAt(menu, items,
                                new UiPointer(row.centerX(), row.centerY())));
                        assertEquals(i, menu.rowAt(new UiPointer(row.right(), row.bottom())));
                        assertEquals(-1, menu.rowAt(new UiPointer(row.centerX(), row.y() - .5f)));
                        assertEquals(-1, menu.rowAt(new UiPointer(150, row.centerY())));
                        last = row.bottom();
                    }
                    assertTrue(last < menu.leaderboard().y());
                    assertTrue(menu.leaderboard().bottom() <= menu.profile().y());
                    if (height >= 240 && scores) assertTrue(menu.leaderboard().height() >= PrincessLeaderboardPanel.MIN_HEIGHT);
                    assertTrue(menu.profile().bottom() <= height);
                    if (height >= 240 && !scores || height >= 360) {
                        var profile = menu.profile();
                        assertEquals(QUESTS, SequoiaSidebarNavigation.destinationAt(menu, items,
                                new UiPointer(profile.centerX(), profile.centerY())));
                    }
                }
            }
        }
    }

    @Test
    void warPlannerLeavesTheListOnlyForAPlayerTheServerRefuses() {
        assertEquals(
                List.of(PARTY_FINDER, SETTINGS, ACHIEVEMENTS, CONNECTION, EVENTS, INGREDIENTS, MAP, MEMBERS, QUESTS, GITHUB),
                SequoiaSidebarNavigation.destinations(false));
        assertEquals(
                List.of(PARTY_FINDER, SETTINGS, ACHIEVEMENTS, CONNECTION, EVENTS, INGREDIENTS, MAP, MEMBERS, QUESTS, WAR, GITHUB),
                SequoiaSidebarNavigation.destinations(true));
    }

    @Test
    void allMenusStartWithPartyFinderAndSettingsThenUseAlphabeticalOrderWithGithubLast() {
        Stream.of(SequoiaSidebarNavigation.destinations(false),
                SequoiaSidebarNavigation.destinations(true)).forEach(destinations -> {
            assertEquals(PARTY_FINDER, destinations.getFirst());
            assertEquals(SETTINGS, destinations.get(1));
            if (destinations.contains(GITHUB)) assertEquals(GITHUB, destinations.getLast());

            List<String> labels = destinations.stream()
                    .skip(2)
                    .filter(destination -> destination != GITHUB)
                    .map(SequoiaSidebarNavigation.Destination::label)
                    .toList();

            assertEquals(labels.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), labels);
        });
    }
}
