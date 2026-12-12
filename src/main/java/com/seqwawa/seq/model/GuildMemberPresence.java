package com.seqwawa.seq.model;

import java.util.Locale;

public record GuildMemberPresence(
        String username,
        String uuid,
        GuildRank rank,
        String world,
        boolean sequoiaConnected,
        GuildMemberStats stats) {

    public GuildMemberPresence(
            String username, String uuid, GuildRank rank, String world, boolean sequoiaConnected) {
        this(username, uuid, rank, world, sequoiaConnected, GuildMemberStats.unknown());
    }

    public GuildMemberPresence {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        rank = rank == null ? GuildRank.RECRUIT : rank;
        world = world == null || world.isBlank() ? null : world.trim().toUpperCase(Locale.ROOT);
        stats = stats == null ? GuildMemberStats.unknown() : stats;
    }

    public String key() {
        return username.toLowerCase(Locale.ROOT);
    }

    public boolean hasWorld() {
        return world != null;
    }

    public GuildMemberPresence withSequoiaConnected(boolean connected) {
        return new GuildMemberPresence(username, uuid, rank, world, connected, stats);
    }

    public enum GuildRank {
        OWNER("Owner"),
        CHIEF("Chief"),
        STRATEGIST("Strategist"),
        CAPTAIN("Captain"),
        RECRUITER("Recruiter"),
        RECRUIT("Recruit");

        private final String displayName;

        GuildRank(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public static GuildRank fromApiKey(String key) {
            if (key == null) {
                return RECRUIT;
            }
            try {
                return valueOf(key.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return RECRUIT;
            }
        }
    }
}
