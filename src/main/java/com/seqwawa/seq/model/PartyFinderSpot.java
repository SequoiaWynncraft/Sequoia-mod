package com.seqwawa.seq.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record PartyFinderSpot(
        long listingId, List<String> raidShortNames, int occupiedSlots, int maxSize, boolean open, List<String> memberUuids) {

    public PartyFinderSpot {
        raidShortNames = raidShortNames == null ? List.of() : List.copyOf(raidShortNames);
        memberUuids = memberUuids == null
                ? List.of()
                : memberUuids.stream()
                        .map(RaidProfilesResponse::normalizeUuid)
                        .filter(uuid -> uuid != null)
                        .toList();
    }

    public boolean isFull() {
        return maxSize > 0 && occupiedSlots >= maxSize;
    }

    public boolean isJoinable() {
        return open && !isFull();
    }

    public String label() {
        String raid = raidShortNames.isEmpty()
                ? "?"
                : raidShortNames.size() == 1
                        ? raidShortNames.get(0)
                        : raidShortNames.get(0) + "+" + (raidShortNames.size() - 1);
        return "PF " + raid + " " + occupiedSlots + "/" + maxSize;
    }

    public static Map<String, PartyFinderSpot> indexByMember(List<PartyFinderSpot> spots) {
        if (spots == null || spots.isEmpty()) {
            return Map.of();
        }
        Map<String, PartyFinderSpot> byUuid = new HashMap<>();
        for (PartyFinderSpot spot : spots) {
            if (spot == null) {
                continue;
            }
            for (String uuid : spot.memberUuids()) {
                byUuid.putIfAbsent(uuid, spot);
            }
        }
        return Map.copyOf(byUuid);
    }
}
