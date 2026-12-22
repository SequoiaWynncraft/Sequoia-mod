package com.seqwawa.seq.model.war;

import com.google.gson.annotations.SerializedName;

public record WarState(
        Denied denied,
        WarPlannerAccess access,
        @SerializedName("territory_queues") WarTerritoryQueueFeed territoryQueues,
        @SerializedName("guild_state") GuildWarState guildState) {

    public record Denied(String code, String message) {}

    public boolean isSupported() {
        return access != null && access.isSupported() && access.playerUuid() != null
                && territoryQueues != null && territoryQueues.isSupported() && territoryQueues.serverTime() != null
                && guildState != null && guildState.supported();
    }
}
