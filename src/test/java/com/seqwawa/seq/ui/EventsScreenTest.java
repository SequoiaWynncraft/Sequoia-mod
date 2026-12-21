package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.managers.GuildEventsService.State;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.seqwawa.seq.model.GuildEvents.Standing;
import com.seqwawa.seq.model.GuildEvents.You;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventsScreenTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private static Event event(String slug, String status, Instant startsAt, Instant endsAt, Integer rank, String... top) {
        return new Event(slug, slug, "", "https://seqwawa.com/events/" + slug, status, startsAt, endsAt, null, null, "raids",
                null, new Goal("Guild raids", 10L, 100, List.of()),
                rank == null ? null : new You(24L, rank, List.of(new Milestone("a", 25, "Badge", null, false))),
                List.of(top).stream().map(name -> new Standing(name, null, 30)).toList());
    }

    @Test
    void liveEventsComeFirstBySoonestEndThenUpcomingBySoonestStart() {
        List<Event> events = List.of(
                event("later", "upcoming", NOW.plus(Duration.ofDays(5)), null, null),
                event("long", "live", null, NOW.plus(Duration.ofDays(9)), null),
                event("over", "live", null, NOW.minus(Duration.ofMinutes(1)), null),
                event("sooner", "upcoming", NOW.plus(Duration.ofDays(2)), null, null),
                event("short", "live", null, NOW.plus(Duration.ofHours(3)), null));

        assertEquals(List.of("short", "long", "sooner", "later"),
                EventsScreen.ordered(events, NOW).stream().map(Event::slug).toList());
    }

    @Test
    void saysHowLongIsLeftOrUntilItOpens() {
        assertEquals("Ends in 11d 4h",
                EventsScreen.statusLine(event("a", "live", null, NOW.plus(Duration.ofDays(11)).plusSeconds(4 * 3600 + 59), 1), NOW));
        assertEquals("Live", EventsScreen.statusLine(event("a", "live", null, null, 1), NOW));
        assertEquals("Starts in 2h 5m",
                EventsScreen.statusLine(event("a", "upcoming", NOW.plus(Duration.ofMinutes(125)), null, 1), NOW));
        assertEquals("Starts soon", EventsScreen.statusLine(event("a", "upcoming", null, null, 1), NOW));
        assertEquals("No live or upcoming events right now.", EventsScreen.statusLine(State.READY));
    }

    @Test
    void addsYourOwnRowOnlyWhenYouAreOutsideTheListedTop() {
        assertEquals(new Standing("SeqRig", null, 24),
                EventsScreen.ownRow(event("a", "live", null, null, 17, "RigAlder"), "SeqRig"));
        assertNull(EventsScreen.ownRow(event("a", "live", null, null, 1, "seqrig"), "SeqRig"));
        assertNull(EventsScreen.ownRow(event("a", "live", null, null, null, "RigAlder"), "SeqRig"));
    }

    @Test
    void aNarrowCardStacksTheTopListUnderTheProgress() {
        Event event = event("a", "live", null, null, 17, "RigAlder", "RigBirch");

        assertTrue(EventsScreen.cardHeight(event, 300, "SeqRig") > EventsScreen.cardHeight(event, 500, "SeqRig"));
    }

    @Test
    void everyMilestoneAndStandingGetsItsOwnRowOnOnePitch() {
        Event few = event("a", "live", null, null, 17, "RigAlder", "RigBirch");
        Event many = event("a", "live", null, null, 17, "a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l");

        assertEquals(3 + 1 + EventsScreen.BETWEEN + 3, EventsScreen.progressRows(few), "you with one milestone, then the guild");
        assertEquals(1 + 2 + 1, EventsScreen.standingRows(few, "SeqRig"), "a heading, two rows and your own");
        assertEquals(14, EventsScreen.standingRows(many, "SeqRig"));
        assertEquals(0, EventsScreen.standingRows(event("a", "live", null, null, 17), "SeqRig"), "no list, no tile");
        float side = EventsScreen.cardHeight(many, 500, "SeqRig") - EventsScreen.head(many, 500);
        assertEquals(EventsScreen.tile(14), side - 8, "both tiles are as tall as the longer list");
        assertEquals(0f, (EventsScreen.tile(14) - EventsScreen.tile(4)) % EventsScreen.ROW);
    }

    @Test
    void opensOnlySequoiaPagesOverHttps() {
        assertEquals(URI.create("https://seqwawa.com/events/play-the-saviour"),
                EventsScreen.siteLink("https://seqwawa.com/events/play-the-saviour"));
        assertEquals(URI.create("https://dev.seqwawa.com/events/x"), EventsScreen.siteLink("https://dev.seqwawa.com/events/x"));
        assertNull(EventsScreen.siteLink("http://seqwawa.com/events/x"));
        assertNull(EventsScreen.siteLink("https://notseqwawa.com/events/x"));
        assertNull(EventsScreen.siteLink("https://seqwawa.com.example.org/x"));
        assertNull(EventsScreen.siteLink("not a link"));
        assertNull(EventsScreen.siteLink(null));
    }
}
