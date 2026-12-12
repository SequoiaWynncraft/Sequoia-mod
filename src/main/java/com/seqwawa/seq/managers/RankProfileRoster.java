package com.seqwawa.seq.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.client.Background;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.Refreshable;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.RankProfilesResponse;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.ApiClient.RankSnapshot;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import net.fabricmc.loader.api.FabricLoader;

public final class RankProfileRoster {
    static final long REFRESH_INTERVAL_MS = 5 * 60 * 1000L;

    private static RankProfileRoster instance;

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path cachePath;
    private final Executor disk;
    private final Clock clock;
    private final Refreshable<Indexed> profiles;
    private final Consumer<RankProfilesResponse.Catalog> refreshAssets;
    private volatile Instant lastSuccessfulRefresh;
    private volatile String cacheStatus = "not loaded";
    private String savedEtag;

    record Indexed(RankSnapshot snapshot, DiscordRankService.Index ranks, LeaderboardBadgeService.Index badges) {
        Indexed(RankSnapshot snapshot) {
            this(snapshot, DiscordRankService.parseProfiles(snapshot.roster()),
                    LeaderboardBadgeService.parseProfiles(snapshot.roster()));
        }

        RankProfilesResponse roster() {
            return snapshot.roster();
        }

        int size() {
            return roster().profiles().size();
        }
    }

    private RankProfileRoster() {
        this(defaultCachePath(), ApiClient.getInstance()::getRecognizedRankProfiles, RankProfileBadgeAssetCache::refresh,
                Background.disk(), ClientThread.executor(), Clocks::monotonicMillis, Clock.systemUTC());
    }

    RankProfileRoster(Path cachePath, Function<RankSnapshot, CompletableFuture<RankSnapshot>> fetchProfiles,
            Consumer<RankProfilesResponse.Catalog> refreshAssets, Executor disk, Executor handBack,
            LongSupplier millis, Clock clock) {
        this.cachePath = Objects.requireNonNull(cachePath, "cachePath");
        this.refreshAssets = refreshAssets;
        this.disk = Objects.requireNonNull(disk, "disk");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.profiles = Refreshable.builder("rank profiles", () -> fetch(fetchProfiles))
                .clock(millis)
                .handBack(handBack)
                .refreshEveryMs(REFRESH_INTERVAL_MS)
                .whenFetched(this::fetched)
                .whenFailed(failure -> SeqClient.LOGGER.debug(
                        "[RankProfiles] Failed to refresh roster: {}", rootMessage(failure)))
                .build();
        loadCache(handBack);
    }

    public static synchronized RankProfileRoster getInstance() {
        if (instance == null) {
            instance = new RankProfileRoster();
        }
        return instance;
    }

    Indexed current() {
        return profiles.value();
    }

    private CompletableFuture<Indexed> fetch(Function<RankSnapshot, CompletableFuture<RankSnapshot>> request) {
        Indexed current = current();
        RankSnapshot previous = current == null ? null : current.snapshot();
        return request.apply(previous).thenApplyAsync(snapshot ->
                current != null && snapshot == previous ? current : new Indexed(snapshot), disk);
    }

    public void tick() {
        profiles.request();
    }

    public CompletableFuture<Notice> refreshAsync() {
        if (!profiles.force()) {
            return CompletableFuture.completedFuture(NoticeTopic.DEBUG.normal("Rank profile refresh already running."));
        }
        return profiles.settled().thenApply(state -> state.failure() == null
                ? NoticeTopic.DEBUG.normal("Rank profiles refreshed: " + state.value().size() + " profiles.")
                : NoticeTopic.DEBUG.error(
                        "Rank profile refresh failed; using cached profiles. Cause: " + rootMessage(state.failure())));
    }

    public String status() {
        var state = profiles.state();
        int count = state.hasValue() ? state.value().size() : 0;
        String phase = state.loading() ? "refreshing"
                : state.failure() != null ? "refresh failed"
                : lastSuccessfulRefresh != null ? "loaded " + count + " profiles"
                : cacheStatus;
        String refreshed = lastSuccessfulRefresh == null ? "never" : lastSuccessfulRefresh.toString();
        return "roster=" + count + " profiles | status=" + phase + " | last refresh=" + refreshed;
    }

    private void fetched(Indexed indexed) {
        lastSuccessfulRefresh = clock.instant();
        disk.execute(() -> writeCache(indexed.snapshot()));
        refreshAssets.accept(indexed.roster().catalog());
    }

    private void loadCache(Executor handBack) {
        CompletableFuture.supplyAsync(this::readCache, disk).whenComplete((cached, failure) -> handBack.execute(() -> {
            if (failure != null) {
                cacheStatus = "cache load failed";
                SeqClient.LOGGER.warn("[RankProfiles] Failed to load the cached roster.", failure);
            } else if (cached == null) {
                cacheStatus = "no cache";
            } else if (profiles.seed(cached)) {
                cacheStatus = "loaded " + cached.size() + " cached profiles";
                refreshAssets.accept(cached.roster().catalog());
            }
        }));
    }

    private Indexed readCache() {
        if (!Files.isRegularFile(cachePath)) {
            return null;
        }
        try {
            var response = gson.fromJson(Files.readString(cachePath), RankProfilesResponse.class);
            return new Indexed(new RankSnapshot(response, null));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private void writeCache(RankSnapshot snapshot) {
        if (snapshot.etag() != null && snapshot.etag().equals(savedEtag)) return;
        try {
            Files.createDirectories(cachePath.getParent());
            Path temp = cachePath.resolveSibling(cachePath.getFileName() + ".tmp");
            Files.writeString(temp, gson.toJson(snapshot.roster()));
            try {
                Files.move(temp, cachePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, cachePath, StandardCopyOption.REPLACE_EXISTING);
            }
            savedEtag = snapshot.etag();
        } catch (IOException exception) {
            SeqClient.LOGGER.warn("[RankProfiles] Failed to write the roster cache.", exception);
        }
    }

    private static Path defaultCachePath() {
        return FabricLoader.getInstance()
                .getGameDir()
                .resolve("config")
                .resolve("sequoia")
                .resolve("cache")
                .resolve("rank-profiles.json");
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && current.getCause() != null) {
            current = current.getCause();
        }
        String message = current == null ? null : current.getMessage();
        if (message == null || message.isBlank()) {
            return current == null ? "unknown" : current.getClass().getSimpleName();
        }
        return message.replace('\n', ' ').replace('\r', ' ').toLowerCase(Locale.ROOT);
    }
}
