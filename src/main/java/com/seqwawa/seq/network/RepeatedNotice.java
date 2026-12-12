package com.seqwawa.seq.network;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

final class RepeatedNotice {

    private final long quietMs;
    private final LongSupplier clock;
    private final Map<String, Long> shownAt = new HashMap<>();

    RepeatedNotice(long quietMs, LongSupplier clock) {
        this.quietMs = quietMs;
        this.clock = clock;
    }

    synchronized boolean shouldShow(String message) {
        long now = clock.getAsLong();
        Long last = shownAt.get(message);
        if (last != null && now - last < quietMs) {
            return false;
        }
        shownAt.values().removeIf(at -> now - at >= quietMs);
        shownAt.put(message, now);
        return true;
    }
}
