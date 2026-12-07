package com.seqwawa.seq.images;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Gathers emotes whose drawn width changed and hands them out once a burst of arrivals is over: at the end of
 * the first client tick in which none arrived, or {@link #MAX_WAIT_TICKS} after the first, whichever comes
 * sooner. So a message whose emotes arrive one after another is laid out again once, not once per emote.
 * Game thread only.
 */
final class EmoteRelayout {
    /** Longest a steady stream of arrivals holds the layout back: half a second. */
    static final int MAX_WAIT_TICKS = 10;

    private final Set<EmoteCache.Key> pending = new LinkedHashSet<>();
    private long first;
    private long last;

    /** Notes that {@code key}'s width changed during client tick {@code tick}. */
    void changed(EmoteCache.Key key, long tick) {
        if (pending.isEmpty()) first = tick;
        pending.add(key);
        last = tick;
    }

    /** At the end of client tick {@code tick}: the emotes to lay out again now, if the burst is over. */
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
