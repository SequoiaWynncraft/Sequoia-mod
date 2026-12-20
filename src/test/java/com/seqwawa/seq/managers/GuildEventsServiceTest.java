package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.managers.GuildEventsService.State;
import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.GoalMilestone;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.seqwawa.seq.model.GuildEvents.Standing;
import com.seqwawa.seq.model.GuildEvents.Theme;
import com.seqwawa.seq.model.GuildEvents.You;
import com.seqwawa.seq.ui.unlock.UnlockPopup.Kind;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class GuildEventsServiceTest {

    private static final Instant START = Instant.parse("2026-12-20T12:00:00Z");
    private static final String NOL = "Orphion's Nexus of Light";

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicBoolean connected = new AtomicBoolean(true);
    private final AtomicReference<GuildEvents> answer = new AtomicReference<>(events(saviour(312, 24)));
    private final TickQueue ticks = new TickQueue(now::get);
    private final List<UnlockPopup> popups = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final Set<String> celebrated = new HashSet<>();
    private String account = "11111111-1111-4111-8111-111111111111";
    private boolean popupsOn = true;
    private boolean noticesOn = true;

    private final GuildEventsService service = new GuildEventsService(
            () -> {
                calls.incrementAndGet();
                return CompletableFuture.completedFuture(answer.get());
            },
            now::get,
            () -> START.plusMillis(now.get() - 1_000_000),
            connected::get,
            ticks,
            new GuildEventsService.Player() {
                @Override
                public String username() {
                    return "SeqRig";
                }

                @Override
                public String account() {
                    return account;
                }

                @Override
                public boolean popups() {
                    return popupsOn;
                }

                @Override
                public boolean notices() {
                    return noticesOn;
                }

                @Override
                public void show(UnlockPopup popup) {
                    popups.add(popup);
                }

                @Override
                public void tell(Notice notice) {
                    told.add(notice.text());
                }

                @Override
                public boolean celebrated(String key) {
                    return celebrated.contains(key);
                }

                @Override
                public void celebrate(String key) {
                    celebrated.add(key);
                }

                @Override
                public boolean seen(GuildEventNotices.Kind kind, String slug) {
                    return seen.contains(kind + ":" + slug);
                }

                @Override
                public void mark(GuildEventNotices.Kind kind, String slug) {
                    seen.add(kind + ":" + slug);
                }
            });

    private static GuildEvents events(Event... events) {
        return new GuildEvents(List.of(events));
    }

    private static Event saviour(long guild, long mine) {
        return saviour(guild, mine, "live", START.minus(Duration.ofDays(2)), START.plus(Duration.ofDays(11)));
    }

    private static Event saviour(long guild, long mine, String status, Instant startsAt, Instant endsAt) {
        return new Event("play-the-saviour", "Play the Saviour", "tagline", "https://seqwawa.com/events/play-the-saviour",
                status, startsAt, endsAt,
                new Theme(List.of("#0e0f22", "#1c1a3c"), "#f5c542", "#ffe7a3", "#fde7a0"), null, "raids", NOL,
                new Goal("NoL Completions", guild, 5000,
                        List.of(new GoalMilestone(2500, "Halfway emote", null), new GoalMilestone(5000, "Saviour title", null))),
                new You(mine, 17, List.of(
                        new Milestone("a", 25, "Bronze NoL badge + 16 LE", 500L, mine >= 25),
                        new Milestone("b", 75, "Silver NoL badge + 32 LE", null, mine >= 75))),
                List.of(new Standing("RigAlder", "1", 93)));
    }

    private static Event withTop(Event event, Standing... top) {
        return new Event(event.slug(), event.name(), event.tagline(), event.url(), event.status(), event.startsAt(),
                event.endsAt(), event.theme(), event.iconUrl(), event.unit(), event.raid(), event.goal(), event.you(),
                List.of(top));
    }

    private void readNow() {
        service.refreshNow();
        ticks.runDue();
        ticks.runDue();
    }

    private void load() {
        service.tick(true);
        ticks.runDue();
    }

    private void pass(long ms) {
        now.addAndGet(ms);
        ticks.runDue();
        service.tick(true);
        ticks.runDue();
    }

    private Event shown() {
        return service.events().event("play-the-saviour");
    }

    @Test
    void readsOnConnectThenEveryFiveMinutes() {
        assertEquals(State.LOADING, service.state());
        load();

        assertEquals(State.READY, service.state());
        assertEquals(1, calls.get());
        pass(GuildEventsService.REFRESH_INTERVAL_MS - 1);
        assertEquals(1, calls.get());
        pass(1);
        assertEquals(2, calls.get());
    }

    @Test
    void aMatchingCompletionShowsThePopupAtOnceWithTheCountsPlusOne() {
        answer.set(events(saviour(312, 10)));
        load();

        service.onLocalRaidCompleted(NOL);

        assertEquals(1, calls.get());
        assertEquals(1, popups.size());
        UnlockPopup popup = popups.getFirst();
        assertEquals(Kind.CARD, popup.kind());
        assertEquals(312, popup.event().guild().from());
        assertEquals(313, popup.event().guild().to());
        assertEquals(10, popup.event().you().from());
        assertEquals(11, popup.event().you().to());
        assertEquals(313L, shown().goal().current());
        assertEquals(11, shown().you().count());
    }

    @Test
    void aRaidTheEventDoesNotNameShowsNothingAndCountsNothing() {
        load();

        service.onLocalRaidCompleted("The Canyon Colossus");

        assertEquals(List.of(), popups);
        assertEquals(312L, shown().goal().current());
        assertEquals(24, shown().you().count());
    }

    @Test
    void readsAgainSixSecondsAfterTheRaidAndTakesAHigherCount() {
        load();
        service.onLocalRaidCompleted(NOL);
        answer.set(events(saviour(316, 25)));

        pass(GuildEventsService.RAID_SETTLE_DELAY_MS - 1);
        assertEquals(1, calls.get());
        pass(1);

        assertEquals(2, calls.get());
        assertEquals(316L, shown().goal().current());
        assertEquals(25, shown().you().count());
    }

    @Test
    void aSiteThatHasNotCountedTheRaidYetDoesNotTakeItBack() {
        load();
        service.onLocalRaidCompleted(NOL);
        pass(GuildEventsService.RAID_SETTLE_DELAY_MS);

        assertEquals(313L, shown().goal().current());
        assertEquals(25, shown().you().count());

        service.onLocalRaidCompleted(NOL);
        assertEquals(26, popups.getLast().event().you().to());
        assertEquals(314, popups.getLast().event().guild().to());
    }

    @Test
    void eachRaidOfYoursIsHeldForTwentyMinutesOnItsOwn() {
        answer.set(events(saviour(312, 10)));
        load();
        service.onLocalRaidCompleted(NOL);
        pass(Duration.ofMinutes(15).toMillis());
        service.onLocalRaidCompleted(NOL);
        assertEquals(12, shown().you().count());

        pass(Duration.ofMinutes(5).toMillis());
        readNow();
        assertEquals(11, shown().you().count());
        assertEquals(313L, shown().goal().current());

        pass(Duration.ofMinutes(14).toMillis());
        readNow();
        assertEquals(11, shown().you().count());
        pass(Duration.ofMinutes(1).toMillis());
        readNow();
        assertEquals(10, shown().you().count());
        assertEquals(312L, shown().goal().current());
    }

    @Test
    void aRaidTheSiteHasCountedStopsBeingHeld() {
        answer.set(events(saviour(312, 10)));
        load();
        service.onLocalRaidCompleted(NOL);
        service.onLocalRaidCompleted(NOL);
        answer.set(events(saviour(315, 11)));

        readNow();

        assertEquals(12, shown().you().count());
        assertEquals(316L, shown().goal().current());
        answer.set(events(saviour(316, 12)));
        readNow();
        assertEquals(12, shown().you().count());
        assertEquals(316L, shown().goal().current());
    }

    @Test
    void yourRowKeepsYourCountWhileTheSiteLags() {
        answer.set(events(withTop(saviour(312, 24), new Standing("RigAlder", "1", 93), new Standing("RigBirch", "2", 24),
                new Standing("SeqRig", "3", 24))));
        load();
        service.onLocalRaidCompleted(NOL);

        pass(GuildEventsService.RAID_SETTLE_DELAY_MS);

        assertEquals(List.of(new Standing("RigAlder", "1", 93), new Standing("SeqRig", "3", 25),
                new Standing("RigBirch", "2", 24)), shown().top());
    }

    @Test
    void aMilestoneIsCelebratedOnceWhenItsRaidIsCountedLate() {
        load();
        service.onLocalRaidCompleted(NOL);
        assertEquals(List.of(Kind.CARD, Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        popups.clear();

        pass(GuildEventsService.OWN_COUNT_KEPT_MS);
        readNow();
        assertEquals(24, shown().you().count());
        answer.set(events(saviour(313, 25)));
        readNow();

        assertEquals(25, shown().you().count());
        assertEquals(List.of(), popups);
    }

    @Test
    void aMilestoneIsCelebratedOnceAcrossAReconnect() {
        load();
        service.onLocalRaidCompleted(NOL);
        popups.clear();
        connected.set(false);
        pass(1);
        connected.set(true);
        pass(1);
        assertEquals(24, shown().you().count());
        answer.set(events(saviour(313, 25)));

        readNow();

        assertEquals(25, shown().you().count());
        assertEquals(List.of(), popups);
    }

    @Test
    void aGuildMilestoneIsAnnouncedOnceWhenItsRaidIsCountedLate() {
        answer.set(events(saviour(2499, 30)));
        load();
        service.onLocalRaidCompleted(NOL);
        popups.clear();
        told.clear();

        pass(GuildEventsService.OWN_COUNT_KEPT_MS);
        readNow();
        assertEquals(2499L, shown().goal().current());
        answer.set(events(saviour(2500, 31)));
        readNow();

        assertEquals(2500L, shown().goal().current());
        assertEquals(List.of(), popups);
        assertEquals(List.of(), told);
    }

    @Test
    void aSecondCrossingOfACelebratedMilestoneShowsTheCardAlone() {
        load();
        celebrated.add("play-the-saviour:you:" + account + ":a");

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertFalse(popups.getFirst().event().leadIn());
    }

    @Test
    void anEventCountsRaidsFromItsStartWhileTheSiteStillSaysUpcoming() {
        Instant opens = START.plus(Duration.ofMinutes(3));
        answer.set(events(saviour(0, 0, "upcoming", opens, START.plus(Duration.ofDays(14)))));
        load();
        service.onLocalRaidCompleted(NOL);
        assertEquals(List.of(), popups);

        pass(Duration.ofMinutes(3).toMillis());

        assertEquals(2, calls.get());
        service.onLocalRaidCompleted(NOL);
        assertEquals(List.of(Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals(1, shown().you().count());
        assertEquals(List.of("Play the Saviour has started. Ends in 13d 23h."), told);
    }

    @Test
    void aCountThatArrivesJustAfterTheOlderRaidsTwentyMinutesShowsOneLowUntilTheSiteCatchesUp() {
        answer.set(events(saviour(312, 10)));
        load();
        service.onLocalRaidCompleted(NOL);
        pass(Duration.ofMinutes(5).toMillis());
        service.onLocalRaidCompleted(NOL);
        assertEquals(12, shown().you().count());
        answer.set(events(saviour(313, 11)));

        pass(Duration.ofMinutes(15).toMillis() + 6_000);

        assertEquals(11, shown().you().count());
        assertEquals(313L, shown().goal().current());
        answer.set(events(saviour(314, 12)));
        readNow();
        assertEquals(12, shown().you().count());
    }

    @Test
    void theYoungerRaidStaysHeldAfterTheOlderOneWasCounted() {
        answer.set(events(saviour(312, 10)));
        load();
        service.onLocalRaidCompleted(NOL);
        pass(Duration.ofMinutes(12).toMillis());
        service.onLocalRaidCompleted(NOL);
        answer.set(events(saviour(313, 11)));
        pass(Duration.ofMinutes(6).toMillis());
        readNow();
        assertEquals(12, shown().you().count());

        pass(Duration.ofMinutes(4).toMillis() + 6_000);
        readNow();

        assertEquals(12, shown().you().count());
        assertEquals(314L, shown().goal().current());
    }

    @Test
    void aStaleRaidIsGoneBeforeTheNextOneIsAdded() {
        answer.set(events(saviour(312, 23)));
        load();
        service.onLocalRaidCompleted(NOL);
        pass(Duration.ofMinutes(19).toMillis());
        assertEquals(24, shown().you().count());
        popups.clear();
        now.addAndGet(Duration.ofMinutes(2).toMillis());

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals(23, popups.getFirst().event().you().from());
        assertEquals(24, popups.getFirst().event().you().to());
        assertEquals(312, popups.getFirst().event().guild().from());
        assertFalse(popups.getFirst().event().leadIn());
        assertEquals(Set.of(), celebrated);
        assertEquals(24, shown().you().count());
    }

    @Test
    void aRaidRightAfterTheStartCountsFromZeroAndTheFirstLiveAnswerDoesNotAddItTwice() {
        Instant opens = START.plus(Duration.ofMinutes(3));
        Event live = saviour(1, 1, "live", opens, START.plus(Duration.ofDays(14)));
        Event cached = new Event(live.slug(), live.name(), live.tagline(), live.url(), "upcoming", opens, live.endsAt(),
                live.theme(), null, "raids", NOL, new Goal("NoL Completions", null, 5000, live.goal().milestones()),
                new You(null, null, live.you().milestones()), List.of());
        answer.set(events(cached));
        load();
        assertEquals(0L, shown().goal().current());
        assertEquals(0, shown().you().count());
        pass(Duration.ofMinutes(3).toMillis());

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals(0, popups.getFirst().event().guild().from());
        assertEquals(1, popups.getFirst().event().guild().to());
        assertEquals(0, popups.getFirst().event().you().from());
        assertEquals(1, popups.getFirst().event().you().to());
        answer.set(events(live));
        readNow();
        assertEquals(1, shown().you().count());
        assertEquals(1L, shown().goal().current());
    }

    @Test
    void theFirstLiveAnswerDoesNotAddTheRaidTwiceWhenTheCachedOneHadNoPlayerPart() {
        Instant opens = START.plus(Duration.ofMinutes(3));
        Event live = saviour(1, 1, "live", opens, START.plus(Duration.ofDays(14)));
        Event cached = new Event(live.slug(), live.name(), live.tagline(), live.url(), "upcoming", opens, live.endsAt(),
                live.theme(), null, "raids", NOL, new Goal("NoL Completions", null, 5000, live.goal().milestones()), null,
                List.of());
        answer.set(events(cached));
        load();
        pass(Duration.ofMinutes(3).toMillis());
        service.onLocalRaidCompleted(NOL);
        assertEquals(1L, shown().goal().current());
        answer.set(events(live));

        readNow();

        assertEquals(1, shown().you().count());
        assertEquals(1L, shown().goal().current());
    }

    @Test
    void yourRankFollowsYourRowWhenItMovesUp() {
        Event event = saviour(312, 24);
        answer.set(events(new Event(event.slug(), event.name(), event.tagline(), event.url(), event.status(),
                event.startsAt(), event.endsAt(), event.theme(), null, "raids", NOL, event.goal(),
                new You(24L, 3, event.you().milestones()),
                List.of(new Standing("RigAlder", "1", 93), new Standing("RigBirch", "2", 24), new Standing("SeqRig", "3", 24)))));
        load();
        assertEquals(3, shown().you().rank());

        service.onLocalRaidCompleted(NOL);

        assertEquals("SeqRig", shown().top().get(1).username());
        assertEquals(2, shown().you().rank());
    }

    @Test
    void aRaidTheSiteNeverCountedLeadsToNoEarlyCeremony() {
        answer.set(events(saviour(312, 23)));
        load();
        service.onLocalRaidCompleted(NOL);
        pass(Duration.ofMinutes(20).toMillis());
        readNow();
        assertEquals(23, shown().you().count());
        pass(Duration.ofMinutes(1).toMillis());
        service.onLocalRaidCompleted(NOL);
        assertEquals(24, shown().you().count());
        popups.clear();
        answer.set(events(saviour(313, 24)));

        pass(6_000);

        assertEquals(24, shown().you().count());
        assertEquals(List.of(), popups);
        assertEquals(Set.of(), celebrated);

        pass(Duration.ofMinutes(20).toMillis());
        readNow();
        assertEquals(24, shown().you().count());
        assertEquals(List.of(), popups);
        answer.set(events(saviour(314, 25)));
        readNow();

        assertEquals(List.of(Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals("25 raids", popups.getFirst().title());
        assertEquals(Set.of("play-the-saviour:you:" + account + ":a"), celebrated);
    }

    @Test
    void aThirdRaidAfterAnUncountedOneDoesNotCelebrateAheadOfTheSite() {
        answer.set(events(saviour(312, 22)));
        load();
        service.onLocalRaidCompleted(NOL);
        pass(Duration.ofMinutes(21).toMillis());
        service.onLocalRaidCompleted(NOL);
        assertEquals(23, shown().you().count());
        answer.set(events(saviour(313, 23)));
        pass(6_000);
        assertEquals(23, shown().you().count());
        popups.clear();
        now.addAndGet(4_000);

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals(23, popups.getFirst().event().you().from());
        assertEquals(24, popups.getFirst().event().you().to());
        assertEquals(Set.of(), celebrated);
        popups.clear();
        answer.set(events(saviour(315, 25)));
        readNow();

        assertEquals(List.of(Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals("25 raids", popups.getFirst().title());
        assertEquals(Set.of("play-the-saviour:you:" + account + ":a"), celebrated);
    }

    private static Event withoutYou(Event event) {
        return new Event(event.slug(), event.name(), event.tagline(), event.url(), event.status(), event.startsAt(),
                event.endsAt(), event.theme(), event.iconUrl(), event.unit(), event.raid(), event.goal(), null, event.top());
    }

    private List<Kind> ceremonies() {
        return popups.stream().map(UnlockPopup::kind).filter(kind -> kind == Kind.CEREMONY).toList();
    }

    @Test
    void heldRaidsDuringATrackerHiccupStoreNoMilestoneTheSiteNeverReaches() {
        answer.set(events(saviour(312, 22)));
        load();
        answer.set(events(withoutYou(saviour(312, 22))));
        readNow();
        service.onLocalRaidCompleted(NOL);
        answer.set(events(saviour(313, 23)));
        readNow();
        service.onLocalRaidCompleted(NOL);
        service.onLocalRaidCompleted(NOL);
        answer.set(events(saviour(314, 24)));
        readNow();
        pass(GuildEventsService.OWN_COUNT_KEPT_MS);
        readNow();

        assertEquals(24, shown().you().count());
        assertEquals(List.of(), ceremonies());
        assertEquals(Set.of(), celebrated);
    }

    @Test
    void aMilestoneReachedDuringATrackerHiccupIsCelebratedWhenTheCountComesBack() {
        answer.set(events(saviour(312, 24)));
        load();
        answer.set(events(withoutYou(saviour(313, 24))));
        readNow();
        assertEquals(List.of(), ceremonies());
        answer.set(events(saviour(313, 25)));

        readNow();

        assertEquals(List.of(Kind.CEREMONY), ceremonies());
        assertEquals(Set.of("play-the-saviour:you:" + account + ":a"), celebrated);
    }

    @Test
    void aGuildCountThatArrivesBeforeThePersonalOneStoresNoGuildMilestoneTheSiteNeverReaches() {
        answer.set(events(saviour(2497, 30)));
        load();
        told.clear();
        service.onLocalRaidCompleted(NOL);
        answer.set(events(saviour(2498, 30)));
        readNow();
        service.onLocalRaidCompleted(NOL);
        assertEquals(2500L, shown().goal().current());
        answer.set(events(saviour(2499, 32)));
        readNow();
        pass(GuildEventsService.OWN_COUNT_KEPT_MS);
        readNow();

        assertEquals(2499L, shown().goal().current());
        assertEquals(List.of(), ceremonies());
        assertEquals(Set.of(), celebrated);
        assertEquals(List.of(), told);
    }

    @Test
    void oneRaidFromTwentyFourCelebratesTwentyFiveAtOnce() {
        load();

        service.onLocalRaidCompleted(NOL);

        assertEquals(1, calls.get());
        assertEquals(List.of(Kind.CARD, Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals(Set.of("play-the-saviour:you:" + account + ":a"), celebrated);
    }

    @Test
    void twoQuickRaidsFromTwentyThreeCelebrateWhenTheSiteSaysTwentyFive() {
        answer.set(events(saviour(312, 23)));
        load();
        service.onLocalRaidCompleted(NOL);
        service.onLocalRaidCompleted(NOL);

        assertEquals(25, shown().you().count());
        assertEquals(List.of(Kind.CARD, Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertFalse(popups.get(1).event().leadIn());
        assertEquals(Set.of(), celebrated);
        answer.set(events(saviour(313, 24)));
        readNow();
        assertEquals(Set.of(), celebrated);
        answer.set(events(saviour(314, 25)));
        readNow();

        assertEquals(List.of(Kind.CEREMONY), ceremonies());
        assertEquals(Set.of("play-the-saviour:you:" + account + ":a"), celebrated);
    }

    @Test
    void anotherAccountOnTheSameConfigGetsItsOwnCeremonyButNotTheGuildsAgain() {
        answer.set(events(saviour(2499, 24)));
        load();
        celebrated.add("play-the-saviour:you:" + account + ":a");
        celebrated.add("play-the-saviour:goal:2500");
        account = "22222222-2222-4222-8222-222222222222";

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD, Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals("25 raids", popups.get(1).title());
        assertTrue(celebrated.contains("play-the-saviour:you:22222222-2222-4222-8222-222222222222:a"));
        assertEquals(3, celebrated.size());
    }

    @Test
    void theSiteWinsOnceTwentyMinutesHavePassed() {
        load();
        service.onLocalRaidCompleted(NOL);

        pass(GuildEventsService.OWN_COUNT_KEPT_MS);
        service.refreshNow();
        ticks.runDue();

        assertEquals(312L, shown().goal().current());
        assertEquals(24, shown().you().count());
    }

    @Test
    void crossingYourMilestoneAddsACeremonyThatNamesTheUnlock() {
        load();

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD, Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertTrue(popups.getFirst().event().leadIn());
        assertTrue(popups.getFirst().event().you().crossing());
        UnlockPopup ceremony = popups.get(1);
        assertEquals("25 raids", ceremony.title());
        assertEquals("Bronze NoL badge + 16 LE", ceremony.detail());
        assertEquals(500, ceremony.leaf());
        assertEquals("Play the Saviour · your milestone", ceremony.eyebrow());
    }

    @Test
    void theSameMilestoneIsNotCelebratedAgainWhenTheSiteCatchesUp() {
        load();
        service.onLocalRaidCompleted(NOL);
        popups.clear();
        answer.set(events(saviour(313, 25)));

        pass(GuildEventsService.RAID_SETTLE_DELAY_MS);

        assertEquals(List.of(), popups);
    }

    @Test
    void theGuildPassingAGoalMilestoneIsACeremonyAndANotice() {
        answer.set(events(saviour(2499, 30)));
        load();
        told.clear();

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(Kind.CARD, Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals("2,500 NoL Completions", popups.get(1).title());
        assertEquals("Halfway emote", popups.get(1).detail());
        assertEquals(List.of("Play the Saviour: the guild reached 2,500 NoL Completions. Unlocked: Halfway emote"), told);
    }

    @Test
    void aGoalMilestoneOthersReachedIsSeenOnTheNextRead() {
        answer.set(events(saviour(2497, 30)));
        load();
        told.clear();
        answer.set(events(saviour(2503, 30)));

        pass(GuildEventsService.REFRESH_INTERVAL_MS);

        assertEquals(List.of(Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        assertEquals(1, told.size());
        pass(GuildEventsService.REFRESH_INTERVAL_MS);
        assertEquals(1, popups.size());
        assertEquals(1, told.size());
    }

    @Test
    void withPopupsOffTheRaidStillCounts() {
        load();
        popupsOn = false;

        service.onLocalRaidCompleted(NOL);

        assertEquals(List.of(), popups);
        assertEquals(25, shown().you().count());
    }

    @Test
    void aLiveEventIsAnnouncedOnce() {
        load();

        assertEquals(List.of("Play the Saviour is live. Ends in 11d 0h."), told);
        pass(GuildEventsService.REFRESH_INTERVAL_MS);
        assertEquals(1, told.size());
    }

    @Test
    void anEventThatOpensWhileOnlineHasStarted() {
        Instant opens = START.plus(Duration.ofMinutes(3));
        answer.set(events(saviour(0, 0, "upcoming", opens, START.plus(Duration.ofDays(14)))));
        load();
        assertEquals(List.of(), told);
        answer.set(events(saviour(0, 0, "live", opens, START.plus(Duration.ofDays(14)))));

        pass(GuildEventsService.REFRESH_INTERVAL_MS);

        assertEquals(List.of("Play the Saviour has started. Ends in 13d 23h."), told);
    }

    @Test
    void theLastTwentyFourHoursAreAnnouncedOnce() {
        load();
        told.clear();
        answer.set(events(saviour(312, 24, "live", START.minus(Duration.ofDays(13)), START.plus(Duration.ofHours(23)))));

        pass(GuildEventsService.REFRESH_INTERVAL_MS);
        pass(GuildEventsService.REFRESH_INTERVAL_MS);

        assertEquals(List.of("Play the Saviour ends in 22h 55m."), told);
    }

    @Test
    void anEventThatRunsOutWhileOnlineHasEnded() {
        answer.set(events(saviour(4812, 24, "live", START.minus(Duration.ofDays(14)), START.plus(Duration.ofMinutes(2)))));
        seen.add(GuildEventNotices.Kind.STARTED + ":play-the-saviour");
        seen.add(GuildEventNotices.Kind.LAST_DAY + ":play-the-saviour");
        load();
        answer.set(events());

        pass(GuildEventsService.REFRESH_INTERVAL_MS);
        pass(GuildEventsService.REFRESH_INTERVAL_MS);

        assertEquals(List.of("Play the Saviour has ended. Guild total: 4,812 / 5,000 NoL Completions."), told);
        assertNull(shown());
    }

    @Test
    void withNoticesOffNothingIsSaidThenOrLater() {
        noticesOn = false;
        load();
        noticesOn = true;
        pass(GuildEventsService.REFRESH_INTERVAL_MS);

        assertEquals(List.of(), told);
    }

    @Test
    void connectingReadsAfreshForTheSignedInPlayerWithoutCelebrating() {
        connected.set(false);
        answer.set(events(saviour(312, 10)));
        load();
        assertEquals(1, calls.get());
        connected.set(true);
        answer.set(events(saviour(312, 30)));

        pass(1);

        assertEquals(2, calls.get());
        assertEquals(30, shown().you().count());
        assertEquals(List.of(), popups);
    }

    @Test
    void offWynncraftNothingIsRead() {
        service.tick(false);
        ticks.runDue();

        assertEquals(0, calls.get());
        assertEquals(State.UNAVAILABLE, service.state());
        service.onLocalRaidCompleted(NOL);
        now.addAndGet(GuildEventsService.RAID_SETTLE_DELAY_MS);
        ticks.runDue();
        assertEquals(0, calls.get());
    }

    @Test
    void remembersTheNewestSlugs() {
        String remembered = "";
        for (int i = 0; i < GuildEventsService.REMEMBERED + 2; i++) {
            remembered = GuildEventsService.remember(remembered, "event-" + i);
        }

        assertFalse(GuildEventsService.remembers(remembered, "event-1"));
        assertTrue(GuildEventsService.remembers(remembered, "event-2"));
        assertTrue(GuildEventsService.remembers(remembered, "event-" + (GuildEventsService.REMEMBERED + 1)));
        assertFalse(GuildEventsService.remembers(remembered, "event"));
    }
}
