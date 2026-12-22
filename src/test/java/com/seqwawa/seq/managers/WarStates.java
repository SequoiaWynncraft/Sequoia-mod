package com.seqwawa.seq.managers;

import com.seqwawa.seq.model.war.GuildWarState;
import com.seqwawa.seq.model.war.WarPlannerAccess;
import com.seqwawa.seq.model.war.WarState;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed;
import java.time.Instant;
import java.util.List;

public final class WarStates {
    private WarStates() {}

    public static LiveWarState current(Instant now) {
        LiveWarState war = new LiveWarState(() -> 1_000L);
        war.received(state(now, null));
        return war;
    }

    static WarState state(Instant serverTime, Instant availableUntil) {
        return state(new WarTerritoryQueueFeed(1, 1, serverTime, List.of()), availableUntil);
    }

    static WarState state(WarTerritoryQueueFeed queues, Instant availableUntil) {
        return state(queues, availableUntil, new GuildWarState(
                1, 1, queues.serverTime(), null, null, null, null, null, null, null));
    }

    static WarState state(WarTerritoryQueueFeed queues, Instant availableUntil, GuildWarState guild) {
        return new WarState(
                null, new WarPlannerAccess(1, queues.serverTime(), "self-uuid", availableUntil), queues, guild);
    }

    static WarState denied(String code) {
        return new WarState(new WarState.Denied(code, "No."), null, null, null);
    }
}
