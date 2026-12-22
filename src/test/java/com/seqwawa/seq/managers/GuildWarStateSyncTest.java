package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.*;
import com.seqwawa.seq.model.war.GuildWarObservation;
import com.seqwawa.seq.model.war.GuildWarState;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed;
import com.seqwawa.seq.network.ApiClient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class GuildWarStateSyncTest {
    private static final Instant NOW = Instant.parse("2026-10-27T12:00:00Z");
    private final AtomicLong clock = new AtomicLong(1_000);
    private final AtomicBoolean allowed = new AtomicBoolean(true);
    private final FakeGateway gateway = new FakeGateway();
    private final LiveWarState war = new LiveWarState(clock::get);
    private final List<String> effects = new ArrayList<>();
    private final GuildWarStateSync sync = new GuildWarStateSync(gateway, war, clock::get, allowed::get, Runnable::run, effects::add);

    @Test void newJoinerUsesAnotherMembersSharedHqAndStyle() {
        load(state(3, "cheapest"));
        success();
        assertEquals(List.of("Ragni"), effects);
        assertEquals(0, gateway.reports.size());
    }

    @Test void collectsWithoutAnyVisualSettingOrEffectCallback() {
        var silent = new GuildWarStateSync(gateway, war, clock::get, allowed::get, Runnable::run, ignored -> {});
        push(state(1, null));
        silent.tick();
        silent.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
        silent.tick();
        assertEquals("STYLE_CHANGED", gateway.reports.getFirst().source());
        assertEquals("cheapest", gateway.reports.getFirst().style());
    }

    @Test void capturesAgainstServerTimeAndNeverTheComputersWallClock() {
        push(state(1, null));
        clock.addAndGet(100);
        localCheapest();
        clock.addAndGet(400);
        sync.tick();
        assertEquals(NOW.plusMillis(100), gateway.reports.getFirst().observedAt());
        assertEquals("HQ_CHANGED", gateway.reports.getFirst().source());
    }

    @Test void anOlderSharedStateCannotEraseNewLocalEvidence() {
        load(state(1, null));
        clock.addAndGet(10);
        localCheapest();
        load(state(2, "fastest"));
        success();
        assertEquals(List.of("Ragni"), effects);
    }

    @Test void aResetDropsObservationsAndReadsTheSharedStateAgainWithoutANewPush() {
        load(state(8, "cheapest"));
        sync.tracker().onSystemChat("Torment changed the style of Ragni to cheapest");
        sync.reset();
        sync.tick();
        success();
        assertEquals(List.of("Ragni"), effects);
        assertEquals(0, gateway.reports.size());
    }

    @Test void authorizationLossClearsSharedAndPendingEvidence() {
        load(state(3, "cheapest"));
        allowed.set(false);
        sync.tick();
        success();
        assertEquals(List.of(), effects);
    }

    @Test void aRefusedObservationStopsReportingForAMinute() {
        load(state(3, null));
        sync.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
        sync.tick();
        gateway.current.completeExceptionally(new ApiClient.ApiException(403, "{}"));
        sync.tracker().onSystemChat("Torment changed the style of Detlas to fastest");
        sync.tick();
        assertEquals(1, gateway.reports.size());
        clock.addAndGet(60_000);
        sync.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
        sync.tick();
        assertEquals(2, gateway.reports.size());
    }

    @Test void expiredSharedEvidenceCannotTriggerFlash() {
        load(state(3, "cheapest"));
        clock.addAndGet(6 * 60 * 60_000L);
        sync.tick();
        success();
        assertEquals(List.of(), effects);
    }

    @Test void retriesAreBoundedAndKeepOriginalCaptureTime() {
        load(state(1, null));
        sync.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
        for (int i = 0; i < 3; i++) {
            sync.tick();
            gateway.current.completeExceptionally(new IllegalStateException("offline"));
            clock.addAndGet(5_000);
        }
        sync.tick();
        assertEquals(3, gateway.reports.size());
        assertTrue(gateway.reports.stream().allMatch(report -> report.observedAt().equals(NOW)));
    }

    @Test void oldPendingEventsAreDroppedInsteadOfReplayed() {
        load(state(1, null));
        localCheapest();
        clock.addAndGet(GuildWarStateSync.MAX_PENDING_AGE_MS);
        sync.tick();
        assertEquals(0, gateway.reports.size());
    }

    @Test void unrelatedMenuSlotsNeverPublishCachedHqAgain() {
        load(state(1, null));
        var tracker = sync.tracker();
        tracker.onMenuOpened(7, "Sequoia: Territories", 54);
        tracker.onMenuSlot(7, 10, new CheapestQueueTracker.TerritoryEntry("Detlas (HQ)", "Click to Select"));
        sync.tick();
        gateway.complete();
        clock.addAndGet(61_000);
        tracker.onMenuSlot(7, 11, new CheapestQueueTracker.TerritoryEntry("Ragni", "Click to Select"));
        sync.tick();
        assertEquals(1, gateway.reports.size());
    }

    @Test void hqChangeRetiresOldMenuEvidence() {
        load(state(1, null));
        var tracker = sync.tracker();
        tracker.onMenuOpened(7, "Sequoia: Territories", 54);
        tracker.onMenuSlot(7, 10, new CheapestQueueTracker.TerritoryEntry("Detlas (HQ)", "Click to Select"));
        tracker.onSystemChat("Envy set the guild headquarters to Ragni");
        clock.addAndGet(61_000);
        tracker.onMenuSlot(7, 10, new CheapestQueueTracker.TerritoryEntry("Detlas (HQ)", "Click to Select"));
        assertEquals(0, tracker.menuSlots(7));
    }

    @Test void aSlowPostCannotRedateTheNextQueuedStyleChange() {
        load(state(1, null));
        clock.addAndGet(10);
        sync.tracker().onSystemChat("Torment changed the style of Detlas to fastest");
        sync.tick();
        clock.addAndGet(1);
        sync.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
        clock.addAndGet(100);
        gateway.complete();
        sync.tick();
        assertEquals(NOW.plusMillis(10), gateway.reports.get(0).observedAt());
        assertEquals(NOW.plusMillis(11), gateway.reports.get(1).observedAt());
    }

    @Test void failedUploadNeverLetsOlderSharedCheapestReplaceNewLocalFastest() {
        load(state(1, "cheapest"));
        clock.addAndGet(10);
        sync.tracker().onSystemChat("Torment changed the style of Detlas to fastest");
        for (int i = 0; i < 3; i++) {
            sync.tick();
            gateway.current.completeExceptionally(new IllegalStateException("offline"));
            clock.addAndGet(5_000);
        }
        load(state(1, "cheapest"));
        success();
        assertEquals(List.of(), effects);
    }

    @Test void expiryAppliesEvenWhileARequestIsStillInFlight() {
        load(state(1, "cheapest"));
        clock.addAndGet(6 * 60 * 60_000L - 1);
        sync.tick();
        clock.addAndGet(2);
        sync.tick();
        success();
        assertEquals(List.of(), effects);
    }

    @Test void aFailedRequestCannotOverflowThePendingObservationBound() {
        load(state(1, null));
        clock.incrementAndGet();
        sync.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
        sync.tick();
        for (int i = 0; i < 40; i++) {
            clock.incrementAndGet();
            sync.tracker().onSystemChat("Torment changed the style of Detlas to " + (i % 2 == 0 ? "fastest" : "cheapest"));
        }
        gateway.current.completeExceptionally(new IllegalStateException("offline"));
        clock.addAndGet(5_000);
        for (int i = 0; i < 24; i++) { sync.tick(); gateway.complete(); }
        sync.tick();
        assertEquals(25, gateway.reports.size());
    }

    private void push(GuildWarState state) {
        war.received(WarStates.state(new WarTerritoryQueueFeed(1, 1, state.serverTime(), List.of()), null, state));
    }
    private void load(GuildWarState state) { push(state); sync.tick(); }
    private void localCheapest() {
        sync.tracker().onSystemChat("Envy set the guild headquarters to Detlas");
        sync.tracker().onSystemChat("Torment changed the style of Detlas to cheapest");
    }
    private void success() {
        sync.tracker().onAttackClick("Attacking: Ragni", "Attack");
        sync.tracker().onSystemChat("The war for Ragni will start in 3 minutes.");
    }
    private static GuildWarState state(long revision, String style) {
        return new GuildWarState(1, revision, NOW, "Detlas", NOW, "HQ_MENU", style,
                style == null ? null : NOW, null, NOW.plusSeconds(6 * 60 * 60));
    }
    private static final class FakeGateway implements GuildWarStateSync.Gateway {
        private CompletableFuture<Object> current;
        private final List<GuildWarObservation> reports = new ArrayList<>();
        @Override public CompletableFuture<?> observe(GuildWarObservation report) {
            reports.add(report); current = new CompletableFuture<>(); return current;
        }
        private void complete() { current.complete(null); }
    }
}
