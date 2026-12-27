package com.seqwawa.seq.network;

import java.util.HashMap;
import java.util.Map;

enum OutboundMessageType {
    GET_CONNECTED("get_connected", Readiness.MEMBER, true, 0, null),
    BOMB_SHARE_REQUEST("bomb_share_request", Readiness.MEMBER, true, 5, "bomb share relays"),
    BOMB_SHARE_SUBMIT("bomb_share_submit", Readiness.MEMBER, true, 5, "bomb share relays"),
    TREASURY_OUT("treasury_out", Readiness.TREASURY, true, 1, null),
    GUILD_CHAT("guild_chat", Readiness.MEMBER, true, 20, "guild chat relays"),
    GUILD_MEMBERSHIP_EVENT("guild_membership_event", Readiness.MEMBER, true, 5, null),
    GUILD_JOIN("guild_join", Readiness.MEMBER, false, 0, null),
    GUILD_RANK_EVENT("guild_rank_event", Readiness.MEMBER, true, 0, null),
    GUILD_ALLIANCE_UPDATE("guild_alliance_update", Readiness.MEMBER, true, 0, null),
    GUILD_ALLIANCE_SNAPSHOT("guild_alliance_snapshot", Readiness.MEMBER, false, 0, null),
    GUILD_RAID_ANNOUNCEMENT("guild_raid_announcement", Readiness.MEMBER, true, 5, "raid completion relays"),
    GUILD_BANK_EVENT("guild_bank_event", Readiness.MEMBER, true, 10, "guild bank relays"),
    GUILD_STORAGE_SNAPSHOT("guild_storage_snapshot", Readiness.MEMBER, false, 10, null),
    GUILD_STORAGE_REWARD("guild_storage_reward", Readiness.MEMBER, false, 10, null),
    GUILD_WAR_QUEUE("guild_war_queue", Readiness.MEMBER, true, 5, "guild war tracking"),
    GUILD_WAR_QUEUE_CANCEL("guild_war_queue_cancel", Readiness.MEMBER, true, 5, "guild war tracking"),
    GUILD_WAR_SUBMISSION("guild_war_submission", Readiness.MEMBER, true, 5, "guild war tracking"),
    WAR_STATUS("war_status", Readiness.MEMBER, false, 5, null),
    WAR_TOWER_UPDATE("war_tower_update", Readiness.MEMBER, false, 5, null),
    PARTY_CLASS_UPDATE("party_class_update", Readiness.SIGNED_IN, true, 0, null),
    PARTY_SYNC_SNAPSHOT("party_sync_snapshot", Readiness.SIGNED_IN, true, 0, null),
    PARTY_SYNC_MEMBER_REMOVED("party_sync_member_removed", Readiness.SIGNED_IN, true, 0, null),
    TREASURY_AUTH_RESPONSE(TreasuryAuthResponse.TYPE, Readiness.NONE, false, 0, null);

    enum Readiness {
        NONE,
        SIGNED_IN,
        MEMBER,
        TREASURY
    }

    private static final Map<String, OutboundMessageType> BY_WIRE_NAME = new HashMap<>();

    static {
        for (OutboundMessageType type : values()) {
            BY_WIRE_NAME.put(type.wireName, type);
        }
    }

    private final String wireName;
    private final Readiness readiness;
    private final boolean throttled;
    private final int versionReminderEvery;
    private final String featureName;

    OutboundMessageType(
            String wireName, Readiness readiness, boolean throttled, int versionReminderEvery, String featureName) {
        this.wireName = wireName;
        this.readiness = readiness;
        this.throttled = throttled;
        this.versionReminderEvery = versionReminderEvery;
        this.featureName = featureName;
    }

    static OutboundMessageType of(String wireName) {
        return wireName == null ? null : BY_WIRE_NAME.get(wireName);
    }

    String wireName() {
        return wireName;
    }

    Readiness readiness() {
        return readiness;
    }

    boolean needsBearerSession() {
        return readiness == Readiness.SIGNED_IN || readiness == Readiness.MEMBER;
    }

    boolean memberOnly() {
        return readiness == Readiness.MEMBER;
    }

    boolean mainServerOnly() {
        return readiness != Readiness.NONE;
    }

    boolean throttled() {
        return throttled;
    }

    int versionReminderEvery() {
        return versionReminderEvery;
    }

    String featureName() {
        return featureName;
    }
}
