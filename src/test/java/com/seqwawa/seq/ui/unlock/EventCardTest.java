package com.seqwawa.seq.ui.unlock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.GoalMilestone;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.seqwawa.seq.model.GuildEvents.Theme;
import com.seqwawa.seq.model.GuildEvents.You;
import com.seqwawa.seq.ui.unlock.EventCard.Bar;
import com.seqwawa.seq.ui.unlock.EventCard.Look;
import com.seqwawa.seq.ui.unlock.EventCard.Reward;
import com.seqwawa.seq.ui.unlock.UnlockPopup.Kind;
import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventCardTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private static Event event(Long guild, Long mine) {
        return new Event("play-the-saviour", "Play the Saviour", "", "https://seqwawa.com/events/play-the-saviour", "live",
                NOW.minus(Duration.ofDays(2)), NOW.plus(Duration.ofDays(11)).plus(Duration.ofHours(4)),
                new Theme(List.of("#0e0f22", "#1c1a3c"), "#f5c542", "#ffe7a3", "#fde7a0"), null, "raids",
                "Orphion's Nexus of Light",
                new Goal("NoL Completions", guild, 5000,
                        List.of(new GoalMilestone(2500, "Halfway emote", null), new GoalMilestone(5000, "Saviour title", null))),
                mine == null ? null : new You(mine, 17, List.of(
                        new Milestone("a", 25, "Bronze NoL badge + 16 LE", 500L, mine >= 25),
                        new Milestone("b", 75, "Silver NoL badge + 32 LE", null, mine >= 75))),
                List.of());
    }

    private static EventCard card(Event before) {
        return EventCard.of(before, before.plusOne("SeqRig"));
    }

    @Test
    void theGuildBarRunsToTheGoalAndYoursToYourNextMilestone() {
        EventCard card = card(event(312L, 10L));

        assertEquals(new Bar(312, 313, 0, 5000, List.of(2500L, 5000L), false), card.guild());
        assertEquals(new Bar(10, 11, 0, 25, List.of(), false), card.you());
        assertEquals("unlock_icon_nol", card.icon());
        assertFalse(card.leadIn());
        assertEquals(new Color(0xf5c542), card.look().accent());
        assertEquals(new Color(0x1c1a3c), card.look().sky());
        assertEquals(new Reward("bronze", "unlock_emblem_nol"), card.reward());
    }

    @Test
    void theBarEndsInTheMedalOfWhatItLeadsTo() {
        assertEquals(new Reward("silver", "unlock_emblem_nol"), card(event(312L, 40L)).reward());
        assertNull(card(event(312L, 90L)).reward(), "every milestone is reached");
        assertEquals(new Reward("mythril", "unlock_emblem_nol"), card(event(312L, null)).reward(),
                "the guild's line ends at its goal");
    }

    @Test
    void afterAMilestoneTheBarRunsToTheNextAndMarksTheOnesBehind() {
        Bar bar = card(event(312L, 40L)).you();

        assertEquals(0, bar.start());
        assertEquals(75, bar.end());
        assertEquals(List.of(25L), bar.marks());
        assertEquals(40 / 75f, bar.ratio(40), 0.001f);
    }

    @Test
    void reachingAMilestoneFillsItsBarAndLeadsIntoACeremony() {
        Event before = event(312L, 24L);
        List<UnlockPopup> popups = EventCard.popups(before, before.plusOne("SeqRig"));

        assertEquals(List.of(Kind.CARD, Kind.CEREMONY), popups.stream().map(UnlockPopup::kind).toList());
        EventCard card = popups.getFirst().event();
        assertTrue(card.leadIn());
        assertTrue(card.you().crossing());
        assertEquals(1f, card.you().ratio(card.you().to()));
        assertEquals(new Reward("bronze", "unlock_emblem_nol"), card.reward());
        UnlockPopup ceremony = popups.get(1);
        assertEquals("bronze", ceremony.tier());
        assertEquals("unlock_emblem_nol", ceremony.icon());
        assertEquals(new Color(0xf5c542), ceremony.event().look().accent());
        assertFalse(EventCeremonyArt.guild(ceremony));
    }

    @Test
    void aMilestoneAlreadyCelebratedGetsTheCardAtFullLengthAndNoCeremony() {
        Event before = event(312L, 24L);
        List<UnlockPopup> popups = EventCard.popups(before, before.plusOne("SeqRig"),
                key -> !key.equals("play-the-saviour:you:a"));

        assertEquals(List.of(Kind.CARD), popups.stream().map(UnlockPopup::kind).toList());
        assertFalse(popups.getFirst().event().leadIn());
        assertTrue(popups.getFirst().event().you().crossing());
    }

    @Test
    void theFinalGoalMilestoneIsTheGrandestCeremony() {
        Event before = event(4999L, 80L);
        List<UnlockPopup> popups = EventCard.ceremonies(before, before.plusOne("SeqRig"));

        assertEquals(1, popups.size());
        assertEquals("5,000 NoL Completions", popups.getFirst().title());
        assertEquals("Saviour title", popups.getFirst().detail());
        assertEquals("mythril", popups.getFirst().tier());
        assertEquals("Play the Saviour · guild goal", popups.getFirst().eyebrow());
        assertTrue(EventCeremonyArt.guild(popups.getFirst()));
    }

    @Test
    void withEveryMilestoneReachedTheBarStaysFull() {
        Bar bar = card(event(312L, 90L)).you();

        assertEquals(1f, bar.ratio(bar.to()));
        assertFalse(bar.crossing());
    }

    @Test
    void showsOnlyTheBarsItHasNumbersFor() {
        assertNull(card(event(null, 10L)).guild());
        assertNull(card(event(312L, null)).you());
        assertNull(card(event(null, null)));
        assertEquals(List.of(), EventCard.popups(event(null, null), event(null, null)));
    }

    @Test
    void theNightGathersThenBreaksOpenPastItsSizeAndSettles() {
        assertTrue(EventCardArt.opened(0) < 0.3f);
        assertTrue(EventCardArt.opened(EventCardArt.HIT_MS) < 0.4f, "it is still gathering at the hit");
        assertTrue(EventCardArt.opened(EventCardArt.OPEN_MS) > 1f, "then it breaks open past its size");
        assertEquals(1f, EventCardArt.opened(EventCardArt.OPEN_MS + 400), 0.001f);
        assertTrue(EventCardArt.OPEN_MS < EventCardArt.FIRST_TICK_MS, "the burst is over before the first count ticks");
    }

    @Test
    void theNightIsFullInItsCoreAndThinsAwayToNothing() {
        assertEquals(1f, EventLight.fade(0));
        assertEquals(1f, EventLight.fade(EventLight.CORE));
        assertEquals(0f, EventLight.fade(1));
        float last = 1;
        for (float far = EventLight.CORE + 0.05f; far < 0.98f; far += 0.05f) {
            float here = EventLight.fade(far);
            assertTrue(here < last, "it keeps thinning at " + far);
            last = here;
        }
    }

    @Test
    void starsCanAskHowMuchSkyThereIsAtASpot() {
        assertTrue(EventLight.sky(0, 0, 200, 100, 1, 0) > 0.95f, "the core is night");
        assertEquals(0f, EventLight.sky(260, 0, 200, 100, 1, 0), "nothing beyond its reach");
        assertEquals(0f, EventLight.sky(0, 130, 200, 100, 1, 0), "nor below it");
        float thinning = EventLight.sky(130, 0, 200, 100, 1, 0);
        assertTrue(thinning > 0.05f && thinning < 0.9f, "it thins on the way out: " + thinning);
        assertEquals(EventLight.sky(0, 65, 200, 100, 0, 1), thinning, 0.02f, "a quarter turn moves the same sky round");
    }

    @Test
    void aBrokenThemeFallsBackToThePlainLook() {
        Look look = Look.of(new Theme(List.of("#0e0f22"), "gold", null, "#fde7a0"));

        assertEquals(new Color(0x0e0f22), look.deep());
        assertEquals(new Color(0x0e0f22), look.sky());
        assertEquals(Look.PLAIN.accent(), look.accent());
        assertEquals(Look.PLAIN.accentSecondary(), look.accentSecondary());
        assertEquals(new Color(0xfde7a0), look.star());
        assertEquals(Look.PLAIN, Look.of(null));
    }

    @Test
    void milestonesClimbTheMedalLadder() {
        assertEquals(List.of("bronze", "silver", "gold", "platinum", "diamond"),
                List.of(0, 1, 2, 3, 4).stream().map(index -> EventCard.tier(index, 5)).toList());
        assertEquals("mythril", EventCard.tier(9, 10));
        assertEquals("bronze", EventCard.tier(0, 10));
    }

    @Test
    void theStarHangsThenFallsFasterUntilItLands() {
        assertEquals(0f, EventCardArt.glide(0));
        assertTrue(EventCardArt.glide(0.2f) < 0.05f, "it hangs first");
        assertTrue(EventCardArt.glide(0.9f) - EventCardArt.glide(0.8f) > EventCardArt.glide(0.5f) - EventCardArt.glide(0.4f));
        assertEquals(1f, EventCardArt.glide(1));
        assertTrue(EventCardArt.SECOND_TICK_MS + 600 <= EventCardArt.LEAD_MS - EventCardArt.HAND_MS,
                "the +1 has landed and been read before the banner hands over");
    }

    @Test
    void theGuildTicksFirstThenYou() {
        EventCard both = card(event(312L, 24L));

        assertEquals(List.of(new EventCardArt.Cue(EventCardArt.FIRST_TICK_MS, 0.9f, false),
                new EventCardArt.Cue(EventCardArt.SECOND_TICK_MS, 1.3f, true)), EventCardArt.cues(both));
        assertEquals(List.of(new EventCardArt.Cue(EventCardArt.FIRST_TICK_MS, 0.9f, false)),
                EventCardArt.cues(card(event(null, 10L))));
        assertEquals(EventCardArt.LEAD_MS, EventCardArt.duration(both));
        assertEquals(EventCardArt.EVENT_MS, EventCardArt.duration(card(event(312L, 10L))));
        assertTrue(EventCardArt.SECOND_TICK_MS + EventCardArt.BURST_MS < EventCardArt.LEAD_MS);
        assertNull(EventCardArt.cue(card(event(null, 10L)), EventCardArt.SECOND_TICK_MS));
    }
}
