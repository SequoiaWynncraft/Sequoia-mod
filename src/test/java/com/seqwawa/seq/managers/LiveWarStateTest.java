package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.seqwawa.seq.managers.LiveWarState.Standing;
import com.seqwawa.seq.model.war.WarPlannerAccess;
import com.seqwawa.seq.model.war.WarState;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class LiveWarStateTest {
    private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    private final AtomicLong clock = new AtomicLong(1_000);
    private final LiveWarState war = new LiveWarState(clock::get);

    @Test
    void nothingIsKnownBeforeTheFirstStateOrAfterClearing() {
        assertEquals(Standing.WAITING, war.standing());
        war.outdate();
        assertEquals(Standing.WAITING, war.standing(), "losing a connection that told nothing changes nothing");
        war.received(state(1, NOW));
        war.clear();
        assertEquals(Standing.WAITING, war.standing());
        assertNull(war.current());
        assertNull(war.lastKnown());
    }

    @Test
    void aLostConnectionLeavesTheLastStateReadableButNotCurrent() {
        WarState told = state(1, NOW);
        war.received(told);
        assertSame(told, war.current());

        clock.addAndGet(5_000);
        war.outdate();
        clock.addAndGet(12_000);
        war.outdate();

        assertEquals(Standing.OUTDATED, war.standing());
        assertNull(war.current());
        assertSame(told, war.lastKnown());
        assertEquals(Duration.ofSeconds(12), war.outdatedFor(), "counted from when it was lost, once");
    }

    @Test
    void theFirstStateOfANewConnectionReplacesEverythingEvenWithALowerRevision() {
        war.received(state(90, NOW));
        war.outdate();
        WarState fromTheNextBuild = state(3, NOW.plusSeconds(1));
        war.received(fromTheNextBuild);
        assertEquals(Standing.CURRENT, war.standing());
        assertSame(fromTheNextBuild, war.current());
        assertEquals(Duration.ZERO, war.outdatedFor());
    }

    @Test
    void aDenialHidesEverythingAndSurvivesALostConnection() {
        war.received(state(1, NOW));
        war.received(WarStates.denied("not_in_guild"));
        assertEquals(Standing.DENIED, war.standing());
        assertNull(war.lastKnown());
        war.outdate();
        assertEquals("not_in_guild", war.denied().code());

        war.received(state(2, NOW));
        assertEquals(Standing.CURRENT, war.standing());
        assertNull(war.denied());
    }

    @Test
    void aServerWithNothingFreshGreysOutWhatItSaidAndGivesNothingBackThatItRefused() {
        war.received(WarStates.denied("war_state_unavailable"));
        assertEquals("war_state_unavailable", war.denied().code(), "there is nothing to show in grey");

        WarState told = state(1, NOW);
        war.received(told);
        war.received(WarStates.denied("war_state_unavailable"));
        clock.addAndGet(4_000);
        war.received(WarStates.denied("war_state_unavailable"));
        assertEquals(Standing.OUTDATED, war.standing());
        assertNull(war.current());
        assertSame(told, war.lastKnown());
        assertEquals(Duration.ofSeconds(4), war.outdatedFor());

        war.received(WarStates.denied("not_in_guild"));
        war.received(WarStates.denied("war_state_unavailable"));
        assertEquals("not_in_guild", war.denied().code());
    }

    @Test
    void aStateThisModCannotReadIsADenialAndNeverAnOldQueue() {
        war.received(state(1, NOW));
        war.received(new WarState(
                null,
                new WarPlannerAccess(2, NOW, "self", null),
                new WarTerritoryQueueFeed(2, 2, NOW, List.of()),
                null));
        assertEquals("unsupported_war_state", war.denied().code());
        assertNull(war.current());
    }

    @Test
    void theServerClockRunsOnItsOwnAndALateMessageCannotTurnItBack() {
        war.received(state(1, NOW));
        clock.addAndGet(10_000);
        assertEquals(NOW.plusSeconds(10), war.serverNow());
        war.received(state(2, NOW.plusSeconds(4)));
        assertEquals(NOW.plusSeconds(10), war.serverNow(), "that message was six seconds on its way");
        war.received(state(3, NOW.plusSeconds(11)));
        assertEquals(NOW.plusSeconds(11), war.serverNow());
        assertEquals(clock.get(), war.monotonicAt(war.serverNow()));

        war.outdate();
        war.received(state(4, NOW.plusSeconds(2)));
        assertEquals(NOW.plusSeconds(2), war.serverNow(), "a new connection sets the clock afresh");
    }

    private static WarState state(long revision, Instant serverTime) {
        return WarStates.state(new WarTerritoryQueueFeed(1, revision, serverTime, List.of()), null);
    }
}
