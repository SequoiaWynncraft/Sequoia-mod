package com.seqwawa.seq.managers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

final class OwnRaids {

    static final long SHOWN_MS = Duration.ofMinutes(20).toMillis();
    static final long MATCHED_MS = 2 * SHOWN_MS;

    record Shown(long count, int held, List<Long> holds) {}

    private OwnRaids() {}

    static Shown shown(long siteCount, long siteRaidsSeen, List<Long> holds, long nowMs) {
        int counted = (int) Math.min(holds.size(), Math.max(0, siteRaidsSeen));
        List<Long> left = new ArrayList<>(holds.subList(counted, holds.size()));
        left.removeIf(raidAtMs -> nowMs - raidAtMs >= MATCHED_MS);
        int held = (int) left.stream().filter(raidAtMs -> nowMs - raidAtMs < SHOWN_MS).count();
        return new Shown(siteCount + held, held, List.copyOf(left));
    }
}
