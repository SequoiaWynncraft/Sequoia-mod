package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.GoalMilestone;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class GuildEventsContractTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    static final String ANSWER = """
            { "events": [ {
              "slug": "play-the-saviour", "name": "Play the Saviour", "tagline": "5,000 runs before the new year",
              "url": "https://seqwawa.com/events/play-the-saviour",
              "status": "live", "startsAt": "2026-12-18T18:00:00.000Z", "endsAt": "2027-01-01T18:00:00.000Z",
              "theme": { "sky": ["#0e0f22", "#1c1a3c"], "accent": "#f5c542", "accentSecondary": "#ffe7a3", "star": "#fde7a0" },
              "iconUrl": "https://api.seqwawa.com/assets/raid-icons/raid_icon_nol_transparent.png",
              "unit": "raids",
              "raid": "Orphion's Nexus of Light",
              "goal": { "label": "NoL Completions", "current": 312, "target": 5000,
                        "milestones": [ { "at": 5000, "unlock": "Saviour title", "label": null },
                                        { "at": 2500, "unlock": "Halfway emote", "label": "Halfway" } ] },
              "you": { "count": 24, "rank": 17,
                       "milestones": [ { "id": "b", "at": 75, "unlock": "Silver NoL badge + 32 LE", "reached": false },
                                       { "id": "a", "at": 25, "unlock": "Bronze NoL badge + 16 LE", "leaf": 500, "reached": false } ] },
              "top": [ { "username": "RigAlder", "uuid": "00000000-0000-4000-8000-000000000001", "count": 93 },
                       { "username": "RigBirch", "uuid": "00000000-0000-4000-8000-000000000002", "count": 24 } ]
            }, {
              "slug": "any-raid", "name": "Any raid", "tagline": "", "url": "https://seqwawa.com/events/any-raid",
              "status": "live", "startsAt": null, "endsAt": null,
              "theme": { "sky": ["#000000", "#111111"], "accent": "#ffffff", "accentSecondary": "#eeeeee", "star": "#ffffff" },
              "iconUrl": null, "unit": "raids", "raid": null,
              "goal": { "label": "Guild raids", "current": null, "target": 100, "milestones": [] },
              "you": null, "top": []
            }, {
              "slug": "wars", "name": "War week", "status": "live", "unit": "war points", "raid": null, "goal": null,
              "you": null, "top": []
            }, {
              "slug": "soon", "name": "Soon", "status": "upcoming", "startsAt": "2026-12-25T18:00:00Z",
              "unit": "raids", "raid": "The Canyon Colossus", "goal": null, "you": null, "top": []
            } ] }
            """;

    private static GuildEvents parsed() {
        return ApiClient.newGson().fromJson(ANSWER, GuildEvents.class);
    }

    @Test
    void readsTheSiteAnswerFieldForField() {
        Event event = parsed().event("play-the-saviour");

        assertEquals("Play the Saviour", event.name());
        assertEquals("https://seqwawa.com/events/play-the-saviour", event.url());
        assertEquals(Instant.parse("2026-12-18T18:00:00Z"), event.startsAt());
        assertEquals(Instant.parse("2027-01-01T18:00:00Z"), event.endsAt());
        assertEquals(List.of("#0e0f22", "#1c1a3c"), event.theme().sky());
        assertEquals("#f5c542", event.theme().accent());
        assertEquals("Orphion's Nexus of Light", event.raid());
        assertEquals(312L, event.goal().current());
        assertEquals(5000, event.goal().target());
        assertEquals(List.of(2500L, 5000L), event.goal().milestones().stream().map(GoalMilestone::at).toList());
        assertEquals(24, event.you().count());
        assertEquals(17, event.you().rank());
        assertEquals(List.of("a", "b"), event.you().milestones().stream().map(Milestone::id).toList());
        assertEquals(500L, event.you().milestones().getFirst().leaf());
        assertNull(event.you().milestones().get(1).leaf());
        assertEquals(93, event.top().getFirst().count());
    }

    @Test
    void whatTheSiteLeavesOutStaysEmpty() {
        Event any = parsed().event("any-raid");

        assertNull(any.raid());
        assertNull(any.you());
        assertNull(any.goal().current());
        assertNull(any.endsAt());
        assertTrue(any.live(NOW));
        assertEquals(List.of(), any.top());
        assertEquals(4, parsed().events().size());
        assertEquals(List.of(), ApiClient.newGson().fromJson("{}", GuildEvents.class).events());
    }

    @Test
    void aCompletionCountsForTheEventsThatNameItsRaid() {
        GuildEvents events = parsed();

        assertTrue(events.event("play-the-saviour").countsRaid("Orphion's Nexus of Light", NOW));
        assertTrue(events.event("play-the-saviour").countsRaid("The Orphion's Nexus of Light", NOW));
        assertFalse(events.event("play-the-saviour").countsRaid("The Canyon Colossus", NOW));
        assertTrue(events.event("any-raid").countsRaid("The Canyon Colossus", NOW));
        assertFalse(events.event("wars").countsRaid("The Canyon Colossus", NOW));
        assertFalse(events.event("soon").countsRaid("The Canyon Colossus", NOW));
        assertTrue(events.event("soon").upcoming(NOW));
        assertTrue(events.event("soon").countsRaid("The Canyon Colossus", Instant.parse("2026-12-25T18:00:00Z")));
        assertFalse(events.event("soon").upcoming(Instant.parse("2026-12-25T18:00:00Z")));
        assertFalse(events.event("play-the-saviour").countsRaid("Orphion's Nexus of Light",
                Instant.parse("2027-01-01T18:00:00Z")));
    }

    @Test
    void plusOneRaisesTheGuildThePlayerAndTheirRow() {
        Event before = parsed().event("play-the-saviour");
        Event after = before.plusOne("rigbirch");

        assertEquals(313L, after.goal().current());
        assertEquals(25, after.you().count());
        assertTrue(after.you().milestones().getFirst().reached());
        assertFalse(after.you().milestones().get(1).reached());
        assertEquals(25, after.top().get(1).count());
        assertEquals(List.of("a"), before.you().crossed(after.you()).stream().map(Milestone::id).toList());
        assertEquals(List.of(), before.goal().crossed(after.goal()));
        assertEquals(75, after.you().next().at());
        assertEquals(25, after.you().reachedBefore());
    }

    @Test
    void anUpcomingEventWithNoCountsYetReadsAsZero() {
        Event soon = ApiClient.newGson().fromJson("""
                { "events": [ { "slug": "soon", "name": "Soon", "status": "upcoming", "startsAt": "2026-12-25T18:00:00Z",
                  "unit": "raids", "raid": null,
                  "goal": { "label": "Guild raids", "current": null, "target": 100, "milestones": [] },
                  "you": { "count": null, "rank": null, "milestones": [ { "id": "a", "at": 5, "unlock": "Badge" } ] },
                  "top": [] } ] }
                """, GuildEvents.class).event("soon");

        assertNull(soon.goal().current());
        assertEquals(0, soon.you().count());
        assertEquals(0L, soon.fromZero().goal().current());
        assertEquals(0L, soon.yourCountOnSite());
        assertNull(parsed().event("any-raid").fromZero().goal().current());
        assertNull(parsed().event("any-raid").yourCountOnSite());
    }

    @Test
    void plusOneLeavesAnUnknownGuildCountUnknown() {
        Event after = parsed().event("any-raid").plusOne("RigBirch");

        assertNull(after.goal().current());
        assertNull(after.you());
    }

    @Test
    void asksTheSiteWithTheBearerTokenAndAFreshOneWhenItIsRefused() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        site.createContext("/api/events/active", exchange -> {
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            asked.add(String.valueOf(authorization));
            byte[] body = ("Bearer stale".equals(authorization) ? "{}" : ANSWER).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders("Bearer stale".equals(authorization) ? 401 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        site.start();
        try {
            ApiClient client = new ApiClient("http://127.0.0.1:1",
                    "http://127.0.0.1:" + site.getAddress().getPort() + "/api/events/active", () -> true,
                    Duration.ofSeconds(5));

            GuildEvents signedIn = client.getGuildEvents(
                    fresh -> CompletableFuture.completedFuture(fresh ? "fresh" : "stale")).get(5, TimeUnit.SECONDS);
            GuildEvents anonymous = client.getGuildEvents(null).get(5, TimeUnit.SECONDS);

            assertEquals(List.of("Bearer stale", "Bearer fresh", "null"), asked);
            assertEquals(4, signedIn.events().size());
            assertEquals(4, anonymous.events().size());
        } finally {
            site.stop(0);
        }
    }

    @Test
    void theRigFixturesAreShapedLikeTheSiteAnswer() throws Exception {
        try (var files = Files.list(Path.of("scripts", "events-rig"))) {
            for (Path file : files.toList()) {
                String body = Files.readString(file).replaceAll("@now[+-][^@]+@", "2026-12-20T12:00:00Z");
                GuildEvents events = ApiClient.newGson().fromJson(body, GuildEvents.class);
                assertFalse(events.events().isEmpty(), file.toString());
                for (Event event : events.events()) {
                    assertNotNull(event.theme(), file.toString());
                    assertNotNull(event.goal(), file.toString());
                    assertTrue(event.top().size() <= 10, file.toString());
                }
            }
        }
    }
}
