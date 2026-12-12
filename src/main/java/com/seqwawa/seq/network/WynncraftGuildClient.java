package com.seqwawa.seq.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.seqwawa.seq.model.GuildMemberPresence;
import com.seqwawa.seq.model.GuildMemberStats;
import com.seqwawa.seq.model.KnownGuildMember;
import com.seqwawa.seq.model.RaidCatalog;
import com.seqwawa.seq.model.RaidPerformance;
import com.seqwawa.seq.model.RaidType;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class WynncraftGuildClient {

    private static final String API_BASE = "https://api.wynncraft.com/v3";
    private static final String USER_AGENT = "Sequoia-mod/" + ClientVersion.resolveInstalledVersion();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration RETRY_TIMEOUT = Duration.ofSeconds(45);

    /**
     * Upstream caches the guild endpoint for two minutes ({@code Cache-Control:
     * max-age=120}); asking every minute picks a new copy up within a minute of it.
     */
    public static final Duration MINIMUM_REFRESH_INTERVAL = Duration.ofSeconds(60);

    private static WynncraftGuildClient instance;

    private final HttpClient httpClient;

    public static synchronized WynncraftGuildClient getInstance() {
        if (instance == null) {
            instance = new WynncraftGuildClient();
        }
        return instance;
    }

    private WynncraftGuildClient() {
        ExecutorService executor = Executors.newFixedThreadPool(1, runnable -> {
            Thread thread = new Thread(runnable, "seq-wynncraft-api");
            thread.setDaemon(true);
            return thread;
        });
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .executor(executor)
                .build();
    }

    public CompletableFuture<String> resolveGuildPrefix(String username) {
        if (username == null || username.isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        return get("/player/" + encode(username)).thenApply(WynncraftGuildClient::parseGuildPrefix);
    }

    public CompletableFuture<GuildRoster> fetchRoster(String guildPrefix, RaidCatalog catalog) {
        if (guildPrefix == null || guildPrefix.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("guildPrefix must not be blank"));
        }
        return get("/guild/prefix/" + encode(guildPrefix)).thenApply(json -> parseRoster(json, catalog));
    }

    private CompletableFuture<JsonObject> get(String path) {
        return get(path, REQUEST_TIMEOUT)
                .exceptionallyCompose(throwable -> retryable(throwable)
                        ? get(path, RETRY_TIMEOUT)
                        : CompletableFuture.failedFuture(throwable))
                .exceptionallyCompose(throwable -> CompletableFuture.failedFuture(retryable(throwable)
                        ? new WynncraftApiException("Wynncraft is taking too long to answer. Try Refresh in a minute.")
                        : throwable));
    }

    static boolean retryable(Throwable throwable) {
        Throwable cause = throwable;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause instanceof HttpTimeoutException || cause instanceof IOException;
    }

    private CompletableFuture<JsonObject> get(String path, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_BASE + path))
                .timeout(timeout)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();

        return httpClient
                .sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        throw new WynncraftApiException(describeFailure(response.statusCode()));
                    }
                    JsonElement parsed = JsonParser.parseString(response.body());
                    if (!parsed.isJsonObject()) {
                        throw new WynncraftApiException("Wynncraft API returned an unexpected payload.");
                    }
                    return parsed.getAsJsonObject();
                });
    }

    static String describeFailure(int status) {
        if (status == 404) {
            return "Wynncraft does not know that guild.";
        }
        if (status == 429) {
            return "Wynncraft is rate limiting us. Try again shortly.";
        }
        if (status >= 500) {
            return "Wynncraft cannot serve the guild roster right now (" + status + "). Their side, try again in a bit.";
        }
        return "Wynncraft API returned " + status + ".";
    }

    static String parseGuildPrefix(JsonObject player) {
        if (player == null || !player.has("guild") || !player.get("guild").isJsonObject()) {
            return null;
        }
        JsonObject guild = player.getAsJsonObject("guild");
        return optionalString(guild, "prefix");
    }

    static GuildRoster parseRoster(JsonObject guild, RaidCatalog catalog) {
        if (guild == null) {
            return GuildRoster.empty();
        }

        String guildName = optionalString(guild, "name");
        String guildPrefix = optionalString(guild, "prefix");
        List<GuildMemberPresence> online = new ArrayList<>();
        Map<String, KnownGuildMember> everyone = new HashMap<>();

        if (guild.has("members") && guild.get("members").isJsonObject()) {
            JsonObject members = guild.getAsJsonObject("members");
            for (Map.Entry<String, JsonElement> rankEntry : members.entrySet()) {
                if (!rankEntry.getValue().isJsonObject()) {
                    continue;
                }
                GuildMemberPresence.GuildRank rank =
                        GuildMemberPresence.GuildRank.fromApiKey(rankEntry.getKey());
                JsonObject byUsername = rankEntry.getValue().getAsJsonObject();
                for (Map.Entry<String, JsonElement> memberEntry : byUsername.entrySet()) {
                    if (!memberEntry.getValue().isJsonObject()) {
                        continue;
                    }
                    JsonObject member = memberEntry.getValue().getAsJsonObject();
                    String username = memberEntry.getKey();
                    if (username == null || username.isBlank()) {
                        continue;
                    }
                    KnownGuildMember known = new KnownGuildMember(
                            username, optionalString(member, "uuid"), optionalInstant(member, "lastJoin"));
                    everyone.put(known.key(), known);
                    if (!optionalBoolean(member, "online")) {
                        continue;
                    }
                    online.add(new GuildMemberPresence(
                            username,
                            optionalString(member, "uuid"),
                            rank,
                            optionalString(member, "server"),
                            false,
                            parseStats(member, catalog)));
                }
            }
        }

        int total = guild.has("members")
                        && guild.get("members").isJsonObject()
                        && guild.getAsJsonObject("members").has("total")
                ? optionalInt(guild.getAsJsonObject("members"), "total")
                : online.size();

        return new GuildRoster(guildName, guildPrefix, total, List.copyOf(online), everyone);
    }

    static GuildMemberStats parseStats(JsonObject member, RaidCatalog catalog) {
        if (member == null) {
            return GuildMemberStats.unknown();
        }
        long contributedXp = optionalLong(member, "contributed");
        int contributionRank = optionalInt(member, "contributionRank");
        Instant joinedGuildAt = optionalInstant(member, "joined");

        if (!member.has("globalData") || !member.get("globalData").isJsonObject()) {
            return new GuildMemberStats(
                    0d, Map.of(), 0, 0, contributedXp, contributionRank, joinedGuildAt, RaidPerformance.unknown());
        }
        JsonObject globalData = member.getAsJsonObject("globalData");

        double playtimeHours = 0d;
        if (globalData.has("playtime") && globalData.get("playtime").isJsonPrimitive()) {
            try {
                playtimeHours = globalData.get("playtime").getAsDouble();
            } catch (RuntimeException ignored) {
                playtimeHours = 0d;
            }
        }

        Map<String, Integer> completions = new HashMap<>();
        if (catalog != null
                && globalData.has("currentGuildRaids")
                && globalData.get("currentGuildRaids").isJsonObject()) {
            JsonObject raids = globalData.getAsJsonObject("currentGuildRaids");
            if (raids.has("list") && raids.get("list").isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : raids.getAsJsonObject("list").entrySet()) {
                    RaidType raid = catalog.raidByApiName(entry.getKey());
                    if (raid == null || !entry.getValue().isJsonPrimitive()) {
                        continue;
                    }
                    try {
                        completions.put(raid.key(), entry.getValue().getAsInt());
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        }

        return new GuildMemberStats(
                playtimeHours,
                completions,
                optionalInt(globalData, "wars"),
                optionalInt(globalData, "totalLevel"),
                contributedXp,
                contributionRank,
                joinedGuildAt,
                parseRaidPerformance(globalData));
    }

    private static RaidPerformance parseRaidPerformance(JsonObject globalData) {
        if (!globalData.has("raidStats") || !globalData.get("raidStats").isJsonObject()) {
            return RaidPerformance.unknown();
        }
        JsonObject raidStats = globalData.getAsJsonObject("raidStats");
        return new RaidPerformance(
                optionalLong(raidStats, "damageDealt"),
                optionalLong(raidStats, "healthHealed"),
                optionalLong(raidStats, "deaths"),
                optionalLong(raidStats, "gambitsUsed"));
    }

    private static String optionalString(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) {
            return null;
        }
        String value = object.get(key).getAsString();
        return value == null || value.isBlank() ? null : value;
    }

    private static Instant optionalInstant(JsonObject object, String key) {
        String value = optionalString(object, key);
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static boolean optionalBoolean(JsonObject object, String key) {
        return object != null
                && object.has(key)
                && object.get(key).isJsonPrimitive()
                && object.get(key).getAsJsonPrimitive().isBoolean()
                && object.get(key).getAsBoolean();
    }

    private static long optionalLong(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) {
            return 0L;
        }
        try {
            return object.get(key).getAsLong();
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }

    private static int optionalInt(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) {
            return 0;
        }
        try {
            return object.get(key).getAsInt();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8);
    }

    public record GuildRoster(
            String guildName,
            String guildPrefix,
            int totalMembers,
            List<GuildMemberPresence> online,
            Map<String, KnownGuildMember> everyone) {

        public GuildRoster {
            online = online == null ? List.of() : List.copyOf(online);
            everyone = everyone == null ? Map.of() : Map.copyOf(everyone);
        }

        public GuildRoster(String guildName, String guildPrefix, int totalMembers, List<GuildMemberPresence> online) {
            this(guildName, guildPrefix, totalMembers, online, Map.of());
        }

        public static GuildRoster empty() {
            return new GuildRoster(null, null, 0, List.of());
        }

        public KnownGuildMember member(String username) {
            if (username == null || username.isBlank()) {
                return null;
            }
            return everyone.get(username.trim().toLowerCase(Locale.ROOT));
        }

        public String displayName() {
            if (guildName != null) {
                return guildName;
            }
            return guildPrefix != null ? guildPrefix.toUpperCase(Locale.ROOT) : "Guild";
        }
    }

    public static class WynncraftApiException extends RuntimeException {
        public WynncraftApiException(String message) {
            super(message);
        }
    }
}
