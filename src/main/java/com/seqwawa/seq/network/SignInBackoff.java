package com.seqwawa.seq.network;

import java.util.Objects;
import java.util.function.LongSupplier;

final class SignInBackoff {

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
        long delay = failures < 2 ? 2_000L << failures : ReconnectBackoff.delayMs(failures + 1);
        failures++;
        notBeforeMs = clockMs.getAsLong() + delay;
    }

    synchronized void reset() {
        failures = 0;
        notBeforeMs = 0;
    }
}
