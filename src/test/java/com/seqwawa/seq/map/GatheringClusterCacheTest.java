package com.seqwawa.seq.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GatheringClusterCacheTest {
    private final GatheringClusterCache cache = GatheringClusterCache.getInstance();
    private final EnumMap<GatheringProfession, Boolean> professions = new EnumMap<>(GatheringProfession.class);
    private final GuildTerritoryIndex territories = new GuildTerritoryIndex(List.of(
            GuildTerritory.fromCorners("West", 0, 0, 10, 10),
            GuildTerritory.fromCorners("East", 10, 0, 20, 10)));
    private final List<GatheringNode> nodes = List.of(
            node(9, 5, "OAK"),
            node(11, 5, "OAK"),
            node(100, 100, "BIRCH"));

    @BeforeEach
    void setUp() {
        cache.clear();
        for (GatheringProfession profession : GatheringProfession.values()) {
            professions.put(profession, true);
        }
    }

    @Test
    void appliesAllAnyAndSelectedTerritoryScopesBeforeClustering() {
        GatheringClusterCache.Result all = analyze(GatheringAnalysisScope.ALL, null);
        GatheringClusterCache.Result any = analyze(GatheringAnalysisScope.ANY_TERRITORY, null);
        GatheringClusterCache.Result west = analyze(GatheringAnalysisScope.SELECTED_TERRITORY, "West");
        GatheringClusterCache.Result noSelection = analyze(GatheringAnalysisScope.SELECTED_TERRITORY, null);

        assertEquals(3, all.filteredNodes().size());
        assertEquals(List.of("BIRCH", "OAK"), all.resourceOptions());
        assertEquals(2, any.filteredNodes().size());
        assertEquals(List.of("OAK"), any.resourceOptions());
        assertEquals(1, west.filteredNodes().size());
        assertEquals(0, noSelection.filteredNodes().size());
    }

    @Test
    void anyTerritoryClustersCanSpanAdjacentBorders() {
        GatheringClusterCache.Result result = analyze(GatheringAnalysisScope.ANY_TERRITORY, null);

        assertEquals(1, result.clusters().size());
        assertEquals(2, result.clusters().getFirst().nodeCount());
        assertEquals(List.of(9, 11), result.clusters().getFirst().nodes().stream()
                .map(GatheringNode::x)
                .sorted()
                .toList());
    }

    @Test
    void cacheSeparatesScopesAndPreservesResultIdentityForRepeatedRequests() {
        GatheringClusterCache.Result firstAll = analyze(GatheringAnalysisScope.ALL, null);
        GatheringClusterCache.Result secondAll = analyze(GatheringAnalysisScope.ALL, null);
        GatheringClusterCache.Result any = analyze(GatheringAnalysisScope.ANY_TERRITORY, null);

        assertSame(firstAll, secondAll);
        assertNotSame(firstAll, any);
        assertEquals(2, cache.size());
    }

    private GatheringClusterCache.Result analyze(GatheringAnalysisScope scope, String selectedTerritory) {
        return cache.request(
                nodes,
                Set.of(),
                professions,
                territories,
                scope,
                selectedTerritory,
                ClusterScoreMode.FOUR_TICK,
                3,
                2).join();
    }

    private static GatheringNode node(int x, int z, String resource) {
        return new GatheringNode(x, 64, z, 0, "NODE", resource, 1);
    }

    @Test
    void workerUsesFrozenFiltersAndSeparatesDatasets() {
        var jobs = new java.util.ArrayDeque<Runnable>();
        var local = new GatheringClusterCache(jobs::add);
        var source = java.util.Collections.nCopies(128, node(10, 5, "OAK"));
        var immutable = List.copyOf(source);
        var first = local.request(immutable, Set.of(), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2);
        assertSame(first, local.request(immutable, Set.of(), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2));
        professions.put(GatheringProfession.WOODCUTTING, false);
        jobs.remove().run();
        var latest = local.request(nodes, Set.of(), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2);
        assertEquals(0, latest.join().filteredNodes().size());
        assertEquals(128, first.join().filteredNodes().size());
        assertEquals(java.util.Map.of("West", 128, "East", 128), first.join().territoryCounts());
        assertSame(latest, local.request(nodes, Set.of(), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2));
    }

    @Test
    void replacesQueuedFiltersAndDatasetsWithoutBuildingABacklog() {
        var jobs = new java.util.ArrayDeque<Runnable>();
        var local = new GatheringClusterCache(jobs::add);
        var source = List.copyOf(java.util.Collections.nCopies(128, node(10, 5, "OAK")));
        var first = local.request(source, Set.of("OAK"), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2);
        var second = local.request(source, Set.of("BIRCH"), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2);
        assertTrue(first.isCancelled());
        local.clear();
        assertTrue(second.isCancelled());
        var latest = local.request(source, Set.of("OAK"), professions, territories,
                GatheringAnalysisScope.ALL, null, ClusterScoreMode.FOUR_TICK, 3, 2);
        assertEquals(1, jobs.size());
        jobs.remove().run();
        assertEquals(128, latest.join().filteredNodes().size());
    }

    @Test
    void traversesNegativeAndPositiveCellsInOriginalInputOrder() {
        var origin = node(0, 0, "OAK");
        var east = node(3, 0, "OAK");
        var west = node(-3, 0, "OAK");
        var remote = node(6, 0, "OAK");
        var clusters = GatheringNodeClusterer.analyze(List.of(origin, remote, east, west, origin),
                3, 2, ClusterScoreMode.FOUR_TICK);
        assertEquals(List.of(origin, east, west, origin, remote), clusters.getFirst().nodes());
        assertEquals(1.8, clusters.getFirst().averageSpacing(), 0.00001);
    }
}
