package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.war.WarState;
import java.time.Duration;
import java.time.Instant;
import java.util.function.LongSupplier;

public final class LiveWarState {

    public enum Standing {
        WAITING,
        CURRENT,
        OUTDATED,
        DENIED
    }

    private static final String NOTHING_FRESH = "war_state_unavailable";
    private static final Held NOTHING = new Held(Standing.WAITING, null, 0L);
    private static final WarState.Denied UNSUPPORTED =
            new WarState.Denied("unsupported_war_state", "Update the Sequoia mod to see war data.");

    private final LongSupplier monotonicMs;
    private volatile Held held = NOTHING;
    private volatile long serverAheadMs = Long.MIN_VALUE;

    public LiveWarState(LongSupplier monotonicMs) {
        this.monotonicMs = monotonicMs;
    }

    public void received(WarState state) {
        Standing before = held.standing();
        long now = monotonicMs.getAsLong();
        if (state.denied() != null && NOTHING_FRESH.equals(state.denied().code()) && before != Standing.WAITING) {
            outdate();
            return;
        }
        if (state.denied() != null || !state.isSupported()) {
            WarState.Denied denied = state.denied() != null ? state.denied() : UNSUPPORTED;
            become(new Held(Standing.DENIED, new WarState(denied, null, null, null), now));
            return;
        }
        long ahead = state.territoryQueues().serverTime().toEpochMilli() - now;
        serverAheadMs = before == Standing.CURRENT ? Math.max(serverAheadMs, ahead) : ahead;
        become(new Held(Standing.CURRENT, state, now));
    }

    public void outdate() {
        Held last = held;
        if (last.standing() == Standing.CURRENT) {
            become(new Held(Standing.OUTDATED, last.state(), monotonicMs.getAsLong()));
        }
    }

    public void clear() {
        become(NOTHING);
    }

    public Standing standing() {
        return held.standing();
    }

    public WarState current() {
        Held now = held;
        return now.standing() == Standing.CURRENT ? now.state() : null;
    }

    public WarState lastKnown() {
        Held now = held;
        return now.standing() == Standing.DENIED ? null : now.state();
    }

    public WarState.Denied denied() {
        Held now = held;
        return now.standing() == Standing.DENIED ? now.state().denied() : null;
    }

    public Duration outdatedFor() {
        Held now = held;
        return now.standing() == Standing.OUTDATED
                ? Duration.ofMillis(monotonicMs.getAsLong() - now.sinceMs())
                : Duration.ZERO;
    }

    public Instant serverNow() {
        return serverTimeAt(monotonicMs.getAsLong());
    }

    public Instant serverTimeAt(long monotonic) {
        return serverAheadMs == Long.MIN_VALUE ? Instant.now() : Instant.ofEpochMilli(monotonic + serverAheadMs);
    }

    public long monotonicAt(Instant serverTime) {
        return serverTime.toEpochMilli() - serverAheadMs;
    }

    private void become(Held next) {
        Held before = held;
        held = next;
        if (before.standing() != next.standing()) {
            SeqClient.LOGGER.info("[WarState] {} -> {}{}", before.standing(), next.standing(),
                    next.standing() == Standing.DENIED ? " " + next.state().denied().code() : "");
        }
    }

    private record Held(Standing standing, WarState state, long sinceMs) {}
}
