package com.seqwawa.seq.map;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GuildTerritoryIndex {
    private static final Comparator<GuildTerritory> HIT_ORDER = Comparator
            .comparingDouble(GuildTerritory::area)
            .thenComparing(GuildTerritory::name);
    public static final GuildTerritoryIndex EMPTY = new GuildTerritoryIndex(List.of());

    private final List<GuildTerritory> territories;
    private final List<GuildTerritory> hitTestOrder;
    private final Map<String, GuildTerritory> territoriesByName;
    private final int contentHash;
    private final Long2ObjectOpenHashMap<List<GuildTerritory>> cells = new Long2ObjectOpenHashMap<>();

    public GuildTerritoryIndex(List<GuildTerritory> territories) {
        List<GuildTerritory> sorted = territories == null
                ? List.of()
                : territories.stream().sorted(Comparator.comparing(GuildTerritory::name)).toList();
        Map<String, GuildTerritory> byName = new LinkedHashMap<>();
        for (GuildTerritory territory : sorted) {
            byName.put(territory.name(), territory);
        }
        this.territories = List.copyOf(byName.values());
        this.hitTestOrder = this.territories.stream().sorted(HIT_ORDER).toList();
        this.territoriesByName = Map.copyOf(byName);
        this.contentHash = this.territories.hashCode();
        for (GuildTerritory territory : hitTestOrder) {
            MapBounds bounds = territory.bounds();
            int left = cell(bounds.minX()), right = cell(bounds.maxX());
            int top = cell(bounds.minZ()), bottom = cell(bounds.maxZ());
            // Fall back to the ordered scan for unbounded or unusually large rectangles.
            if ((long) right - left > 64 || (long) bottom - top > 64
                    || right == Integer.MAX_VALUE || bottom == Integer.MAX_VALUE) {
                cells.clear();
                break;
            }
            for (int x = left; x <= right; x++) {
                for (int z = top; z <= bottom; z++) {
                    cells.computeIfAbsent(key(x, z), ignored -> new ArrayList<>()).add(territory);
                }
            }
        }
    }

    private static int cell(double value) {
        return (int) Math.floor(value / 128);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private List<GuildTerritory> candidates(double x, double z) {
        return cells.isEmpty() ? hitTestOrder : cells.getOrDefault(key(cell(x), cell(z)), List.of());
    }

    Map<String, Integer> nodeCounts(List<GatheringNode> nodes) {
        Map<String, Integer> counts = new HashMap<>();
        for (GatheringNode node : nodes) {
            // A shared border contributes to both territories, unlike a mouse hit.
            for (GuildTerritory territory : candidates(node.x(), node.z())) {
                if (territory.contains(node.x(), node.z())) counts.merge(territory.name(), 1, Integer::sum);
            }
        }
        return Map.copyOf(counts);
    }

    public List<GuildTerritory> territories() {
        return territories;
    }

    public GuildTerritory territory(String name) {
        return name == null ? null : territoriesByName.get(name);
    }

    public GuildTerritory territoryAt(double x, double z) {
        for (GuildTerritory territory : candidates(x, z)) {
            if (territory.contains(x, z)) {
                return territory;
            }
        }
        return null;
    }

    public boolean containsAny(double x, double z) {
        return territoryAt(x, z) != null;
    }

    public int contentHash() {
        return contentHash;
    }
}
