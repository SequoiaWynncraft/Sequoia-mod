package com.seqwawa.seq.network;

import java.util.Objects;
import java.util.function.LongSupplier;

final class SignInBackoff {

    private static final long BASE_MS = 2_000;
    private static final long CAP_MS = 60_000;
    private static final int MAX_DOUBLINGS = 5;

    private final LongSupplier clockMs;
    private int failures;
    private long notBeforeMs;

    SignInBackoff(LongSupplier clockMs) {
        this.clockMs = Objects.requireNonNull(clockMs, "clockMs");
    }

    synchronized long waitMs() {
        if (failures == 0) {
            return 0;
        }
        return Math.max(0, notBeforeMs - clockMs.getAsLong());
    }

    synchronized void recordFailure() {
        long delay = Math.min(BASE_MS << Math.min(failures, MAX_DOUBLINGS), CAP_MS);
        failures++;
        notBeforeMs = clockMs.getAsLong() + delay;
    }

    synchronized void reset() {
        failures = 0;
        notBeforeMs = 0;
    }
}
