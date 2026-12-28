package com.seqwawa.seq.ui.unlock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.unlock.UnlockPopup.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class UnlockOverlayTest {

    private final AtomicLong now = new AtomicLong(10_000);
    private final List<String> started = new ArrayList<>();
    private final AtomicBoolean fighting = new AtomicBoolean();
    private final UnlockOverlay overlay = new UnlockOverlay(now::get, popup -> started.add(popup.title()), fighting::get);

    private static UnlockPopup popup(Kind kind, String title) {
        return new UnlockPopup(kind, null, title, null, 100, 100, "gold", null);
    }

    private List<String> showing() {
        return overlay.advance(now.get()).stream().map(playing -> playing.popup().title()).toList();
    }

    @Test
    void cardsAndCeremoniesTakeTurnsInTheMiddle() {
        overlay.enqueue(popup(Kind.CARD, "daily done"));
        overlay.enqueue(popup(Kind.CEREMONY, "diamond"));

        assertEquals(List.of("daily done"), showing());
        now.addAndGet(UnlockAnimation.CARD_MS);
        assertEquals(List.of("diamond"), showing());
        now.addAndGet(UnlockAnimation.CEREMONY_MS);
        assertEquals(List.of(), showing());
        assertEquals(List.of("daily done", "diamond"), started);
    }

    @Test
    void anEventCardThatLeadsIntoACeremonyHandsOverSooner() {
        EventCard look = new EventCard("Play the Saviour", EventCard.Look.PLAIN, null, null,
                new EventCard.Bar(24, 25, 0, 25, List.of(), true), true, null);
        overlay.enqueue(new UnlockPopup(Kind.CARD, null, "event card", null, 0, 0, null, null, look));
        overlay.enqueue(new UnlockPopup(Kind.CEREMONY, null, "25 raids", null, 0, 0, "bronze", null, look));

        assertEquals(List.of("event card"), showing());
        now.addAndGet(EventCardArt.LEAD_MS - 1);
        assertEquals(List.of("event card"), showing());
        now.addAndGet(1);
        assertEquals(List.of("25 raids"), showing());
    }

    @Test
    void theTakeoverGrowsOutOfTheCardThatLedIntoIt() {
        EventCard look = new EventCard("Play the Saviour", EventCard.Look.PLAIN, null, null,
                new EventCard.Bar(24, 25, 0, 25, List.of(), true), true, null);
        overlay.enqueue(new UnlockPopup(Kind.CARD, null, "event card", null, 0, 0, null, null, look));
        overlay.enqueue(new UnlockPopup(Kind.CEREMONY, null, "25 raids", null, 0, 0, "bronze", null, look));
        overlay.enqueue(new UnlockPopup(Kind.CEREMONY, null, "2,500", null, 0, 0, "gold", null, look));

        assertEquals(0f, overlay.advance(now.get()).getFirst().handedDepth());
        now.addAndGet(EventCardArt.LEAD_MS);
        assertEquals(EventCardArt.DEPTH, overlay.advance(now.get()).getFirst().handedDepth());
        now.addAndGet(UnlockAnimation.CEREMONY_MS);
        assertEquals(0f, overlay.advance(now.get()).getFirst().handedDepth(), "the second one arrives on its own");
    }

    @Test
    void aTakeoverHeldBackByAFightArrivesOnItsOwn() {
        EventCard look = new EventCard("Play the Saviour", EventCard.Look.PLAIN, null, null,
                new EventCard.Bar(24, 25, 0, 25, List.of(), true), true, null);
        overlay.enqueue(new UnlockPopup(Kind.CARD, null, "event card", null, 0, 0, null, null, look));
        overlay.enqueue(new UnlockPopup(Kind.CEREMONY, null, "25 raids", null, 0, 0, "bronze", null, look));
        showing();
        fighting.set(true);
        now.addAndGet(EventCardArt.LEAD_MS);
        assertEquals(List.of(), showing());

        fighting.set(false);
        assertEquals(0f, overlay.advance(now.get()).getFirst().handedDepth());
    }

    @Test
    void anEventCardWaitsItsTurnBehindAnotherCard() {
        EventCard card = new EventCard("Play the Saviour", EventCard.Look.PLAIN, null, null,
                new EventCard.Bar(10, 11, 0, 25, List.of(), false), false, null);
        overlay.enqueue(popup(Kind.CARD, "daily done"));
        overlay.enqueue(new UnlockPopup(Kind.CARD, null, "event card", null, 0, 0, null, null, card));

        assertEquals(List.of("daily done"), showing());
        now.addAndGet(UnlockAnimation.CARD_MS);
        assertEquals(List.of("event card"), showing());
        now.addAndGet(EventCardArt.EVENT_MS - 1);
        assertEquals(List.of("event card"), showing());
        now.addAndGet(1);
        assertEquals(List.of(), showing());
    }

    @Test
    void toastsStackBesideTheMiddleThreeAtATime() {
        for (int i = 1; i <= 4; i++) overlay.enqueue(popup(Kind.TOAST, "toast " + i));
        overlay.enqueue(popup(Kind.CARD, "daily done"));

        assertEquals(List.of("toast 1", "toast 2", "toast 3", "daily done"), showing());
        now.addAndGet(UnlockAnimation.TOAST_MS);
        assertEquals(List.of("toast 4", "daily done"), showing());
    }

    @Test
    void aPopupsClockStartsWhenItIsFirstShown() {
        overlay.enqueue(popup(Kind.CARD, "waited behind a menu"));
        now.addAndGet(60_000);

        assertEquals(List.of("waited behind a menu"), showing());
        assertEquals(List.of("waited behind a menu"), started);
    }

    @Test
    void aFloodKeepsOnlyTheNewestFewWaiting() {
        for (int i = 1; i <= UnlockOverlay.MAX_WAITING + 3; i++) overlay.enqueue(popup(Kind.CARD, "card " + i));

        assertEquals(List.of("card 4"), showing());
    }

    @Test
    void isIdleOnlyWhenNothingShowsOrWaits() {
        assertTrue(overlay.isIdle());
        overlay.enqueue(popup(Kind.TOAST, "toast"));
        assertFalse(overlay.isIdle());
        showing();
        now.addAndGet(UnlockAnimation.TOAST_MS);
        showing();
        assertTrue(overlay.isIdle());
    }

    @Test
    void theCeremonyFitsShortScreensWithSmallerArt() {
        float tall = UnlockOverlay.ceremonyCentre(360, 3);
        assertTrue(tall - UnlockOverlay.groupAbove() * 3 >= 0 && tall + UnlockOverlay.groupBelow() * 3 <= 360);
        float short_ = UnlockOverlay.ceremonyCentre(205, 2);
        assertTrue(short_ - UnlockOverlay.groupAbove() * 2 >= 0 && short_ + UnlockOverlay.groupBelow() * 2 <= 205);
        assertEquals(List.of(0, 1, 2, 3, 2), List.of(0, 1, 2, 4, 3).stream()
                .map(scale -> UnlockOverlay.medalScaleFor(scale, 2)).toList());
    }

    @Test
    void ceremoniesWaitOutRaidsAndWarsWhileCardsAndToastsStillPlay() {
        fighting.set(true);
        overlay.enqueue(popup(Kind.CEREMONY, "diamond"));
        overlay.enqueue(popup(Kind.CARD, "daily done"));
        overlay.enqueue(popup(Kind.TOAST, "+330"));

        assertEquals(List.of("+330", "daily done"), showing());
        now.addAndGet(UnlockAnimation.CARD_MS);
        assertEquals(List.of(), showing());
        now.addAndGet(60_000);
        assertEquals(List.of(), showing());

        fighting.set(false);
        assertEquals(List.of("diamond"), showing());
    }

    @Test
    void aCeremonyCutShortByAFightPlaysAgainFromTheStartAfterwards() {
        overlay.enqueue(popup(Kind.CEREMONY, "diamond"));
        assertEquals(List.of("diamond"), showing());
        now.addAndGet(2_000);

        fighting.set(true);
        assertEquals(List.of(), showing());
        now.addAndGet(30_000);
        fighting.set(false);

        assertEquals(List.of("diamond"), showing());
        assertEquals(List.of("diamond", "diamond"), started);
        now.addAndGet(UnlockAnimation.CEREMONY_MS - 1);
        assertEquals(List.of("diamond"), showing());
    }

    @Test
    void toastsMoveUnderTheCardWhenTheScreenIsTooNarrowForBoth() {
        assertEquals(8f, UnlockOverlay.toastTop(960));
        assertEquals(120f, UnlockOverlay.toastTop(568));
    }

    @Test
    void aSecondToastStepsOverTheQueueTimers() {
        var queues = new UiBounds(700, 60, 253, 69);
        var column = UnlockOverlay.Column.of(8, 960, 540, queues);
        assertEquals(8, column.y(0));
        assertEquals(queues.bottom() + 12, column.y(1));
        assertEquals(column.y(1) + UnlockOverlay.TOAST_HEIGHT + UnlockOverlay.TOAST_GAP, column.y(2));
    }

    @Test
    void toastsStepOverTheEventCounterToo() {
        var queues = new UiBounds(700, 7, 253, 69);
        var counter = new UiBounds(860, 130, 93, 24);
        var column = UnlockOverlay.Column.of(8, 960, 540, queues, counter);
        assertEquals(counter.bottom() + 12, column.y(0), "under the timers there is no room above the counter");
        var alone = UnlockOverlay.Column.of(8, 960, 540, null, counter);
        assertEquals(8, alone.y(0));
        assertEquals(8 + UnlockOverlay.TOAST_HEIGHT + UnlockOverlay.TOAST_GAP, alone.y(1));
        assertEquals(counter.bottom() + 12, alone.y(2));
    }

    @Test
    void toastsStartBelowTheEffectIconsTheyWouldCover() {
        var toast = new UiBounds(776, 8, 184, 44);
        assertEquals(8, UnlockOverlay.belowEffects(toast, 960, new int[] {0, 0}, 2).y());
        assertEquals(50 + UnlockOverlay.TOAST_GAP, UnlockOverlay.belowEffects(toast, 960, new int[] {1, 0}, 2).y());
        assertEquals(102 + UnlockOverlay.TOAST_GAP, UnlockOverlay.belowEffects(toast, 960, new int[] {1, 1}, 2).y());
        assertEquals(51 + UnlockOverlay.TOAST_GAP, UnlockOverlay.belowEffects(toast, 960, new int[] {0, 1}, 1).y());
    }

    @Test
    void toastsBesideOrFarBelowTheEffectIconsStay() {
        var left = new UiBounds(0, 8, 184, 44);
        assertEquals(left, UnlockOverlay.belowEffects(left, 960, new int[] {4, 2}, 2));
        var low = new UiBounds(776, 300, 184, 44);
        assertEquals(low, UnlockOverlay.belowEffects(low, 960, new int[] {4, 2}, 2));
    }

    @Test
    void theEditorShowsToastsWhereASmallWindowPutsThem() {
        assertEquals(UnlockOverlay.toastTop(640), UnlockOverlay.sampleBounds(640, 360).y());
    }

    @Test
    void toastsSitBesideTheBannerWhenItLeavesThemRoom() {
        EventCard card = new EventCard("Play the Saviour", EventCard.Look.PLAIN, null,
                new EventCard.Bar(312, 313, 0, 5000, List.of(), false),
                new EventCard.Bar(10, 11, 0, 25, List.of(), false), false, null);
        overlay.enqueue(new UnlockPopup(Kind.CARD, null, "event card", null, 0, 0, null, null, card));
        List<UnlockOverlay.Playing> visible = overlay.advance(now.get());

        assertEquals(UnlockOverlay.TOAST_GAP, UnlockOverlay.toastTop(visible, 640, 360), "the banner is compact at the top centre");
        assertEquals(EventCardArt.DEPTH + UnlockOverlay.TOAST_GAP, UnlockOverlay.toastTop(visible, 560, 320));
        assertEquals(UnlockOverlay.toastTop(640), UnlockOverlay.toastTop(List.of(), 640, 360));
    }

    @Test
    void toastsMoveDownUnderAGuildTakeover() {
        EventCard guild = new EventCard("Play the Saviour", EventCard.Look.PLAIN, null,
                new EventCard.Bar(2500, 2500, 0, 5000, List.of(), false), null, false, null);
        overlay.enqueue(new UnlockPopup(Kind.CEREMONY, null, "2,500", null, 0, 0, "gold", null, guild));

        assertEquals(EventCeremonyArt.DEPTH[2] + UnlockOverlay.TOAST_GAP, UnlockOverlay.toastTop(overlay.advance(now.get()), 640, 360));
    }

    @Test
    void anEventsToastKeepsThatEventsLookAfterTheEventLeftTheFeed() {
        EventCard card = new EventCard("Play the Saviour", EventCard.Look.PLAIN, "unlock_icon_nol", null,
                new EventCard.Bar(24, 25, 0, 25, List.of(), true), false, null);
        overlay.enqueue(new UnlockPopup(Kind.CARD, null, "event card", null, 0, 0, null, null, card));
        UnlockPopup paid = new UnlockPopup(Kind.TOAST, null, "+500", "Play the Saviour", 500, 0, null, UnlockPopup.EVENT_ICON);

        assertEquals(EventSky.of(EventCard.Look.PLAIN), overlay.lookOf(paid).sky());
        assertEquals(null, overlay.lookOf(new UnlockPopup(Kind.TOAST, null, "+330", "The Canyon Colossus", 330, 0, null,
                "unlock_icon_tcc")), "a raid's toast asks the feed");
    }

    @Test
    void bannerTailsHaveAVNotchInTheMiddle() {
        assertTrue(UnlockOverlay.inNotch(6, 14, 1));
        assertFalse(UnlockOverlay.inNotch(6, 14, 2));
        assertTrue(UnlockOverlay.inNotch(5, 14, 0));
        assertFalse(UnlockOverlay.inNotch(5, 14, 1));
        assertFalse(UnlockOverlay.inNotch(0, 14, 0));
    }

    @Test
    void framesSitOnTheArtPixelGrid() {
        assertEquals(12f, PixelArt.snap(12.9f, 3));
        assertEquals(14f, PixelArt.snap(13.1f, 2));
    }
}
