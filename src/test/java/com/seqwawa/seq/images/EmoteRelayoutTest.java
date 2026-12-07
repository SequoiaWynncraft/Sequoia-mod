package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class EmoteRelayoutTest {
    private static final EmoteCache.Key HAPPY = new EmoteCache.Key(1, false);
    private static final EmoteCache.Key HYPE = new EmoteCache.Key(2, true);

    private final EmoteRelayout relayout = new EmoteRelayout();

    @Test
    void nothingChangedLaysNothingOut() {
        assertEquals(Set.of(), relayout.due(0));
        assertFalse(relayout.waiting());
    }

    @Test
    void anArrivalIsLaidOutAtTheEndOfTheNextTick() {
        relayout.changed(HAPPY, 5);
        assertEquals(Set.of(), relayout.due(5), "not the tick it arrived in, when more may follow");
        assertTrue(relayout.waiting());
        assertEquals(Set.of(HAPPY), relayout.due(6));
        assertEquals(Set.of(), relayout.due(7), "once");
        assertFalse(relayout.waiting());
    }

    @Test
    void aBurstIsLaidOutOnceAfterItsLastArrival() {
        relayout.changed(HAPPY, 5);
        assertEquals(Set.of(), relayout.due(5));
        relayout.changed(HYPE, 6);
        relayout.changed(HAPPY, 6);
        assertEquals(Set.of(), relayout.due(6));
        assertEquals(Set.of(HAPPY, HYPE), relayout.due(7));
    }

    @Test
    void aSteadyStreamStillLaysOutEveryHalfSecond() {
        for (long tick = 0; tick < EmoteRelayout.MAX_WAIT_TICKS; tick++) {
            relayout.changed(new EmoteCache.Key(tick + 1, false), tick);
            assertEquals(Set.of(), relayout.due(tick), "tick " + tick);
        }
        long tick = EmoteRelayout.MAX_WAIT_TICKS;
        relayout.changed(new EmoteCache.Key(999, true), tick);
        assertEquals(EmoteRelayout.MAX_WAIT_TICKS + 1, relayout.due(tick).size());
    }

    @Test
    void clearingDropsWhatWasWaiting() {
        relayout.changed(HAPPY, 1);
        relayout.clear();
        assertEquals(Set.of(), relayout.due(3));
    }
}
