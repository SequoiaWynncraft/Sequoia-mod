package com.seqwawa.seq.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.model.Activity;
import com.seqwawa.seq.model.CreateInviteResponse;
import com.seqwawa.seq.model.Listing;
import com.seqwawa.seq.model.PartyStatus;
import com.seqwawa.seq.model.ReservedSlot;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.ConnectionManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

public class PartyFinderManager {

    private static final long NAME_LOOKUP_TIMEOUT_MS = 3_000L;
    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(
                    Instant.class, (JsonDeserializer<Instant>) (json, type, ctx) -> Instant.parse(json.getAsString()))
            .create();

    private final List<Activity> activities = new CopyOnWriteArrayList<>();

    private final List<Listing> listings = new CopyOnWriteArrayList<>();

    private final Object listingsLock = new Object();

    private volatile Listing currentListing;

    private final Map<Long, Boolean> expandedStates = new ConcurrentHashMap<>();
    private final Map<IssuedInviteKey, IssuedInvite> issuedInvites = new ConcurrentHashMap<>();
    private List<PartyListing> cachedParties;
    private int cachedVersion = -1;
    private volatile int listingsVersion;
    private volatile long resetGeneration;
    private final Set<CompletableFuture<?>> inFlight = ConcurrentHashMap.newKeySet();
    private volatile Banner latestPartyError;

    final TickQueue gameThread;
    final ApiClient api;
    final PartyFinderPlayer player;
    private final PartyFinderActions actions;
    private final PartyGameCommands game;
    final PartyFinderNotices notices;

    public List<Activity> getActivities() {
        return activities;
    }

    public List<Listing> getListings() {
        return listings;
    }

    public Listing getCurrentListing() {
        return currentListing;
    }

    public record CommandResult<T>(boolean success, String message, T data) {
        public static <T> CommandResult<T> success(String message, T data) {
            return new CommandResult<>(true, message, data);
        }

        public static <T> CommandResult<T> failure(String message) {
            return new CommandResult<>(false, message, null);
        }
    }

    record Ticket(long generation, Object connection) {}

    private record Banner(String message, Object connection) {}

    record IssuedInviteKey(long listingId, String normalizedUsername) {}

    record IssuedInvite(UUID targetUUID, String username, String inviteToken) {}

    public PartyFinderManager(ApiClient api) {
        this(api, ClientThread.queue(), new PartyFinderPlayer());
    }

    PartyFinderManager(ApiClient api, TickQueue gameThread, PartyFinderPlayer player) {
        this.api = api;
        this.gameThread = gameThread;
        this.player = player;
        this.actions = new PartyFinderActions(this);
        this.game = new PartyGameCommands(this);
        this.notices = new PartyFinderNotices(this);
    }

    public PartyFinderActions actions() {
        return actions;
    }

    public PartyGameCommands game() {
        return game;
    }

    public static void listen() {
        ConnectionManager.listen(ConnectionManager.Inbound.PARTY_FINDER_UPDATE, update -> SeqClient.getPartyFinderManager()
                .handlePartyFinderUpdate(update.action(), GSON.fromJson(update.listingJson(), Listing.class),
                        update.serverConnection()));
        ConnectionManager.listen(ConnectionManager.Inbound.PARTY_FINDER_INVITE, invite -> SeqClient.getPartyFinderManager()
                .handlePartyFinderInvite(invite.listingId(), invite.inviterUUID(), invite.inviteToken(),
                        invite.listingJson() == null ? null : GSON.fromJson(invite.listingJson(), Listing.class),
                        invite.serverConnection()));
        ConnectionManager.listen(ConnectionManager.Inbound.PARTY_FINDER_STALE_WARNING, warning -> SeqClient
                .getPartyFinderManager().handlePartyFinderStaleWarning(warning.reason(), warning.listingId(),
                        warning.disbandAt(), warning.minutesRemaining(), warning.serverConnection()));
    }

    public void tickOpenPartyAnnouncements() {
        notices.tickOpenPartyReminders();
    }

    Ticket ticket() {
        return new Ticket(resetGeneration, player.connection());
    }

    boolean holds(Ticket ticket) {
        return ticket.generation() == resetGeneration;
    }

    boolean isCurrent(Ticket ticket) {
        return holds(ticket) && ticket.connection() == player.connection();
    }

    void forSamePlayer(Ticket ticket, Runnable action) {
        gameThread.execute(() -> {
            if (isCurrent(ticket)) {
                action.run();
            }
        });
    }

    CompletableFuture<String> nameSoon(String uuid) {
        CompletableFuture<String> name = player.nameOf(uuid).copy();
        gameThread.after(NAME_LOOKUP_TIMEOUT_MS, () -> name.complete(null));
        return name;
    }

    public <T> void reply(CompletableFuture<T> result, BiConsumer<? super T, ? super Throwable> reply) {
        reply(ticket(), result, reply);
    }

    <T> void reply(Ticket ticket, CompletableFuture<T> result, BiConsumer<? super T, ? super Throwable> reply) {
        result.whenComplete((value, error) -> forSamePlayer(ticket, () -> reply.accept(value, error)));
    }

    <T, R> CompletableFuture<R> send(
            Ticket ticket, Function<ApiClient, CompletableFuture<T>> call, Function<? super T, ? extends R> apply) {
        CompletableFuture<R> applied = new CompletableFuture<>();
        inFlight.add(applied);
        if (!isCurrent(ticket)) {
            inFlight.remove(applied);
            applied.completeExceptionally(new SupersededByReset());
            return applied;
        }
        call.apply(api).whenCompleteAsync((result, error) -> {
            inFlight.remove(applied);
            if (!holds(ticket)) {
                applied.completeExceptionally(new SupersededByReset());
            } else if (error != null) {
                applied.completeExceptionally(error);
            } else {
                try {
                    applied.complete(apply.apply(result));
                } catch (RuntimeException failure) {
                    applied.completeExceptionally(failure);
                }
            }
        }, gameThread);
        return applied;
    }

    static final class SupersededByReset extends CancellationException {
        SupersededByReset() {
            super("The party finder's session or server connection ended while this request was in flight");
        }
    }

    static boolean isSupersededByReset(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof SupersededByReset) {
                return true;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    public void reset() {
        resetGeneration++;
        synchronized (listingsLock) {
            listings.clear();
        }
        currentListing = null;
        issuedInvites.clear();
        expandedStates.clear();
        cachedParties = null;
        cachedVersion = -1;
        listingsVersion++;
        latestPartyError = null;
        notices.reset();
        List<CompletableFuture<?>> waiting = List.copyOf(inFlight);
        inFlight.removeAll(waiting);
        waiting.forEach(request -> request.completeExceptionally(new SupersededByReset()));
    }

    public boolean isInParty() {
        return currentListing != null;
    }

    public boolean isPartyLeader() {
        Listing current = currentListing;
        return current != null && current.isLedBy(player.uuid());
    }

    public List<PartyListing> getParties() {
        if (cachedParties == null || cachedVersion != listingsVersion) {
            cachedParties = listings.stream()
                    .map(listing -> {
                        PartyListing party = new PartyListing(listing);
                        party.expanded = expandedStates.getOrDefault(listing.id(), false);
                        return party;
                    })
                    .collect(Collectors.toCollection(ArrayList::new));
            cachedVersion = listingsVersion;
        }
        return cachedParties;
    }

    public void setExpanded(long listingId, boolean expanded) {
        expandedStates.put(listingId, expanded);
        getParties().stream().filter(party -> party.id == listingId).forEach(party -> party.expanded = expanded);
    }

    public int getJoinedPartyIndex() {
        Listing current = currentListing;
        if (current == null) return -1;
        List<PartyListing> parties = getParties();
        for (int i = 0; i < parties.size(); i++) {
            if (parties.get(i).id == current.id()) return i;
        }
        return -1;
    }

    public void pushUiError(String message) {
        pushUiError(message, player.connection());
    }

    public void pushUiError(String message, Object heardOn) {
        if (message != null && !message.isBlank() && stillOn(heardOn)) {
            latestPartyError = new Banner(message, heardOn);
        }
    }

    public String consumeLatestPartyError() {
        Banner banner = latestPartyError;
        latestPartyError = null;
        return banner != null && stillOn(banner.connection()) ? banner.message() : null;
    }

    public void handlePartyFinderUpdate(String action, Listing listing) {
        handlePartyFinderUpdate(action, listing, player.connection());
    }

    public void handlePartyFinderUpdate(String action, Listing listing, Object heardOn) {
        if (listing == null) {
            SeqClient.LOGGER.warn("[PartyFinderWS] Ignoring party update action={} because listing is null", action);
            return;
        }

        String myUUID = player.uuid();
        Listing previousListing = findListingById(listing.id());
        SeqClient.LOGGER.info(
                "[PartyFinderWS] handlePartyFinderUpdate action={} listingId={} myUUID={} containsMe={} reservedForMe={} reservedSlotCount={}",
                action,
                listing.id(),
                myUUID,
                listing.includes(myUUID),
                listing.reservesSlotFor(myUUID),
                listing.reservedSlotCount());

        switch (action) {
            case "CREATED" -> {
                upsertListing(listing, true);
                listingsVersion++;
            }
            case "UPDATED" -> {
                upsertListing(listing, false);
                pruneIssuedInvites(listing);
                listingsVersion++;
            }
            case "DISBANDED" -> applyDisbanded(listing.id());
            default -> {}
        }
        refreshCurrentListing();
        if (stillOn(heardOn)) {
            notices.partyUpdated(action, previousListing, listing, myUUID);
        }
    }

    public void handlePartyFinderInvite(
            long listingId, String inviterUUID, String inviteToken, Listing listing, Object heardOn) {
        SeqClient.LOGGER.info(
                "[PartyFinderWS] handlePartyFinderInvite listingId={} inviterUUID={} tokenPresent={} hasListing={}",
                listingId,
                inviterUUID,
                inviteToken != null && !inviteToken.isBlank(),
                listing != null);
        if (listing != null) {
            upsertListing(listing, true);
            listingsVersion++;
            refreshCurrentListing();
        }
        if (stillOn(heardOn)) {
            notices.invited(listingId, inviterUUID, inviteToken);
        }
    }

    void handlePartyFinderStaleWarning(
            String reason, long listingId, Instant disbandAt, long minutesRemaining, Object heardOn) {
        if (stillOn(heardOn)) {
            notices.staleWarning(reason, listingId, disbandAt, minutesRemaining);
        }
    }

    private boolean stillOn(Object heardOn) {
        return heardOn == player.connection();
    }

    List<Listing> replaceListings(List<Listing> fetched) {
        LinkedHashMap<Long, Listing> unique = new LinkedHashMap<>();
        for (Listing listing : fetched) {
            unique.putIfAbsent(listing.id(), listing);
        }
        List<Listing> deduped = List.copyOf(unique.values());
        synchronized (listingsLock) {
            listings.clear();
            listings.addAll(deduped);
        }
        refreshCurrentListing();
        listingsVersion++;
        return deduped;
    }

    void replaceActivities(List<Activity> fetched) {
        activities.clear();
        activities.addAll(fetched);
    }

    void applyJoined(Listing listing) {
        upsertListing(listing, false);
        boolean shouldPublishClassUpdate = false;
        if (currentListing == null || currentListing.id() == listing.id()) {
            currentListing = listing;
            shouldPublishClassUpdate = true;
        }
        listingsVersion++;
        if (shouldPublishClassUpdate && ConnectionManager.isConnected()) {
            ConnectionManager.getInstance().sendLocalPartyClassUpdate();
        }
    }

    void applyUpdated(Listing listing) {
        upsertListing(listing, false);
        if (currentListing != null && currentListing.id() == listing.id()) {
            currentListing = listing;
        }
        pruneIssuedInvites(listing);
        listingsVersion++;
    }

    void applyLeft(Listing listing) {
        upsertListing(listing, false);
        if (currentListing != null && currentListing.id() == listing.id()) {
            currentListing = null;
        }
        issuedInvites.keySet().removeIf(key -> key.listingId() == listing.id());
        listingsVersion++;
    }

    void applyDisbanded(long listingId) {
        forgetListing(listingId);
        listingsVersion++;
    }

    void applyCreatedInvite(CreateInviteResponse response, long listingId, UUID targetUUID, String targetUsername) {
        if (response == null || response.listing() == null) {
            throw new IllegalStateException("Party invite response did not include the updated listing.");
        }
        if (response.inviteToken() == null || response.inviteToken().isBlank()) {
            throw new IllegalStateException("Party invite response did not include an invite token.");
        }
        if (response.listing().id() != listingId) {
            throw new IllegalStateException("Party invite response referenced an unexpected listing.");
        }

        applyUpdated(response.listing());
        issuedInvites.put(
                issuedInviteKey(listingId, targetUsername),
                new IssuedInvite(targetUUID, targetUsername.trim(), response.inviteToken()));
    }

    IssuedInvite issuedInvite(long listingId, String username) {
        return issuedInvites.get(issuedInviteKey(listingId, username));
    }

    void forgetIssuedInvite(long listingId, IssuedInvite invite) {
        issuedInvites.remove(issuedInviteKey(listingId, invite.username()), invite);
    }

    boolean hasIssuedInvite(long listingId, String username) {
        return issuedInvite(listingId, username) != null;
    }

    Listing adoptLedListing() {
        String myUUID = player.uuid();
        if (myUUID == null || myUUID.isBlank()) {
            return null;
        }
        for (Listing listing : listings) {
            if (listing != null && listing.status() != PartyStatus.DISBANDED && listing.isLedBy(myUUID)) {
                currentListing = listing;
                return listing;
            }
        }
        return null;
    }

    private void upsertListing(Listing updated, boolean moveToTop) {
        synchronized (listingsLock) {
            int firstMatchIndex = -1;
            for (int i = 0; i < listings.size(); i++) {
                if (listings.get(i).id() != updated.id()) {
                    continue;
                }
                if (firstMatchIndex < 0) {
                    firstMatchIndex = i;
                } else {
                    listings.remove(i);
                    i--;
                }
            }

            if (firstMatchIndex < 0) {
                listings.add(moveToTop ? 0 : listings.size(), updated);
                return;
            }

            listings.set(firstMatchIndex, updated);
            if (moveToTop && firstMatchIndex > 0) {
                listings.remove(firstMatchIndex);
                listings.add(0, updated);
            }
        }
    }

    private void forgetListing(long listingId) {
        synchronized (listingsLock) {
            listings.removeIf(listing -> listing.id() == listingId);
        }
        if (currentListing != null && currentListing.id() == listingId) {
            currentListing = null;
        }
        issuedInvites.keySet().removeIf(key -> key.listingId() == listingId);
    }

    private void pruneIssuedInvites(Listing listing) {
        Set<String> reservedPlayerKeys = listing.reservedSlots() == null
                ? Set.of()
                : listing.reservedSlots().stream()
                        .filter(Objects::nonNull)
                        .map(ReservedSlot::playerUUID)
                        .map(Listing::playerKey)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        issuedInvites.entrySet().removeIf(entry -> entry.getKey().listingId() == listing.id()
                && !reservedPlayerKeys.contains(Listing.playerKey(entry.getValue().targetUUID().toString())));
    }

    private static IssuedInviteKey issuedInviteKey(long listingId, String username) {
        return new IssuedInviteKey(listingId, username.trim().toLowerCase(Locale.ROOT));
    }

    private Listing findListingById(long listingId) {
        for (Listing existing : listings) {
            if (existing != null && existing.id() == listingId) {
                return existing;
            }
        }
        return null;
    }

    private void refreshCurrentListing() {
        currentListing = selectCurrentListing(listings, player.uuid(), currentListing);
    }

    static Listing selectCurrentListing(List<Listing> listings, String myUUID, Listing previousCurrentListing) {
        if (listings == null || myUUID == null || myUUID.isBlank()) {
            return null;
        }

        if (previousCurrentListing != null) {
            for (Listing listing : listings) {
                if (listing != null && listing.id() == previousCurrentListing.id() && listing.hasMember(myUUID)) {
                    return listing;
                }
            }
        }
        for (Listing listing : listings) {
            if (listing != null && listing.hasMember(myUUID)) {
                return listing;
            }
        }
        for (Listing listing : listings) {
            if (listing != null && listing.isLedBy(myUUID)) {
                return listing;
            }
        }
        return null;
    }
}
