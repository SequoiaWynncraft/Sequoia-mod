package com.seqwawa.seq.managers;

import java.time.Duration;
import java.util.Collection;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class GuildRaidActivityTracker {

    public static final Duration BUSY_WINDOW = Duration.ofMinutes(8);

    private static final Duration RETENTION = BUSY_WINDOW.multipliedBy(2);

    private static final Map<String, Long> LAST_COMPLETION_MS = new ConcurrentHashMap<>();

    private GuildRaidActivityTracker() {}

    public static void recordCompletion(Collection<String> usernames) {
        recordCompletion(usernames, System.currentTimeMillis());
    }

    static void recordCompletion(Collection<String> usernames, long completedAtMs) {
        if (usernames == null || usernames.isEmpty()) {
            return;
        }
        for (String username : usernames) {
            String key = normalize(username);
            if (key == null) {
                continue;
            }
            LAST_COMPLETION_MS.merge(key, completedAtMs, Math::max);
        }
        prune(completedAtMs);
    }

    public static long busyRemainingMillis(String username) {
        return busyRemainingMillis(username, System.currentTimeMillis());
    }

    static long busyRemainingMillis(String username, long nowMs) {
        String key = normalize(username);
        if (key == null) {
            return 0L;
        }
        Long completedAt = LAST_COMPLETION_MS.get(key);
        if (completedAt == null) {
            return 0L;
        }
        long remaining = completedAt + BUSY_WINDOW.toMillis() - nowMs;
        return Math.max(0L, remaining);
    }

    public static boolean isBusy(String username) {
        return busyRemainingMillis(username) > 0L;
    }

    private static void prune(long nowMs) {
        long cutoff = nowMs - RETENTION.toMillis();
        Iterator<Map.Entry<String, Long>> iterator = LAST_COMPLETION_MS.entrySet().iterator();
        while (iterator.hasNext()) {
            Long completedAt = iterator.next().getValue();
            if (completedAt == null || completedAt < cutoff) {
                iterator.remove();
            }
        }
    }

    private static String normalize(String username) {
        if (username == null) {
            return null;
        }
        String trimmed = username.trim();
        return trimmed.isEmpty() ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    static void reset() {
        LAST_COMPLETION_MS.clear();
    }
}
