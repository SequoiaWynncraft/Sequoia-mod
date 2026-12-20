package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class OwnRaidsTest {

    private static long at(int minutes, int seconds) {
        return 1_000_000 + (minutes * 60L + seconds) * 1_000;
    }

    @Test
    void aRaidTheSiteCountsLateIsMatchedBeforeAnythingExpires() {
        List<Long> holds = List.of(at(0, 0), at(5, 0));

        OwnRaids.Shown shown = OwnRaids.shown(11, 1, holds, at(20, 6));

        assertEquals(12, shown.count());
        assertEquals(List.of(at(5, 0)), shown.holds());
    }

    @Test
    void aReadBetweenExpiryAndTheLateCountChangesNothing() {
        OwnRaids.Shown expired = OwnRaids.shown(10, 0, List.of(at(0, 0), at(5, 0)), at(20, 1));
        assertEquals(11, expired.count());

        OwnRaids.Shown counted = OwnRaids.shown(11, 1, expired.holds(), at(20, 6));

        assertEquals(12, counted.count());
        assertEquals(List.of(at(5, 0)), counted.holds());
    }

    @Test
    void theYoungerRaidIsStillHeldAfterTheOlderWasCounted() {
        OwnRaids.Shown counted = OwnRaids.shown(11, 1, List.of(at(0, 0), at(12, 0)), at(18, 0));
        assertEquals(12, counted.count());

        OwnRaids.Shown later = OwnRaids.shown(11, 0, counted.holds(), at(22, 6));

        assertEquals(12, later.count());
        assertEquals(1, later.held());
        assertEquals(List.of(at(12, 0)), later.holds());
    }

    @Test
    void aRaidNeverCountedStopsShowingAfterTwentyMinutesAndIsForgottenAfterForty() {
        List<Long> holds = List.of(at(0, 0));

        assertEquals(11, OwnRaids.shown(10, 0, holds, at(19, 59)).count());
        assertEquals(10, OwnRaids.shown(10, 0, holds, at(20, 0)).count());
        assertEquals(10, OwnRaids.shown(10, 0, holds, at(21, 0)).count());
        assertEquals(holds, OwnRaids.shown(10, 0, holds, at(39, 59)).holds());
        assertEquals(List.of(), OwnRaids.shown(10, 0, holds, at(40, 0)).holds());
    }

    @Test
    void theSiteCountingMoreThanIsHeldLeavesNothingHeld() {
        OwnRaids.Shown shown = OwnRaids.shown(15, 5, List.of(at(0, 0), at(1, 0)), at(2, 0));

        assertEquals(15, shown.count());
        assertEquals(List.of(), shown.holds());
        assertEquals(10, OwnRaids.shown(10, -3, List.of(), at(2, 0)).count());
    }
}
