package com.seqwawa.seq.managers;

import java.time.Duration;
import java.util.List;

final class OwnRaids {

    static final long SHOWN_MS = Duration.ofMinutes(20).toMillis();

    record Shown(long count, int held, List<Long> holds) {}

    private OwnRaids() {}

    static Shown shown(long siteCount, long siteRaidsSeen, List<Long> holds, long nowMs) {
        List<Long> recent = holds.stream().filter(raidAtMs -> nowMs - raidAtMs < SHOWN_MS).toList();
        int counted = (int) Math.min(recent.size(), Math.max(0, siteRaidsSeen));
        List<Long> left = List.copyOf(recent.subList(counted, recent.size()));
        return new Shown(siteCount + left.size(), left.size(), left);
    }
}
