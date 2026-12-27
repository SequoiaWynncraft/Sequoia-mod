package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.seqwawa.seq.model.GuildEvents.You;
import com.seqwawa.seq.ui.EventCounterHudRenderer.Row;
import com.seqwawa.seq.ui.unlock.EventCard;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventCounterHudRendererTest {
    private static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");

    private static Event event(String slug, String status, Instant startsAt, Instant endsAt, Long guild, Long mine) {
        You you = mine == null ? null : new You(mine, null, List.of(
                new Milestone("a", 75, "Silver badge", null, mine >= 75), new Milestone("b", 300, "Diamond badge", null, mine >= 300)));
        return new Event(slug, slug, "", null, status, startsAt, endsAt, null, null, "raids", "Nest of the Grootslangs",
                new Goal("NotG Completions", guild, 5000, List.of()), you, List.of());
    }

    private static Event live(Long guild, Long mine) {
        return event("nest", "live", NOW.minus(Duration.ofDays(2)), NOW.plus(Duration.ofDays(5)), guild, mine);
    }

    private static List<String> shown(Event... events) {
        return EventCounterHudRenderer.rows(new GuildEvents(List.of(events)), NOW).stream()
                .map(row -> row.goal() == null ? row.count() : row.count() + " " + row.goal()).toList();
    }

    @Test
    void yourCountRunsToYourNextMilestone() {
        assertEquals(List.of("0 / 75"), shown(live(312L, 0L)));
        assertEquals(List.of("74 / 75"), shown(live(312L, 74L)));
        assertEquals(List.of("75 / 300"), shown(live(312L, 75L)));
        assertEquals(List.of("122 / 300"), shown(live(null, 122L)));
    }

    @Test
    void withEveryMilestoneReachedTheCountStandsAlone() {
        assertEquals(List.of("300"), shown(live(312L, 300L)));
        assertEquals(List.of("1,204"), shown(live(312L, 1_204L)));
    }

    @Test
    void withoutYourOwnCountTheGuildsRunsToItsGoal() {
        assertEquals(List.of("2,497 / 5,000"), shown(live(2_497L, null)));
    }

    @Test
    void nothingShowsWithoutALiveEventOrWithoutCounts() {
        Instant soon = NOW.plus(Duration.ofHours(1)), before = NOW.minus(Duration.ofHours(1));
        assertEquals(List.of(), shown());
        assertEquals(List.of(), shown(live(null, null)));
        assertEquals(List.of(), shown(event("next", "upcoming", soon, soon.plusSeconds(60), 0L, 0L)));
        assertEquals(List.of(), shown(event("last", "live", before.minusSeconds(60), before, 312L, 122L)));
        assertEquals(List.of(), shown(event("last", "ended", before.minusSeconds(60), before, 312L, 122L)));
        assertEquals(List.of("0 / 75"), shown(event("now", "upcoming", before, soon, 0L, 0L)), "it started since the last read");
    }

    @Test
    void eachLiveEventGetsARowUpToThree() {
        Event uncounted = live(null, null);
        assertEquals(List.of("1 / 75", "80 / 300", "2 / 5,000"),
                shown(uncounted, live(9L, 1L), live(9L, 80L), live(2L, null), live(9L, 4L)));
    }

    @Test
    void theNumbersAreTheOnesOnTheCardAfterARaid() {
        for (Event before : List.of(live(312L, 122L), live(312L, 300L), live(312L, null))) {
            Event after = before.plusOne("SeqRig");
            EventCard.Bar card = EventCard.of(before, after).main();
            Row row = EventCounterHudRenderer.rows(new GuildEvents(List.of(after)), NOW).getFirst();
            assertEquals(UnlockPopup.formatCount(card.to()), row.count());
            assertEquals(card.goal(), row.goal());
        }
    }

    @Test
    void itIsOffUntilSomeoneTurnsItOn() {
        Setting.BooleanSetting setting = EventCounterHudRenderer.createEnabledSetting();
        assertFalse(setting.getValue());
        assertEquals("events", setting.getCategory());
        assertTrue(setting.isVisible());
    }

    @Test
    void itStartsAtTheTopRightClearOfTheQueueTimersAndTheFirstPopup() {
        SeqClient.eventCounterXSetting = new Setting.FloatSetting("x", "e", 1, 0, 1, 0.001f);
        SeqClient.eventCounterYSetting = new Setting.FloatSetting("y", "e", EventCounterHudRenderer.START_Y, 0, 1, 0.001f);
        float timers = 7 + 9 + 5 * WarTerritoryQueueHudRenderer.rowHeight(9);
        assertNull(SeqClient.leafPopupXSetting);
        for (float[] screen : new float[][] {{640, 360}, {960, 540}, {1280, 720}, {1920, 1080}}) {
            for (int rows = 1; rows <= EventCounterHudRenderer.MOST_ROWS; rows++) {
                UiBounds box = EventCounterHudRenderer.place(90, 6 + 18 * rows, screen[0], screen[1]);
                assertEquals(screen[0] - 7, box.right());
                assertTrue(box.y() > timers, screen[1] + " " + rows);
                assertTrue(box.bottom() < screen[1] / 2, screen[1] + " " + rows);
            }
        }
        SeqClient.eventCounterXSetting = SeqClient.eventCounterYSetting = null;
    }
}
