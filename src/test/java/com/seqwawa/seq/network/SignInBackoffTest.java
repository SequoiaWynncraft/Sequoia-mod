package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SignInBackoffTest {

    private final AtomicLong now = new AtomicLong(5_000_000);
    private final SignInBackoff backoff = new SignInBackoff(now::get);

    @Test
    void aSignInMayStartAtOnceBeforeAnyFailure() {
        assertEquals(0, backoff.waitMs());
    }

    @Test
    void aFailureHoldsTheNextSignInBackForTwoSeconds() {
        backoff.recordFailure();

        assertEquals(2_000, backoff.waitMs());
        now.addAndGet(1_999);
        assertEquals(1, backoff.waitMs());
        now.addAndGet(1);
        assertEquals(0, backoff.waitMs());
    }

    @Test
    void repeatedSignInFailuresStayWithinTheReconnectLimit() {
        for (int failure = 0; failure < 8; failure++) {
            backoff.recordFailure();
            assertTrue(backoff.waitMs() >= 2_000 && backoff.waitMs() <= 30_000);
        }
    }

    @Test
    void theWaitCountsFromTheLatestFailure() {
        backoff.recordFailure();
        now.addAndGet(10_000);

        backoff.recordFailure();

        assertEquals(4_000, backoff.waitMs());
    }

    @Test
    void resettingLetsTheNextSignInStartAtOnceAndStartsTheWaitsOver() {
        backoff.recordFailure();
        backoff.recordFailure();

        backoff.reset();

        assertEquals(0, backoff.waitMs());
        backoff.recordFailure();
        assertEquals(2_000, backoff.waitMs());
    }
}
