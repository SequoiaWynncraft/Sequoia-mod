package com.seqwawa.seq.images;

import java.util.LinkedHashSet;
import java.util.Set;

final class EmoteRelayout {
    static final int MAX_WAIT_TICKS = 10;

    private final Set<EmoteCache.Key> pending = new LinkedHashSet<>();
    private long first;
    private long last;

    void changed(EmoteCache.Key key, long tick) {
        if (pending.isEmpty()) first = tick;
        pending.add(key);
        last = tick;
    }

    Set<EmoteCache.Key> due(long tick) {
        if (pending.isEmpty() || (tick <= last && tick - first < MAX_WAIT_TICKS)) return Set.of();
        Set<EmoteCache.Key> keys = Set.copyOf(pending);
        pending.clear();
        return keys;
    }

    boolean waiting() {
        return !pending.isEmpty();
    }

    void clear() {
        pending.clear();
    }
}
