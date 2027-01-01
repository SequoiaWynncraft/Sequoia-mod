package com.seqwawa.seq.map;

import com.google.common.base.Suppliers;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class GatheringClusterCache {
    private static final int MAX_ENTRIES = 32;
    private static final GatheringClusterCache INSTANCE = new GatheringClusterCache(
            Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("seq-gathering").factory()));

    private final Executor worker;
    private final Map<Key, CompletableFuture<Result>> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, CompletableFuture<Result>> eldest) {
            return size() > MAX_ENTRIES;
        }
    };
    private List<GatheringNode> source;
    private GuildTerritoryIndex territories;
    private Supplier<Map<String, Integer>> counts;
    private Job pending;

    private record Job(Supplier<Result> analyze, CompletableFuture<Result> result) {}

    public GatheringClusterCache(Executor worker) {
        this.worker = worker;
    }

    public static GatheringClusterCache getInstance() {
        return INSTANCE;
    }

    public synchronized CompletableFuture<Result> request(
            List<GatheringNode> sourceNodes,
            Set<String> resourceFilters,
            EnumMap<GatheringProfession, Boolean> professionToggles,
            GuildTerritoryIndex territoryIndex,
            GatheringAnalysisScope analysisScope,
            String selectedTerritoryName,
            ClusterScoreMode scoreMode,
            int eps,
            int minSamples) {
        // The service publishes List.copyOf snapshots. Copy mutable callers before retaining them.
        List<GatheringNode> nodes = List.copyOf(sourceNodes);
        GuildTerritoryIndex index = territoryIndex == null ? GuildTerritoryIndex.EMPTY : territoryIndex;
        if (nodes != source || index != territories) {
            clear();
            source = nodes;
            territories = index;
            counts = Suppliers.memoize(() -> index.nodeCounts(nodes));
        }
        Set<String> resources = resourceFilters == null || resourceFilters.isEmpty() ? Set.of()
                : resourceFilters.stream().map(String::trim).filter(r -> !r.isEmpty()).collect(Collectors.toUnmodifiableSet());
        Key key = new Key(resources, new EnumMap<>(professionToggles),
                analysisScope == null ? GatheringAnalysisScope.ALL : analysisScope,
                selectedTerritoryName == null ? "" : selectedTerritoryName.trim(), scoreMode, eps, minSamples);
        var cached = cache.get(key);
        if (cached != null && !cached.isCompletedExceptionally()) return cached;
        var totals = counts;
        Supplier<Result> work = () -> analyze(nodes, index, key, totals.get());
        var result = new CompletableFuture<Result>();
        cache.put(key, result);
        if (nodes.size() < 128) {
            result.completeAsync(work, Runnable::run);
        } else {
            // Only the latest queued view matters, even across map close/reopen.
            boolean scheduled = pending != null;
            if (scheduled) pending.result().cancel(false);
            pending = new Job(work, result);
            if (!scheduled) worker.execute(this::runPending);
        }
        return result;
    }

    private void runPending() {
        Job job;
        synchronized (this) {
            job = pending;
            pending = null;
        }
        // A cancelled future skips its supplier. Never hold the cache lock while clustering.
        job.result().completeAsync(job.analyze(), Runnable::run);
    }

    private static Result analyze(List<GatheringNode> nodes, GuildTerritoryIndex index, Key key,
            Map<String, Integer> totals) {
        GuildTerritory selected = index.territory(key.selectedTerritoryName());
        List<GatheringNode> scopedNodes = switch (key.scope()) {
            case ALL -> nodes;
            case ANY_TERRITORY -> nodes.stream().filter(node -> index.containsAny(node.x(), node.z())).toList();
            case SELECTED_TERRITORY -> selected == null ? List.of()
                    : nodes.stream().filter(node -> selected.contains(node.x(), node.z())).toList();
        };
        List<GatheringNode> filteredNodes = scopedNodes.stream()
                .filter(node -> key.resources().isEmpty() || key.resources().contains(node.resource()))
                .filter(node -> key.professions().getOrDefault(node.profession(), true))
                .toList();
        List<String> options = scopedNodes.stream().map(GatheringNode::resource).distinct().sorted().toList();
        var clusters = GatheringNodeClusterer.analyze(filteredNodes, key.eps(), key.minSamples(), key.scoreMode());
        return new Result(filteredNodes, clusters, options, totals);
    }

    public synchronized void clear() {
        if (pending != null) pending.result().cancel(false);
        cache.clear();
        source = null;
        territories = null;
        counts = null;
    }

    public synchronized int size() {
        return cache.size();
    }

    public record Result(List<GatheringNode> filteredNodes, List<GatheringNodeCluster> clusters,
            List<String> resourceOptions, Map<String, Integer> territoryCounts) {}

    private record Key(Set<String> resources, EnumMap<GatheringProfession, Boolean> professions,
            GatheringAnalysisScope scope, String selectedTerritoryName, ClusterScoreMode scoreMode,
            int eps, int minSamples) {}
}
