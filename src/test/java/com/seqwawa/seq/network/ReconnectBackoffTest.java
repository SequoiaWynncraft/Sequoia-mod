package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ReconnectBackoffTest {

    @Test
    void theWaitGrowsWithinNonOverlappingRangesThenStaysUnderThirtySeconds() {
        long[] ceilings = {1_000, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000};
        for (int attempt = 0; attempt < ceilings.length; attempt++) {
            long delay = ReconnectBackoff.delayMs(attempt);
            assertTrue(delay >= ceilings[attempt] * 3 / 4 && delay <= ceilings[attempt]);
        }
        assertTrue(ReconnectBackoff.delayMs(Integer.MAX_VALUE) <= 30_000);
    }
}
