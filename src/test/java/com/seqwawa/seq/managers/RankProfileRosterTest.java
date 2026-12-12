package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.model.RankProfilesResponse;
import com.seqwawa.seq.network.ApiClient.RankSnapshot;
import com.seqwawa.seq.network.TestApiClients;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RankProfileRosterTest {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-18T20:00:00Z"), ZoneOffset.UTC);

    private final TickQueue ticks = new TickQueue(() -> 0);

    private RankProfileRoster roster(Path cachePath, Supplier<CompletableFuture<RankProfilesResponse>> fetch) {
        RankProfileRoster roster = new RankProfileRoster(cachePath,
                ignored -> fetch.get().thenApply(value -> new RankSnapshot(value, null)),
                ignored -> {}, Runnable::run, ticks, () -> 0, CLOCK);
        ticks.runDue();
        return roster;
    }

    private String refresh(RankProfileRoster roster) {
        CompletableFuture<String> result = roster.refreshAsync().thenApply(Notice::text);
        ticks.runDue();
        return result.join();
    }

    @Test
    void validRefreshPublishesAndCachesTheSnapshot(@TempDir Path tempDir) throws IOException {
        Path cachePath = tempDir.resolve("cache/rank-profiles.json");
        RankProfilesResponse remote = validSnapshot("RemotePlayer");
        RankProfileRoster roster = roster(cachePath, () -> CompletableFuture.completedFuture(remote));

        String result = refresh(roster);

        assertEquals("Rank profiles refreshed: 1 profiles.", result);
        assertEquals(remote, roster.current().roster());
        assertEquals(remote, GSON.fromJson(Files.readString(cachePath), RankProfilesResponse.class));
        assertTrue(roster.status().contains("status=loaded 1 profiles"));
        assertTrue(roster.status().contains("last refresh=2026-11-18T20:00:00Z"));
    }

    @Test
    void revalidationUsesOnlyAcceptedTagsAndKeepsBadgeRetries(@TempDir Path tempDir) throws Exception {
        var requests = new ArrayList<String>();
        var first = validSnapshot("First");
        var second = validSnapshot("Second");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/rank-profiles", exchange -> {
            try (exchange) {
                requests.add(exchange.getRequestHeaders().getFirst("If-None-Match"));
                int attempt = requests.size();
                if (attempt == 3) {
                    exchange.sendResponseHeaders(304, -1);
                    return;
                }
                if (attempt <= 2) exchange.getResponseHeaders().set("ETag", attempt == 1 ? "\"a\"" : "\"bad\"");
                byte[] body = switch (attempt) {
                    case 1 -> GSON.toJson(first).getBytes(StandardCharsets.UTF_8);
                    case 2 -> "{}".getBytes(StandardCharsets.UTF_8);
                    default -> GSON.toJson(second).getBytes(StandardCharsets.UTF_8);
                };
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var api = TestApiClients.at("http://127.0.0.1:" + server.getAddress().getPort() + "/api");
            var assets = new ArrayList<RankProfilesResponse.Catalog>();
            var pending = new LinkedBlockingQueue<Runnable>();
            var cache = tempDir.resolve("ranks.json");
            var roster = new RankProfileRoster(cache, api::getRecognizedRankProfiles,
                    assets::add, Runnable::run, pending::add, () -> 0, CLOCK);
            pending.remove().run();
            RankProfileRoster.Indexed original = null;
            for (int i = 1; i <= 5; i++) {
                var result = roster.refreshAsync();
                var completed = pending.poll(5, TimeUnit.SECONDS);
                assertNotNull(completed);
                completed.run();
                assertEquals(i == 2, result.join().text().contains("failed"));
                if (i == 1) {
                    original = roster.current();
                    Files.setLastModifiedTime(cache, FileTime.fromMillis(0));
                }
                if (i == 3) {
                    assertSame(original, roster.current());
                    assertEquals(0, Files.getLastModifiedTime(cache).toMillis());
                    assertEquals(2, assets.size());
                }
            }
            assertEquals(Arrays.asList(null, "\"a\"", "\"a\"", "\"a\"", null), requests);
            assertEquals(second, roster.current().roster());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void invalidRefreshPreservesTheLastGoodSnapshotAndCache(@TempDir Path tempDir) throws IOException {
        RankProfilesResponse cached = validSnapshot("CachedPlayer");

        int caseNumber = 0;
        for (RankProfilesResponse invalid : invalidSnapshots()) {
            Path cachePath = tempDir.resolve("case-" + caseNumber++).resolve("rank-profiles.json");
            Files.createDirectories(cachePath.getParent());
            String cachedJson = GSON.toJson(cached);
            Files.writeString(cachePath, cachedJson);

            RankProfileRoster roster = roster(cachePath, () -> CompletableFuture.completedFuture(invalid));

            String result = refresh(roster);

            assertTrue(result.startsWith("Rank profile refresh failed; using cached profiles."));
            assertEquals(cached, roster.current().roster(), "invalid refresh must not publish a second snapshot");
            assertEquals(cachedJson, Files.readString(cachePath), "invalid refresh must not replace the cache");
            assertTrue(roster.status().contains("status=refresh failed"));
        }
    }

    @Test
    void invalidCacheIsNotPublishedAndCanBeReplacedByAValidRefresh(@TempDir Path tempDir) throws IOException {
        Path cachePath = tempDir.resolve("rank-profiles.json");
        Files.writeString(cachePath, "null");
        RankProfilesResponse remote = validSnapshot("RecoveredPlayer");
        RankProfileRoster roster = roster(cachePath, () -> CompletableFuture.completedFuture(remote));

        assertNull(roster.current());
        assertTrue(roster.status().contains("status=cache load failed"));
        assertEquals("null", Files.readString(cachePath));

        refresh(roster);

        assertEquals(remote, roster.current().roster());
        assertEquals(remote, GSON.fromJson(Files.readString(cachePath), RankProfilesResponse.class));
    }

    @Test
    void aCacheReadThatFinishesAfterARefreshDoesNotReplaceIt(@TempDir Path tempDir) throws IOException {
        Path cachePath = tempDir.resolve("rank-profiles.json");
        Files.writeString(cachePath, GSON.toJson(validSnapshot("CachedPlayer")));
        RankProfilesResponse remote = validSnapshot("RemotePlayer");
        ArrayDeque<Runnable> disk = new ArrayDeque<>();
        RankProfileRoster roster = new RankProfileRoster(
                cachePath, ignored -> CompletableFuture.completedFuture(new RankSnapshot(remote, null)),
                ignored -> {}, disk::add, ticks, () -> 0, CLOCK);

        var refreshed = roster.refreshAsync();
        disk.removeLast().run();
        ticks.runDue();
        assertEquals("Rank profiles refreshed: 1 profiles.", refreshed.join().text());
        while (!disk.isEmpty()) disk.remove().run();
        ticks.runDue();

        assertEquals(remote, roster.current().roster(), "the slow cache read is not shown over the fresh roster");
        assertEquals(remote, GSON.fromJson(Files.readString(cachePath), RankProfilesResponse.class));
    }

    @Test
    void aRefreshCommandWhileOneRunsSaysSo(@TempDir Path tempDir) {
        CompletableFuture<RankProfilesResponse> pending = new CompletableFuture<>();
        RankProfileRoster roster = roster(tempDir.resolve("rank-profiles.json"), () -> pending);
        roster.tick();

        assertEquals("Rank profile refresh already running.", roster.refreshAsync().join().text());
        assertTrue(roster.status().contains("status=refreshing"));
    }

    private static List<RankProfilesResponse> invalidSnapshots() {
        return Arrays.asList(
                null,
                new RankProfilesResponse(2, catalog(), List.of()),
                new RankProfilesResponse(1, null, List.of()),
                new RankProfilesResponse(1, catalog(), null));
    }

    private static RankProfilesResponse validSnapshot(String username) {
        RankProfilesResponse.Profile profile = new RankProfilesResponse.Profile(
                null,
                new RankProfilesResponse.MinecraftIdentity("00000000-0000-0000-0000-000000000001", username),
                List.of(),
                List.of(),
                null);
        return new RankProfilesResponse(1, catalog(), List.of(profile));
    }

    private static RankProfilesResponse.Catalog catalog() {
        return new RankProfilesResponse.Catalog(List.of(), List.of(), List.of());
    }
}
