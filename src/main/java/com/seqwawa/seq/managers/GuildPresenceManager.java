package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.Refreshable;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.integrations.WynntilsWorldStateAccess;
import com.seqwawa.seq.model.GuildMemberPresence;
import com.seqwawa.seq.model.KnownGuildMember;
import com.seqwawa.seq.model.Listing;
import com.seqwawa.seq.model.MemberFilter;
import com.seqwawa.seq.model.MemberSort;
import com.seqwawa.seq.model.PartyFinderSpot;
import com.seqwawa.seq.model.PartyRegion;
import com.seqwawa.seq.model.PartyRole;
import com.seqwawa.seq.model.RaidCatalog;
import com.seqwawa.seq.model.RaidProfilesResponse;
import com.seqwawa.seq.model.RaidTeamProfile;
import com.seqwawa.seq.model.RaidType;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.network.WynncraftGuildClient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

public final class GuildPresenceManager {

    static final long RETRY_AFTER_FAILURE_MS = 10_000L;

    private static final long CATALOG_WAIT_SECONDS = 8L;

    private static GuildPresenceManager instance;

    record Read(String guildPrefix, WynncraftGuildClient.GuildRoster roster, boolean readWithoutCatalog) {
        static final Read EMPTY = new Read(null, WynncraftGuildClient.GuildRoster.empty(), false);
    }

    private volatile Set<String> sequoiaConnected = Set.of();
    private final Refreshable<Read> roster;
    private final Function<String, CompletableFuture<Read>> fetch;
    private final BooleanSupplier catalogLoaded;
    private final Consumer<Consumer<List<String>>> askConnectedUsers;
    private final Executor gameThread;
    private long generation;

    private GuildPresenceManager() {
        this(GuildPresenceManager::fetchRoster, () -> !RaidProfileStore.getInstance().catalog().isEmpty(),
                GuildPresenceManager::askBackend, Clocks::monotonicMillis, ClientThread.queue());
    }

    GuildPresenceManager(Function<String, CompletableFuture<Read>> fetch, BooleanSupplier catalogLoaded,
            Consumer<Consumer<List<String>>> askConnectedUsers, LongSupplier clock, TickQueue gameThread) {
        this.fetch = fetch;
        this.catalogLoaded = catalogLoaded;
        this.askConnectedUsers = askConnectedUsers;
        this.gameThread = gameThread;
        this.roster = Refreshable.<Read>builder("guild roster", this::readRoster)
                .clock(clock)
                .handBack(gameThread)
                .refreshEveryMs(refreshIntervalMs(false))
                .retryAfterMs(refreshIntervalMs(true))
                .intervalFromFinish()
                .emptyValue(Read.EMPTY)
                .whenFetched(read -> SeqClient.LOGGER.info(
                        "[GuildPresence] Roster refreshed guild='{}' online={} total={}",
                        read.roster().displayName(),
                        read.roster().online().size(),
                        read.roster().totalMembers()))
                .whenFailed(failure -> SeqClient.LOGGER.warn("[GuildPresence] Roster refresh failed: {}", errorText(failure)))
                .build();
    }

    private CompletableFuture<Read> readRoster() {
        requestSequoiaConnectedUsers();
        return fetch.apply(roster.value().guildPrefix());
    }

    public static synchronized GuildPresenceManager getInstance() {
        if (instance == null) {
            instance = new GuildPresenceManager();
        }
        return instance;
    }

    public boolean isRefreshing() {
        return roster.isLoading();
    }

    public String lastError() {
        Throwable failure = roster.state().failure();
        return failure == null ? null : errorText(failure);
    }

    private static String errorText(Throwable failure) {
        return failure.getMessage() == null ? "Could not reach Wynncraft." : failure.getMessage();
    }

    public boolean hasLoaded() {
        Refreshable.State<Read> current = roster.state();
        return current.hasValue() || current.failure() != null;
    }

    public boolean canRefresh() {
        waiveThrottleForCatalog();
        return roster.isDue();
    }

    private void waiveThrottleForCatalog() {
        if (roster.value().readWithoutCatalog() && catalogLoaded.getAsBoolean() && !roster.isLoading()) {
            roster.markStale();
        }
    }

    static long refreshIntervalMs(boolean lastAttemptFailed) {
        return lastAttemptFailed
                ? RETRY_AFTER_FAILURE_MS
                : WynncraftGuildClient.MINIMUM_REFRESH_INTERVAL.toMillis();
    }

    public List<GuildMemberPresence> onlineMembers() {
        return roster.value().roster().online().stream()
                .map(member -> member.withSequoiaConnected(
                        sequoiaConnected.contains(member.key())))
                .toList();
    }

    public List<GuildMemberPresence> membersForDisplay(
            List<GuildMemberPresence> members, MemberFilter filter, MemberSort sort, boolean descending) {
        List<GuildMemberPresence> matching = filteredMembers(members, filter);
        if (sort == null || sort == MemberSort.NAME && !descending) {
            return sortByName(matching);
        }
        return MemberSort.sort(matching, sort, descending, this::lastLogin);
    }

    public Instant lastLogin(GuildMemberPresence member) {
        KnownGuildMember known = member == null ? null : knownMember(member.username());
        return known == null ? null : known.lastJoin();
    }

    private List<GuildMemberPresence> filteredMembers(List<GuildMemberPresence> members, MemberFilter filter) {
        if (members == null || members.isEmpty()) {
            return List.of();
        }
        if (filter == null || !filter.isActive()) {
            return members;
        }
        RaidProfileStore profiles = RaidProfileStore.getInstance();
        return members.stream()
                .filter(member -> filter.matches(
                        member,
                        profiles.profileFor(member),
                        GuildRaidActivityTracker.isBusy(member.username()) || partyFinderSpotFor(member) != null,
                        profiles.catalog()))
                .toList();
    }

    public RaidTeamProfile profileFor(GuildMemberPresence member) {
        return RaidProfileStore.getInstance().profileFor(member);
    }

    public KnownGuildMember knownMember(String username) {
        return roster.value().roster().member(username);
    }

    private List<PartyListing> indexedListings;
    private Map<String, PartyFinderSpot> partyFinderIndex = Map.of();

    public PartyFinderSpot partyFinderSpotFor(GuildMemberPresence member) {
        String uuid = member == null ? null : RaidProfilesResponse.normalizeUuid(member.uuid());
        if (uuid == null) {
            return null;
        }
        return partyFinderIndex().get(uuid);
    }

    private Map<String, PartyFinderSpot> partyFinderIndex() {
        PartyFinderManager manager = SeqClient.getPartyFinderManager();
        if (manager == null) {
            return Map.of();
        }
        List<PartyListing> listings = manager.getParties();
        if (listings != indexedListings) {
            List<PartyFinderSpot> spots = new ArrayList<>();
            for (PartyListing listing : listings) {
                spots.add(toSpot(listing));
            }
            partyFinderIndex = PartyFinderSpot.indexByMember(spots);
            indexedListings = listings;
        }
        return partyFinderIndex;
    }

    private static PartyFinderSpot toSpot(PartyListing listing) {
        List<String> raids = listing.getRaidTags().stream()
                .filter(name -> !"Unknown Activity".equals(name))
                .map(PartyListing::displayNameToBackendName)
                .toList();
        List<String> uuids = listing.members.stream()
                .filter(member -> !member.isReserved && member.playerUUID != null)
                .map(member -> member.playerUUID)
                .toList();
        return new PartyFinderSpot(listing.id, raids, listing.occupiedSlots, listing.maxSize, listing.isJoinable(), uuids);
    }

    public boolean isInPartyFinderListing() {
        PartyFinderManager manager = SeqClient.getPartyFinderManager();
        return manager != null && manager.isInParty();
    }

    public PartyFinderSpot myPartyFinderSpot() {
        PartyFinderManager manager = SeqClient.getPartyFinderManager();
        if (manager == null) {
            return null;
        }
        List<PartyListing> listings = manager.getParties();
        int index = manager.getJoinedPartyIndex();
        return index >= 0 && index < listings.size() ? toSpot(listings.get(index)) : null;
    }

    private final java.util.concurrent.atomic.AtomicBoolean listingCreationInFlight =
            new java.util.concurrent.atomic.AtomicBoolean();

    public void openPartyFinderListing(RaidType raid, Consumer<String> show) {
        PartyFinderManager manager = SeqClient.getPartyFinderManager();
        if (manager != null && ConnectionManager.isConnected()) {
            openPartyFinderListing(manager, partyFinderActivities(raid, RaidProfileStore.getInstance().catalog()),
                    listingRegion(currentWorld(), RaidProfileStore.getInstance().selfProfile().region()), show,
                    GuildPresenceManager::syncWynnParty);
        }
    }

    void openPartyFinderListing(PartyFinderManager manager, List<String> activities, PartyRegion region,
            Consumer<String> show, Consumer<PartyFinderManager> syncWynnParty) {
        long startedFor = generation;
        PartyFinderManager.Ticket ticket = manager.ticket();
        if (manager.isInParty()) {
            linkParty(manager, manager.getCurrentListing().id(), startedFor, syncWynnParty);
            return;
        }
        if (activities.isEmpty() || !listingCreationInFlight.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture<PartyFinderManager.CommandResult<Listing>> created =
                manager.actions().createPartyFromCommand(activities, region);
        created.whenComplete((ignored, throwable) -> listingCreationInFlight.set(false));
        manager.reply(ticket, created, (result, error) -> {
            if (result != null && result.success() && result.data() != null) {
                linkParty(manager, result.data().id(), startedFor, syncWynnParty);
            }
            String line = result == null ? "Could not open a party finder listing." : result.message();
            if (line != null && !line.isBlank()) {
                show.accept(line);
            }
        });
    }

    private void linkParty(PartyFinderManager manager, long listingId, long startedFor,
            Consumer<PartyFinderManager> syncWynnParty) {
        Listing current = manager.getCurrentListing();
        if (startedFor == generation && current != null && current.id() == listingId) {
            syncWynnParty.accept(manager);
        }
    }

    private static void syncWynnParty(PartyFinderManager manager) {
        WynnPartySyncManager sync = SeqClient.getWynnPartySyncManager();
        if (sync == null) {
            return;
        }
        sync.enableAutomaticSync();
        if (manager.isPartyLeader() && !sync.hasActiveParty()) {
            sync.requestCurrentPartySnapshot();
        }
    }

    static PartyRegion listingRegion(String currentWorld, PartyRegion profileRegion) {
        PartyRegion fromWorld = regionForWorld(currentWorld);
        if (fromWorld != null) {
            return fromWorld;
        }
        return profileRegion != null ? profileRegion : PartyRegion.NA;
    }

    static PartyRegion regionForWorld(String world) {
        if (world == null) {
            return null;
        }
        String trimmed = world.trim().toUpperCase(Locale.ROOT);
        for (PartyRegion region : PartyRegion.values()) {
            String prefix = region.name();
            if (trimmed.length() > prefix.length()
                    && trimmed.startsWith(prefix)
                    && trimmed.substring(prefix.length()).chars().allMatch(Character::isDigit)) {
                return region;
            }
        }
        return null;
    }

    static List<String> partyFinderActivities(RaidType raid, RaidCatalog catalog) {
        if (raid != null) {
            return List.of(partyFinderActivityFor(raid));
        }
        if (catalog == null) {
            return List.of();
        }
        return catalog.raids().stream()
                .map(GuildPresenceManager::partyFinderActivityFor)
                .distinct()
                .toList();
    }

    static String partyFinderActivityFor(RaidType raid) {
        String key = raid.key();
        if (!PartyListing.backendNameToDisplayName(key).equalsIgnoreCase(key)) {
            return key;
        }
        String fromName = PartyListing.displayNameToBackendName(raid.apiName());
        if (fromName != null && !fromName.equalsIgnoreCase(raid.apiName())) {
            return fromName;
        }
        return raid.shortName();
    }

    public void refreshPartyFinder() {
        PartyFinderManager manager = SeqClient.getPartyFinderManager();
        if (manager == null || !ConnectionManager.isConnected()) {
            return;
        }
        try {
            manager.actions().refreshListingsQuietly();
        } catch (RuntimeException e) {
            SeqClient.LOGGER.debug("[GuildPresence] Could not refresh party finder listings", e);
        }
    }

    public void joinPartyFinder(PartyFinderSpot spot, Consumer<String> show) {
        PartyFinderManager manager = SeqClient.getPartyFinderManager();
        if (manager == null || spot == null) {
            show.accept("The party finder is not ready yet.");
            return;
        }
        manager.reply(manager.actions().joinPartyFromCommand(spot.listingId(), PartyRole.DPS), (result, error) ->
                show.accept(result == null || result.message() == null || result.message().isBlank()
                        ? (result != null && result.success() ? "Joined the party." : "Could not join that party.")
                        : result.message()));
    }

    public String currentWorld() {
        return WynntilsWorldStateAccess.currentWorldName().orElse(null);
    }

    public String localUsername() {
        return currentUsername();
    }

    private static String currentUsername() {
        if (SeqClient.mc == null) {
            return null;
        }
        if (SeqClient.mc.getUser() != null) {
            return SeqClient.mc.getUser().getName();
        }
        return SeqClient.mc.player != null ? SeqClient.mc.player.getName().getString() : null;
    }

    public void refresh(boolean force) {
        waiveThrottleForCatalog();
        if (force) {
            roster.force();
        } else {
            roster.request();
        }
    }

    private static CompletableFuture<Read> fetchRoster(String knownPrefix) {
        RaidProfileStore profileStore = RaidProfileStore.getInstance();
        boolean needsCatalog = profileStore.catalog().isEmpty();
        CompletableFuture<Void> refreshed = profileStore.refresh();
        CompletableFuture<Void> catalogReady = needsCatalog
                ? refreshed.copy().completeOnTimeout(null, CATALOG_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                : CompletableFuture.completedFuture(null);
        return resolveGuildPrefix(knownPrefix)
                .thenCombine(catalogReady, (prefix, ignored) -> prefix)
                .thenCompose(prefix -> {
                    if (prefix == null || prefix.isBlank()) {
                        throw new IllegalStateException("Wynncraft does not list you in a guild.");
                    }
                    RaidCatalog catalog = RaidProfileStore.getInstance().catalog();
                    return WynncraftGuildClient.getInstance()
                            .fetchRoster(prefix, catalog)
                            .thenApply(fetched -> new Read(prefix, fetched, catalog.isEmpty()));
                });
    }

    private static CompletableFuture<String> resolveGuildPrefix(String knownPrefix) {
        if (knownPrefix != null && !knownPrefix.isBlank()) {
            return CompletableFuture.completedFuture(knownPrefix);
        }
        String username = currentUsername();
        if (username == null || username.isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        return WynncraftGuildClient.getInstance().resolveGuildPrefix(username);
    }

    private void requestSequoiaConnectedUsers() {
        long requestedFor = generation;
        try {
            askConnectedUsers.accept(usernames -> gameThread.execute(() -> {
                if (requestedFor == generation) applyConnectedUsers(usernames);
            }));
        } catch (RuntimeException e) {
            SeqClient.LOGGER.debug("[GuildPresence] Could not request connected users", e);
        }
    }

    private static void askBackend(Consumer<List<String>> answer) {
        if (!ConnectionManager.isConnected()) {
            answer.accept(List.of());
            return;
        }
        ConnectionManager.getInstance().requestConnectedUsers(answer);
    }

    boolean isSequoiaConnected(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }
        return sequoiaConnected.contains(username.trim().toLowerCase(Locale.ROOT));
    }

    void applyConnectedUsers(Collection<String> usernames) {
        if (usernames == null) {
            sequoiaConnected = Set.of();
            return;
        }
        sequoiaConnected = usernames.stream()
                .filter(username -> username != null && !username.isBlank())
                .map(username -> username.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public void reset() {
        generation++;
        roster.reset();
        sequoiaConnected = Set.of();
    }

    public InviteOutcome inviteToParty(String username) {
        InviteAction action = decideInviteAction(
                username, localUsername(), hasActiveWynnParty(), observedPartyMembers());

        return switch (action) {
            case SELF -> new InviteOutcome(false, "You cannot invite yourself.");
            case ALREADY_IN_PARTY -> new InviteOutcome(false, username + " is already in your party.");
            case INVITE -> {
                sendPartyCommand("party " + username);
                yield new InviteOutcome(true, "Invited " + username + " to your party.");
            }
            case CREATE_THEN_INVITE -> {
                sendPartyCommand("party create");
                scheduleDelayed(() -> sendPartyCommand("party " + username), PARTY_CREATE_SETTLE_MS);
                yield new InviteOutcome(true, "Created a party and invited " + username + ".");
            }
        };
    }

    public InviteOutcome inviteAllToParty(List<String> usernames) {
        List<String> targets = inviteTargets(usernames, localUsername(), observedPartyMembers());
        if (targets.isEmpty()) {
            return new InviteOutcome(false, "Nobody left to invite, they are already with you.");
        }

        boolean needsParty = !hasActiveWynnParty();
        long delay = 0L;
        if (needsParty) {
            sendPartyCommand("party create");
            delay = PARTY_CREATE_SETTLE_MS;
        }

        for (String target : targets) {
            String command = "party " + target;
            if (delay == 0L) {
                sendPartyCommand(command);
            } else {
                scheduleDelayed(() -> sendPartyCommand(command), delay);
            }
            delay += INVITE_SPACING_MS;
        }

        String who = targets.size() == 1 ? targets.get(0) : targets.size() + " members";
        return new InviteOutcome(
                true, needsParty ? "Created a party and invited " + who + "." : "Invited " + who + ".");
    }

    public boolean whisper(String username, String message) {
        if (username == null || message == null || message.isBlank()) {
            return false;
        }
        String target = username.trim();
        if (!target.matches("[A-Za-z0-9_]{3,16}")) {
            return false;
        }
        sendPartyCommand("msg " + target + " " + message.trim());
        return true;
    }

    /** Wynncraft drops commands sent in the same tick, so bulk invites are spaced out. */
    private static final long INVITE_SPACING_MS = 500L;

    /** Wynncraft needs a beat between creating a party and accepting an invite into it. */
    private static final long PARTY_CREATE_SETTLE_MS = 400L;

    private void sendPartyCommand(String command) {
        if (SeqClient.mc == null) {
            return;
        }
        SeqClient.mc.execute(() -> {
            if (SeqClient.mc.player != null && SeqClient.mc.player.connection != null) {
                SeqClient.mc.player.connection.sendCommand(command);
            }
        });
    }

    private void scheduleDelayed(Runnable runnable, long delayMs) {
        ClientThread.after(java.time.Duration.ofMillis(delayMs), runnable);
    }

    private boolean hasActiveWynnParty() {
        WynnPartySyncManager manager = SeqClient.wynnPartySyncManager;
        return manager != null && manager.hasActiveParty();
    }

    private List<String> observedPartyMembers() {
        WynnPartySyncManager manager = SeqClient.wynnPartySyncManager;
        return manager == null ? List.of() : manager.getObservedMemberUsernames();
    }

    static List<GuildMemberPresence> sortByName(List<GuildMemberPresence> members) {
        if (members == null || members.isEmpty()) {
            return List.of();
        }
        return members.stream()
                .sorted(Comparator.comparing(member -> member.username().toLowerCase(Locale.ROOT)))
                .toList();
    }

    static List<String> inviteTargets(
            List<String> usernames, String localUsername, Collection<String> partyMembers) {
        if (usernames == null || usernames.isEmpty()) {
            return List.of();
        }

        Set<String> skip = new java.util.HashSet<>();
        if (localUsername != null && !localUsername.isBlank()) {
            skip.add(localUsername.trim().toLowerCase(Locale.ROOT));
        }
        if (partyMembers != null) {
            partyMembers.stream()
                    .filter(name -> name != null && !name.isBlank())
                    .map(name -> name.trim().toLowerCase(Locale.ROOT))
                    .forEach(skip::add);
        }

        List<String> targets = new ArrayList<>();
        for (String username : usernames) {
            if (username == null || username.isBlank()) {
                continue;
            }
            String trimmed = username.trim();
            if (skip.add(trimmed.toLowerCase(Locale.ROOT))) {
                targets.add(trimmed);
            }
        }
        return List.copyOf(targets);
    }

    static InviteAction decideInviteAction(
            String target, String localUsername, boolean hasActiveParty, Collection<String> partyMembers) {
        if (target == null || target.isBlank()) {
            return InviteAction.SELF;
        }
        String normalizedTarget = target.trim();
        if (localUsername != null && normalizedTarget.equalsIgnoreCase(localUsername.trim())) {
            return InviteAction.SELF;
        }

        Set<String> members = partyMembers == null
                ? Set.of()
                : partyMembers.stream()
                        .filter(name -> name != null && !name.isBlank())
                        .map(name -> name.trim().toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());

        if (members.contains(normalizedTarget.toLowerCase(Locale.ROOT))) {
            return InviteAction.ALREADY_IN_PARTY;
        }

        return hasActiveParty ? InviteAction.INVITE : InviteAction.CREATE_THEN_INVITE;
    }

    public enum InviteAction {
        SELF,
        ALREADY_IN_PARTY,
        INVITE,
        CREATE_THEN_INVITE
    }

    public record InviteOutcome(boolean sent, String message) {}
}
