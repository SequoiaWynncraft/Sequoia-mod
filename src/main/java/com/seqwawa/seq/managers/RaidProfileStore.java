package com.seqwawa.seq.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.seqwawa.seq.client.Background;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Refreshable;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.PremadeParty;
import com.seqwawa.seq.model.RaidCatalog;
import com.seqwawa.seq.model.RaidProfilesResponse;
import com.seqwawa.seq.model.RaidTeamProfile;
import com.seqwawa.seq.model.GuildMemberPresence;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.BuildConfig;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.session.SessionManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class RaidProfileStore {

    private static final Path LOCAL_PATH = Path.of("config", "sequoia", "raid-profile.json");

    private static final Path CACHE_PATH = Path.of("config", "sequoia", "cache", "raid-profiles.json");

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .registerTypeAdapter(
                    Instant.class,
                    (JsonDeserializer<Instant>) (json, type, context) -> Instant.parse(json.getAsString()))
            .registerTypeAdapter(
                    Instant.class,
                    (JsonSerializer<Instant>) (src, type, context) -> new JsonPrimitive(src.toString()))
            .create();

    private static final int SCHEMA_VERSION = 1;

    private static final long FETCH_FRESHNESS_MS = 60_000L;

    public static final int MAX_NOTE_LENGTH = 120;

    private static RaidProfileStore instance;

    private final Path localPath;
    private final Path cachePath;
    private final Supplier<CompletableFuture<RaidProfilesResponse>> fetch;
    private final Function<RaidTeamProfile, CompletableFuture<RaidProfilesResponse.Profile>> save;
    private final BooleanSupplier separateBackend;

    private final Map<String, String> notes = new ConcurrentHashMap<>();
    private final List<String> friends = new CopyOnWriteArrayList<>();
    private final List<PremadeParty> premades = new CopyOnWriteArrayList<>();

    private record Published(
            RaidCatalog catalog,
            Map<String, RaidTeamProfile> profiles,
            Map<String, String> uuidByUsername,
            RaidProfilesResponse source) {
        static final Published EMPTY = new Published(RaidCatalog.empty(), Map.of(), Map.of(), null);
    }

    private final Refreshable<Published> published;
    private final Executor gameThread;
    private final Executor disk;
    private final Set<String> setupDismissedBy = ConcurrentHashMap.newKeySet();
    private volatile boolean unclaimedSetupDismissal;
    private final Supplier<String> account;
    private final LongSupplier session;
    private volatile boolean loaded;
    private volatile boolean fetchedOnce;
    private volatile String lastError;
    private volatile long errorIn;
    private long fetchedIn;

    RaidProfileStore(Path localPath, Path cachePath) {
        this(
                localPath,
                cachePath,
                () -> ApiClient.getInstance().getRaidProfiles(),
                ApiClient::raidProfilesOnSeparateBackend,
                ClientThread.executor(),
                Background.disk(),
                RaidProfileStore::localUuid,
                profile -> ApiClient.getInstance().putMyRaidProfile(profile),
                () -> SessionManager.getInstance().current().id());
    }

    RaidProfileStore(
            Path localPath, Path cachePath, Supplier<CompletableFuture<RaidProfilesResponse>> fetch) {
        this(localPath, cachePath, fetch, () -> false);
    }

    RaidProfileStore(
            Path localPath,
            Path cachePath,
            Supplier<CompletableFuture<RaidProfilesResponse>> fetch,
            BooleanSupplier separateBackend) {
        this(localPath, cachePath, fetch, separateBackend, Runnable::run, Runnable::run, RaidProfileStore::localUuid,
                profile -> ApiClient.getInstance().putMyRaidProfile(profile), () -> 0L);
    }

    RaidProfileStore(
            Path localPath,
            Path cachePath,
            Supplier<CompletableFuture<RaidProfilesResponse>> fetch,
            BooleanSupplier separateBackend,
            Executor gameThread,
            Executor disk,
            Supplier<String> account,
            Function<RaidTeamProfile, CompletableFuture<RaidProfilesResponse.Profile>> save,
            LongSupplier session) {
        this.account = account;
        this.session = session;
        this.localPath = localPath;
        this.cachePath = cachePath;
        this.fetch = fetch;
        this.save = save;
        this.separateBackend = separateBackend;
        this.gameThread = gameThread;
        this.disk = disk;
        this.published = Refreshable.<Published>builder("raid profiles", this::fetchPublished)
                .handBack(gameThread)
                .refreshEveryMs(FETCH_FRESHNESS_MS)
                .retryAfterMs(0)
                .emptyValue(Published.EMPTY)
                .whenFetched(this::fetched)
                .whenFailed(this::fetchFailed)
                .build();
    }

    public static synchronized RaidProfileStore getInstance() {
        if (instance == null) {
            instance = new RaidProfileStore(LOCAL_PATH, CACHE_PATH);
            instance.load();
            instance.subscribeToLiveUpdates();
        }
        return instance;
    }

    private void subscribeToLiveUpdates() {
        ConnectionManager.listen(ConnectionManager.Inbound.RAID_PROFILE_UPDATE, this::onLiveUpdate);
    }

    void onLiveUpdate(ConnectionManager.RaidProfileUpdateMessage message) {
        if (message == null || message.profileJson() == null) {
            return;
        }
        if (separateBackend.getAsBoolean()) {
            return;
        }
        RaidProfilesResponse.Profile profile;
        try {
            profile = GSON.fromJson(message.profileJson(), RaidProfilesResponse.Profile.class);
        } catch (RuntimeException e) {
            SeqClient.LOGGER.warn("[RaidProfiles] Could not read a live update: {}", e.toString());
            return;
        }
        String uuid = RaidProfilesResponse.identityKey(profile);
        if (uuid == null) {
            SeqClient.LOGGER.warn("[RaidProfiles] Live update carried no uuid, ignoring it");
            return;
        }

        if (message.isRemoval()) {
            removeProfile(uuid);
            return;
        }
        applyProfileUpdate(profile);
    }

    public RaidCatalog catalog() {
        return published.value().catalog();
    }

    public RaidTeamProfile profileFor(GuildMemberPresence member) {
        return member == null ? RaidTeamProfile.empty() : profileForUuid(member.uuid());
    }

    public RaidTeamProfile profileForUuid(String uuid) {
        String key = RaidProfilesResponse.normalizeUuid(uuid);
        return key == null ? RaidTeamProfile.empty() : published.value().profiles().getOrDefault(key, RaidTeamProfile.empty());
    }

    public RaidTeamProfile profileForUsername(String username) {
        String key = normalizeKey(username);
        if (key == null) {
            return RaidTeamProfile.empty();
        }
        Published current = published.value();
        String uuid = current.uuidByUsername().get(key);
        return uuid == null ? RaidTeamProfile.empty() : current.profiles().getOrDefault(uuid, RaidTeamProfile.empty());
    }

    public RaidTeamProfile selfProfile() {
        String uuid = localUuid();
        return uuid == null ? profileForUsername(localUsername()) : profileForUuid(uuid);
    }

    int sharedProfileCount() {
        String self = RaidProfilesResponse.normalizeUuid(localUuid());
        return (int) published.value().profiles().entrySet().stream()
                .filter(entry -> entry.getValue().isComplete())
                .filter(entry -> self == null || !entry.getKey().equals(self))
                .count();
    }

    public boolean hasLoadedProfiles() {
        return fetchedOnce || !published.value().profiles().isEmpty();
    }

    public boolean isFetching() {
        return published.isLoading();
    }

    public String lastError() {
        return isCurrentSession(errorIn) ? lastError : null;
    }

    public CompletableFuture<Void> refreshIfStale() {
        dropEndedSessionsFetch();
        published.request();
        return settled();
    }

    public CompletableFuture<Void> refresh() {
        dropEndedSessionsFetch();
        published.force();
        return settled();
    }

    private void dropEndedSessionsFetch() {
        if (published.isLoading() && !isCurrentSession(fetchedIn)) {
            published.cancel();
            published.markStale();
        }
    }

    private CompletableFuture<Void> settled() {
        return published.settled().thenApply(state -> null);
    }

    private CompletableFuture<Published> fetchPublished() {
        fetchedIn = session.getAsLong();
        return fetch.get().thenApply(response -> {
            if (response == null) {
                throw new IllegalStateException("The backend sent no raid profiles.");
            }
            return publish(response);
        });
    }

    private Published publish(RaidProfilesResponse response) {
        RaidCatalog fetched = response.toCatalog();
        RaidCatalog catalog = fetched.isEmpty() ? published.value().catalog() : fetched;
        return new Published(catalog, response.toDomain(catalog), response.uuidByUsername(), response);
    }

    private void fetched(Published fetched) {
        fetchedOnce = true;
        if (isCurrentSession(fetchedIn)) {
            lastError = null;
        }
        if (fetched.source() != null) {
            disk.execute(() -> writeCache(fetched.source()));
        }
        SeqClient.LOGGER.info(
                "[RaidProfiles] Loaded {} builds, {} raids, {} profiles",
                fetched.catalog().builds().size(),
                fetched.catalog().raids().size(),
                fetched.profiles().size());
    }

    private void fetchFailed(Throwable failure) {
        String shown = RaidProfileApiError.describe(failure, "Could not load the guild's raid profiles.");
        if (isCurrentSession(fetchedIn)) {
            errorIn = fetchedIn;
            lastError = shown;
        }
        SeqClient.LOGGER.warn(
                "[RaidProfiles] GET {}/raid-profiles failed: {} | shown: {}",
                BuildConfig.RAID_PROFILES_API_URL,
                RaidProfileApiError.describeForLog(failure),
                shown);
    }

    void apply(RaidProfilesResponse response) {
        published.mutate(current -> publish(response));
    }

    public void applyProfileUpdate(RaidProfilesResponse.Profile profile) {
        String uuid = RaidProfilesResponse.identityKey(profile);
        if (uuid == null) {
            return;
        }
        published.mutate(current -> withProfile(current, uuid, profile));
        SeqClient.LOGGER.debug("[RaidProfiles] Applied live update for {}", profile.minecraft().username());
    }

    private static Published withProfile(Published current, String uuid, RaidProfilesResponse.Profile profile) {
        RaidProfilesResponse wrapper = new RaidProfilesResponse(
                RaidProfilesResponse.CURRENT_SCHEMA_VERSION, null, List.of(profile));
        RaidTeamProfile updated = wrapper.toDomain(current.catalog()).get(uuid);
        if (updated == null) {
            return current;
        }
        Map<String, RaidTeamProfile> merged = new LinkedHashMap<>(current.profiles());
        merged.put(uuid, updated);
        RaidProfilesResponse source = current.source() == null ? null : sourceWithout(current.source(), uuid, profile);
        Map<String, String> names = current.uuidByUsername();
        String username = profile.minecraft().username();
        if (username != null && !username.isBlank()) {
            Map<String, String> renamed = new LinkedHashMap<>(names);
            renamed.put(username.trim().toLowerCase(Locale.ROOT), uuid);
            names = Map.copyOf(renamed);
        }
        return new Published(current.catalog(), Map.copyOf(merged), names, source);
    }

    private static RaidProfilesResponse sourceWithout(
            RaidProfilesResponse source, String uuid, RaidProfilesResponse.Profile replacement) {
        List<RaidProfilesResponse.Profile> profiles = new ArrayList<>();
        if (source.profiles() != null) {
            for (RaidProfilesResponse.Profile profile : source.profiles()) {
                if (!uuid.equals(RaidProfilesResponse.identityKey(profile))) {
                    profiles.add(profile);
                }
            }
        }
        if (replacement != null) {
            profiles.add(replacement);
        }
        return new RaidProfilesResponse(source.schemaVersion(), source.catalog(), List.copyOf(profiles));
    }

    public void removeProfile(String uuid) {
        String key = RaidProfilesResponse.normalizeUuid(uuid);
        if (key == null) {
            return;
        }
        published.mutate(current -> {
            if (!current.profiles().containsKey(key)) {
                return current;
            }
            Map<String, RaidTeamProfile> merged = new LinkedHashMap<>(current.profiles());
            merged.remove(key);
            Map<String, String> names = new LinkedHashMap<>(current.uuidByUsername());
            names.values().removeIf(key::equals);
            RaidProfilesResponse source = current.source() == null ? null : sourceWithout(current.source(), key, null);
            return new Published(current.catalog(), Map.copyOf(merged), Map.copyOf(names), source);
        });
    }

    public boolean isCurrentSession(long sessionId) {
        return session.getAsLong() == sessionId;
    }

    public CompletableFuture<Boolean> saveSelfProfile(RaidTeamProfile profile, long savedIn) {
        if (!isCurrentSession(savedIn)) {
            return CompletableFuture.completedFuture(false);
        }
        RaidTeamProfile toSave = profile == null ? RaidTeamProfile.empty() : profile;
        String savedBy = accountKey();
        return save.apply(toSave)
                .thenApplyAsync(saved -> {
                    forgetSetupDismissal(savedBy);
                    persist();
                    applyProfileUpdate(saved);
                    if (isCurrentSession(savedIn)) {
                        refresh();
                        lastError = null;
                    }
                    return true;
                }, gameThread)
                .exceptionallyAsync(throwable -> {
                    String shown = RaidProfileApiError.describe(throwable, "Could not save your profile.");
                    if (isCurrentSession(savedIn)) {
                        errorIn = savedIn;
                        lastError = shown;
                    }
                    SeqClient.LOGGER.warn(
                            "[RaidProfiles] PUT {}/raid-profiles/me failed: {} | shown: {}",
                            BuildConfig.RAID_PROFILES_API_URL,
                            RaidProfileApiError.describeForLog(throwable),
                            shown);
                    return false;
                }, gameThread);
    }

    public boolean needsSetup() {
        return !selfProfile().isComplete() && !setupDismissedHere();
    }

    public void dismissSetup(long sessionId) {
        if (!isCurrentSession(sessionId)) {
            return;
        }
        String self = accountKey();
        if (self == null) {
            unclaimedSetupDismissal = true;
        } else {
            setupDismissedBy.add(self);
        }
        persist();
    }

    private boolean setupDismissedHere() {
        String self = accountKey();
        if (self == null) {
            return unclaimedSetupDismissal;
        }
        if (unclaimedSetupDismissal) {
            unclaimedSetupDismissal = false;
            setupDismissedBy.add(self);
            persist();
        }
        return setupDismissedBy.contains(self);
    }

    private void forgetSetupDismissal(String savedBy) {
        if (savedBy == null) {
            unclaimedSetupDismissal = false;
        } else {
            setupDismissedBy.remove(savedBy);
        }
    }

    private String accountKey() {
        return RaidProfilesResponse.normalizeUuid(account.get());
    }

    public List<String> friends() {
        return List.copyOf(friends);
    }

    public boolean isFriend(String username) {
        String key = normalizeKey(username);
        return key != null && friends.stream().anyMatch(friend -> key.equals(normalizeKey(friend)));
    }

    public void toggleFriend(String username) {
        String key = normalizeKey(username);
        if (key == null) {
            return;
        }
        if (!friends.removeIf(friend -> key.equals(normalizeKey(friend)))) {
            friends.add(username.trim());
        }
        persist();
    }

    public List<PremadeParty> premades() {
        return List.copyOf(premades);
    }

    public PremadeParty premade(String name) {
        String key = normalizeKey(name);
        if (key == null) {
            return null;
        }
        return premades.stream().filter(party -> party.key().equals(key)).findFirst().orElse(null);
    }

    public void savePremade(PremadeParty party, String previousName) {
        if (party == null || !party.isUsable()) {
            return;
        }
        String previousKey = normalizeKey(previousName);
        if (previousKey != null) {
            premades.removeIf(existing -> existing.key().equals(previousKey));
        }
        premades.removeIf(existing -> existing.key().equals(party.key()));
        premades.add(party.savedAt(System.currentTimeMillis()));
        persist();
    }

    public void deletePremade(String name) {
        String key = normalizeKey(name);
        if (key != null && premades.removeIf(party -> party.key().equals(key))) {
            persist();
        }
    }

    public String noteFor(String username) {
        String key = normalizeKey(username);
        return key == null ? null : notes.get(key);
    }

    public void setNote(String username, String note) {
        String key = normalizeKey(username);
        if (key == null) {
            return;
        }
        String trimmed = note == null ? "" : note.trim();
        String value = trimmed.length() <= MAX_NOTE_LENGTH ? trimmed : trimmed.substring(0, MAX_NOTE_LENGTH);
        if (value.equals(notes.getOrDefault(key, ""))) {
            return;
        }
        if (value.isEmpty()) {
            notes.remove(key);
        } else {
            notes.put(key, value);
        }
        persist();
    }

    void load() {
        loaded = true;
        loadLocal();
        loadCache();
    }

    private void loadLocal() {
        if (!Files.exists(localPath)) {
            return;
        }
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(localPath, StandardCharsets.UTF_8));
            if (parsed.isJsonObject()) {
                applyLocalDocument(parsed.getAsJsonObject());
            }
        } catch (IOException | RuntimeException e) {
            SeqClient.LOGGER.warn("[RaidProfiles] Could not read {}: {}", localPath, e.toString());
        }
    }

    private void loadCache() {
        if (!Files.exists(cachePath)) {
            return;
        }
        try {
            RaidProfilesResponse cached = parseProfilesResponse(
                            Files.readString(cachePath, StandardCharsets.UTF_8))
                    .orElse(null);
            if (cached != null && published.seed(publish(cached))) {
                SeqClient.LOGGER.info("[RaidProfiles] Loaded {} profiles from cache", published.value().profiles().size());
            }
        } catch (IOException | RuntimeException e) {
            SeqClient.LOGGER.warn("[RaidProfiles] Could not read cache {}: {}", cachePath, e.toString());
        }
    }

    private void writeCache(RaidProfilesResponse response) {
        try {
            Path parent = cachePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(cachePath, GSON.toJson(response), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            SeqClient.LOGGER.warn("[RaidProfiles] Could not write cache {}: {}", cachePath, e.toString());
        }
    }

    void applyLocalDocument(JsonObject document) {
        unclaimedSetupDismissal = document.has("setupDismissed")
                && document.get("setupDismissed").isJsonPrimitive()
                && document.get("setupDismissed").getAsBoolean();
        setupDismissedBy.clear();
        if (document.has("setupDismissedBy") && document.get("setupDismissedBy").isJsonArray()) {
            for (JsonElement element : document.getAsJsonArray("setupDismissedBy")) {
                String uuid = element.isJsonPrimitive() ? RaidProfilesResponse.normalizeUuid(element.getAsString()) : null;
                if (uuid != null) {
                    setupDismissedBy.add(uuid);
                }
            }
        }

        notes.clear();
        if (document.has("notes") && document.get("notes").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : document.getAsJsonObject("notes").entrySet()) {
                String key = normalizeKey(entry.getKey());
                if (key != null && entry.getValue().isJsonPrimitive()) {
                    notes.put(key, entry.getValue().getAsString());
                }
            }
        }

        friends.clear();
        if (document.has("friends") && document.get("friends").isJsonArray()) {
            for (JsonElement element : document.getAsJsonArray("friends")) {
                if (element.isJsonPrimitive() && !element.getAsString().isBlank()) {
                    friends.add(element.getAsString().trim());
                }
            }
        }

        premades.clear();
        if (document.has("premades") && document.get("premades").isJsonArray()) {
            for (JsonElement element : document.getAsJsonArray("premades")) {
                if (!element.isJsonObject()) {
                    continue;
                }
                PremadeParty party = parsePremade(element.getAsJsonObject());
                if (party != null && party.isUsable()) {
                    premades.add(party);
                }
            }
        }
    }

    static PremadeParty parsePremade(JsonObject object) {
        if (object == null || !object.has("name") || !object.get("name").isJsonPrimitive()) {
            return null;
        }
        List<String> members = new ArrayList<>();
        if (object.has("members") && object.get("members").isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray("members")) {
                if (element.isJsonPrimitive()) {
                    members.add(element.getAsString());
                }
            }
        }
        long updatedAt = 0L;
        if (object.has("updatedAt") && object.get("updatedAt").isJsonPrimitive()) {
            try {
                updatedAt = object.get("updatedAt").getAsLong();
            } catch (RuntimeException ignored) {
                updatedAt = 0L;
            }
        }
        return new PremadeParty(object.get("name").getAsString(), members, updatedAt);
    }

    static JsonObject serializePremade(PremadeParty party) {
        JsonObject object = new JsonObject();
        object.addProperty("name", party.name());
        JsonArray members = new JsonArray();
        party.members().forEach(members::add);
        object.add("members", members);
        object.addProperty("updatedAt", party.updatedAtEpochMs());
        return object;
    }

    private void persist() {
        try {
            Path parent = localPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(localPath, GSON.toJson(toLocalDocument()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            SeqClient.LOGGER.warn("[RaidProfiles] Could not write {}: {}", localPath, e.toString());
        }
    }

    JsonObject toLocalDocument() {
        JsonObject document = new JsonObject();
        document.addProperty("version", SCHEMA_VERSION);
        JsonArray dismissedBy = new JsonArray();
        setupDismissedBy.forEach(dismissedBy::add);
        document.add("setupDismissedBy", dismissedBy);
        if (unclaimedSetupDismissal) {
            document.addProperty("setupDismissed", true);
        }

        JsonObject noteObject = new JsonObject();
        new LinkedHashMap<>(notes).forEach(noteObject::addProperty);
        document.add("notes", noteObject);

        JsonArray friendArray = new JsonArray();
        friends.forEach(friendArray::add);
        document.add("friends", friendArray);

        JsonArray premadeArray = new JsonArray();
        premades.forEach(party -> premadeArray.add(serializePremade(party)));
        document.add("premades", premadeArray);
        return document;
    }

    static Optional<RaidProfilesResponse> parseProfilesResponse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(GSON.fromJson(raw, RaidProfilesResponse.class));
    }

    private static String localUuid() {
        if (SeqClient.mc == null || SeqClient.mc.getUser() == null) {
            return null;
        }
        return SeqClient.mc.getUser().getProfileId() == null
                ? null
                : SeqClient.mc.getUser().getProfileId().toString();
    }

    private static String localUsername() {
        if (SeqClient.mc == null) {
            return null;
        }
        if (SeqClient.mc.getUser() != null) {
            return SeqClient.mc.getUser().getName();
        }
        return SeqClient.mc.player != null ? SeqClient.mc.player.getName().getString() : null;
    }

    private static String normalizeKey(String username) {
        if (username == null) {
            return null;
        }
        String trimmed = username.trim();
        return trimmed.isEmpty() ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    boolean isLoaded() {
        return loaded;
    }
}
