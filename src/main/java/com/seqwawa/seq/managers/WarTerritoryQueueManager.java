package com.seqwawa.seq.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.war.WarState;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed.Participant;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed.TerritoryQueue;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.utils.PacketTextNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;

public final class WarTerritoryQueueManager {
    static final Duration OBSERVATION_RETRY_DELAY = Duration.ofSeconds(5);
    static final int MAX_PENDING_OBSERVATIONS = 24;
    private static final int MAX_TIMED_OBSERVATION_RETRIES = 3;
    private static final int MAX_RECENT_OBSERVATIONS = 128;
    private static final int MAX_RECENT_QUEUE_SNAPSHOTS = 128;
    private static final int MISSED_WAR_BLAME_VARIANT_COUNT = 6;
    private static final Duration OBSERVATION_DEDUPE_WINDOW = Duration.ofSeconds(15);
    static final Duration MISSED_WAR_MIN_DELAY = Duration.ofSeconds(1);
    static final Duration MISSED_WAR_MAX_DELAY = Duration.ofSeconds(10);
    private static final Duration MISSED_WAR_CACHE_RETENTION = Duration.ofSeconds(30);
    private static final Duration WAR_ENTRY_EARLY_TOLERANCE = Duration.ofSeconds(2);
    private static final Duration WAR_ENTRY_LATE_TOLERANCE = Duration.ofSeconds(12);
    private static final String NOBODY_LOGGED_IN_MESSAGE = "Nobody logged in for the war.";
    private static final Pattern MINECRAFT_USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final Pattern DEFENSE_MESSAGE_PATTERN = Pattern.compile(
            "^(.{1,128}?) defense is (Very Low|Low|Medium|High|Very High)$");
    private static final Pattern QUEUE_CONFIRMATION_PATTERN = Pattern.compile(
            "^The war for (?<territory>.{1,128}?) will start in "
                    + "(?:(?<minutes>\\d+) minutes?(?: and (?<seconds>\\d+) seconds?)?"
                    + "|(?<secondsOnly>\\d+) seconds?)\\.$",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> DEFENSE_RATINGS =
            Set.of("Very Low", "Low", "Medium", "High", "Very High");

    public interface Gateway {
        CompletableFuture<?> observe(Observation observation);

        CompletableFuture<WarTerritoryQueueFeed> join(long queueId);

        CompletableFuture<WarTerritoryQueueFeed> leave(long queueId);
    }

    interface Availability {
        boolean available();

        void refresh();
    }

    public record Observation(
            String minecraftUsername,
            String nickname,
            String territory,
            String defenseRating,
            Integer queueDurationSeconds) {
        public Observation(String minecraftUsername, String nickname, String territory, String defenseRating) {
            this(minecraftUsername, nickname, territory, defenseRating, null);
        }

        static Observation confirmation(String territory, int queueDurationSeconds) {
            return new Observation(null, null, territory, null, queueDurationSeconds);
        }

        public Observation {
            minecraftUsername = normalizeOptional(minecraftUsername);
            nickname = normalizeOptional(nickname);
            if (nickname != null && nickname.length() > 64) {
                throw new IllegalArgumentException("Nickname is too long.");
            }
            territory = normalizeRequired(territory, "Territory");
            if (territory.length() > 128) {
                throw new IllegalArgumentException("Territory is too long.");
            }
            defenseRating = normalizeOptional(defenseRating);
            if (queueDurationSeconds != null && (queueDurationSeconds < 1 || queueDurationSeconds > 3_600)) {
                throw new IllegalArgumentException("Queue duration must be between 1 and 3600 seconds.");
            }
            boolean provisional = minecraftUsername == null && nickname == null && defenseRating == null;
            if (provisional) {
                if (queueDurationSeconds == null) {
                    throw new IllegalArgumentException("A timer-only confirmation requires a queue duration.");
                }
            } else {
                if (minecraftUsername == null || !MINECRAFT_USERNAME_PATTERN.matcher(minecraftUsername).matches()) {
                    throw new IllegalArgumentException("A valid Minecraft username is required.");
                }
                if (defenseRating == null || !DEFENSE_RATINGS.contains(defenseRating)) {
                    throw new IllegalArgumentException("A valid defense rating is required.");
                }
            }
        }

        boolean provisional() {
            return minecraftUsername == null;
        }

        String dedupeKey() {
            if (provisional()) {
                return "confirmation\u0000" + territory.toLowerCase(Locale.ROOT);
            }
            return baseDedupeKey()
                    + '\u0000'
                    + (queueDurationSeconds == null ? "untimed" : "timed");
        }

        String timedDedupeKey() {
            if (provisional()) {
                return dedupeKey();
            }
            return baseDedupeKey() + "\u0000timed";
        }

        private String baseDedupeKey() {
            return minecraftUsername.toLowerCase(Locale.ROOT)
                    + '\u0000'
                    + territory.toLowerCase(Locale.ROOT)
                    + '\u0000'
                    + defenseRating;
        }
    }

    record QueueConfirmation(String territory, int durationSeconds) {}

    public record ActionResult(boolean success, String code, String message) {}

    private final Gateway gateway;
    private final Clock clock;
    private final LiveWarState war;
    private final Availability availability;
    private final Consumer<Notice> missedWarNotifier;
    private final BooleanSupplier missedWarMessagesEnabled;
    private final BooleanSupplier hudEnabled;
    private final ArrayDeque<PendingObservation> pendingObservations = new ArrayDeque<>();
    private final LinkedHashMap<String, Instant> recentObservations = new LinkedHashMap<>();
    private final LinkedHashMap<Long, TerritoryQueue> recentQueueSnapshots = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Instant> notifiedMissedWars = new LinkedHashMap<>();
    private final Map<Long, PendingMembershipMutation> pendingMembershipMutations = new LinkedHashMap<>();

    private WarState remembered;
    private WarTerritoryQueueFeed sortedFeed;
    private List<TerritoryQueue> sortedQueues = List.of();
    private long generation;
    private long nextObservationAttemptAtMillis;
    private CompletableFuture<?> observationInFlight;

    public WarTerritoryQueueManager(
            ApiClient api, LiveWarState war, java.util.function.Supplier<WarPlannerManager> planner) {
        this(
                new ApiGateway(api),
                Clock.systemUTC(),
                war,
                new PlannerAvailability(planner),
                NoticeLines::show,
                () -> SeqClient.warQueueMissMessagesSetting != null
                        && SeqClient.warQueueMissMessagesSetting.getValue(),
                () -> SeqClient.warQueueHudEnabledSetting == null
                        || SeqClient.warQueueHudEnabledSetting.getValue());
    }

    WarTerritoryQueueManager(
            Gateway gateway,
            Clock clock,
            LiveWarState war,
            Availability availability,
            Consumer<Notice> missedWarNotifier,
            BooleanSupplier missedWarMessagesEnabled,
            BooleanSupplier hudEnabled) {
        this.gateway = java.util.Objects.requireNonNull(gateway, "gateway");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.war = java.util.Objects.requireNonNull(war, "war");
        this.availability = java.util.Objects.requireNonNull(availability, "availability");
        this.missedWarNotifier = java.util.Objects.requireNonNull(missedWarNotifier, "missedWarNotifier");
        this.missedWarMessagesEnabled =
                java.util.Objects.requireNonNull(missedWarMessagesEnabled, "missedWarMessagesEnabled");
        this.hudEnabled = java.util.Objects.requireNonNull(hudEnabled, "hudEnabled");
    }

    public boolean isHudVisible() {
        return hudEnabled.getAsBoolean();
    }

    public boolean isCurrent() {
        return war.standing() == LiveWarState.Standing.CURRENT;
    }

    public Duration outdatedFor() {
        return war.outdatedFor();
    }

    public Instant serverNow() {
        return war.serverNow();
    }

    public String localPlayerUuid() {
        WarState known = war.lastKnown();
        return known == null ? null : known.access().playerUuid();
    }

    public List<TerritoryQueue> activeQueues() {
        return unexpired(war.current());
    }

    public List<TerritoryQueue> lastKnownQueues() {
        return unexpired(war.lastKnown());
    }

    private List<TerritoryQueue> unexpired(WarState state) {
        return state == null ? List.of() : unexpired(state.territoryQueues(), serverNow());
    }

    synchronized List<TerritoryQueue> unexpired(WarTerritoryQueueFeed feed, Instant now) {
        if (feed != sortedFeed) {
            sortedQueues = feed.queues().stream()
                    .filter(WarTerritoryQueueManager::isCacheableQueue)
                    .sorted(Comparator.comparing(TerritoryQueue::expiresAt)
                            .thenComparing(TerritoryQueue::territory, String.CASE_INSENSITIVE_ORDER)
                            .thenComparingLong(TerritoryQueue::id))
                    .toList();
            sortedFeed = feed;
        }
        // Keep the entire sorted snapshot so a server clock correction can restore an expired row.
        int first = 0;
        while (first < sortedQueues.size() && sortedQueues.get(first).isExpired(now)) first++;
        return first == 0 ? sortedQueues : sortedQueues.subList(first, sortedQueues.size());
    }

    public synchronized Optional<String> enteredTerritoryForLocalPlayer() {
        Instant now = serverNow();
        cleanupRecentQueueSnapshots(now);
        String playerUuid = localPlayerUuid();
        List<TerritoryQueue> candidates = recentQueueSnapshots.values().stream()
                .filter(queue -> queue.expiresAt() != null)
                .filter(queue -> !queue.expiresAt().isBefore(now.minus(WAR_ENTRY_LATE_TOLERANCE)))
                .filter(queue -> !queue.expiresAt().isAfter(now.plus(WAR_ENTRY_EARLY_TOLERANCE)))
                .toList();
        List<TerritoryQueue> localCandidates = candidates.stream()
                .filter(queue -> belongsToPlayer(queue, playerUuid))
                .toList();
        if (!localCandidates.isEmpty()) {
            return localCandidates.size() == 1
                    ? Optional.of(localCandidates.getFirst().territory())
                    : Optional.empty();
        }
        return candidates.size() == 1
                ? Optional.of(candidates.getFirst().territory())
                : Optional.empty();
    }

    public synchronized void tick() {
        WarState current = war.current();
        if (current != null && current != remembered) {
            remembered = current;
            reconcileRecentQueueSnapshots(current.territoryQueues(), serverNow());
        }
        cleanupRecentObservations(clock.instant());
        cleanupRecentQueueSnapshots(serverNow());
        if (observationInFlight == null
                && !pendingObservations.isEmpty()
                && clock.millis() >= nextObservationAttemptAtMillis) {
            startObservation();
        }
    }

    public boolean onSystemChat(Component message) {
        if (!availability.available()) {
            return false;
        }
        if (isNobodyLoggedInMessage(message)) {
            notifyMissedWar();
            return false;
        }
        Optional<QueueConfirmation> confirmation = parseQueueConfirmation(message);
        if (confirmation.isPresent()) {
            QueueConfirmation parsed = confirmation.get();
            Instant expiresAt = clock.instant().plusSeconds(parsed.durationSeconds());
            enqueueObservation(new PendingObservation(
                    Observation.confirmation(parsed.territory(), parsed.durationSeconds()), expiresAt, 0));
            return false;
        }
        Optional<Observation> parsed = parseGuildObservation(message);
        return parsed.isPresent() && enqueueObservation(PendingObservation.untimed(parsed.get()));
    }

    static boolean isNobodyLoggedInMessage(Component message) {
        if (message == null) {
            return false;
        }
        return isNobodyLoggedInMessage(PacketTextNormalizer.normalizeForParsing(message.getString()));
    }

    static boolean isNobodyLoggedInMessage(String normalizedMessage) {
        return normalizedMessage != null && NOBODY_LOGGED_IN_MESSAGE.equals(normalizedMessage.trim());
    }

    static Optional<QueueConfirmation> parseQueueConfirmation(Component message) {
        if (message == null) {
            return Optional.empty();
        }
        return parseQueueConfirmation(PacketTextNormalizer.normalizeForParsing(message.getString()));
    }

    static Optional<QueueConfirmation> parseQueueConfirmation(String normalizedMessage) {
        if (normalizedMessage == null || normalizedMessage.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = QUEUE_CONFIRMATION_PATTERN.matcher(normalizedMessage.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            long minutes = parseOptionalLong(matcher.group("minutes"));
            long seconds = parseOptionalLong(matcher.group("seconds"))
                    + parseOptionalLong(matcher.group("secondsOnly"));
            long durationSeconds = Math.addExact(Math.multiplyExact(minutes, 60L), seconds);
            if (durationSeconds < 1 || durationSeconds > 3_600) {
                return Optional.empty();
            }
            return Optional.of(new QueueConfirmation(matcher.group("territory").trim(), (int) durationSeconds));
        } catch (ArithmeticException | NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    static Optional<Observation> parseGuildObservation(Component message) {
        if (!ChatManager.hasLeadingGuildChatColor(message)) {
            return Optional.empty();
        }
        ChatManager.ParsedMessage parsed = ChatManager.parseGuildMessage(message);
        if (parsed == null) {
            return Optional.empty();
        }
        String normalizedContent = PacketTextNormalizer.normalizeForParsing(parsed.message());
        Matcher matcher = DEFENSE_MESSAGE_PATTERN.matcher(normalizedContent);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Observation(
                    parsed.username(), parsed.nickname(), matcher.group(1), matcher.group(2)));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    public synchronized CompletableFuture<ActionResult> toggleQueueMembership(long queueId) {
        if (queueId <= 0) {
            return completedFailure("territory_queue_not_found", "That territory queue no longer exists.");
        }

        TerritoryQueue queue = activeQueues().stream()
                .filter(candidate -> candidate.id() == queueId)
                .findFirst()
                .orElse(null);
        if (queue == null) {
            return completedFailure("territory_queue_not_found", "That territory queue no longer exists.");
        }

        String playerUuid = localPlayerUuid();
        PendingMembershipMutation existing = pendingMembershipMutations.get(queueId);
        if (existing != null && !existing.isContainedIn(war.current().territoryQueues().revision(), queue, playerUuid)) {
            return existing.result();
        }

        if (playerUuid.equalsIgnoreCase(queue.queuedBy())) {
            return CompletableFuture.completedFuture(
                    new ActionResult(true, null, "You queued this territory and remain its owner."));
        }

        MembershipAction action = queue.hasParticipant(playerUuid)
                ? MembershipAction.LEAVE
                : MembershipAction.JOIN;
        return startMembershipMutation(queueId, action);
    }

    private CompletableFuture<ActionResult> startMembershipMutation(long queueId, MembershipAction action) {
        final CompletableFuture<WarTerritoryQueueFeed> request;
        try {
            request = action == MembershipAction.JOIN ? gateway.join(queueId) : gateway.leave(queueId);
        } catch (RuntimeException exception) {
            ErrorDetails details = errorDetails(exception);
            return completedFailure(details.code(), details.message());
        }

        CompletableFuture<ActionResult> result = new CompletableFuture<>();
        PendingMembershipMutation pending = new PendingMembershipMutation(action, request, result);
        pendingMembershipMutations.put(queueId, pending);
        long requestGeneration = generation;
        request.whenComplete((ignored, error) ->
                completeMembershipMutation(queueId, requestGeneration, pending, error));
        return result;
    }

    public synchronized void reset() {
        resetForWorldTransition();
        recentQueueSnapshots.clear();
        notifiedMissedWars.clear();
        remembered = null;
        sortedFeed = null;
        sortedQueues = List.of();
    }

    public synchronized void resetForWorldTransition() {
        if (pendingObservations.isEmpty()
                && observationInFlight == null
                && recentObservations.isEmpty()
                && pendingMembershipMutations.isEmpty()) {
            return;
        }
        generation++;
        nextObservationAttemptAtMillis = 0L;
        pendingObservations.clear();
        recentObservations.clear();
        if (observationInFlight != null) {
            observationInFlight.cancel(true);
            observationInFlight = null;
        }
        for (PendingMembershipMutation pending : new ArrayList<>(pendingMembershipMutations.values())) {
            pending.result().complete(new ActionResult(
                    false, "queue_context_changed", "The war queue context changed before the update completed."));
            pending.request().cancel(true);
        }
        pendingMembershipMutations.clear();
    }

    int pendingObservationCount() {
        synchronized (this) {
            return pendingObservations.size() + (observationInFlight == null ? 0 : 1);
        }
    }

    private synchronized boolean enqueueObservation(PendingObservation pending) {
        if (!availability.available()) {
            return false;
        }
        Observation observation = pending.observation();
        Instant now = clock.instant();
        cleanupRecentObservations(now);
        String key = observation.dedupeKey();
        Instant observedAt = recentObservations.get(key);
        if (observedAt != null && observedAt.plus(OBSERVATION_DEDUPE_WINDOW).isAfter(now)) {
            return false;
        }
        if (observation.queueDurationSeconds() == null) {
            Instant timedAt = recentObservations.get(observation.timedDedupeKey());
            if (timedAt != null && timedAt.plus(OBSERVATION_DEDUPE_WINDOW).isAfter(now)) {
                return false;
            }
        }
        if (pending.timed()) {
            pendingObservations.removeIf(candidate -> candidate.timed() && candidate.sameQueue(pending));
        }
        if (pendingObservations.size() >= MAX_PENDING_OBSERVATIONS && pending.timed()) {
            PendingObservation displaced = pendingObservations.removeLast();
            SeqClient.LOGGER.warn(
                    "[WarTerritoryQueue] Prioritizing confirmed timer territory='{}'; dropping queued territory='{}'",
                    observation.territory(),
                    displaced.observation().territory());
        } else if (pendingObservations.size() >= MAX_PENDING_OBSERVATIONS) {
            SeqClient.LOGGER.warn(
                    "[WarTerritoryQueue] Observation queue is full; dropping territory='{}' reporter='{}'",
                    observation.territory(),
                    observation.minecraftUsername());
            return false;
        }

        recentObservations.put(key, now);
        trimRecentObservations();
        if (pending.timed()) {
            pendingObservations.addFirst(pending);
            nextObservationAttemptAtMillis = 0L;
        } else {
            pendingObservations.addLast(pending);
        }
        if (observationInFlight == null && clock.millis() >= nextObservationAttemptAtMillis) {
            startObservation();
        }
        return true;
    }

    private void startObservation() {
        PendingObservation pending;
        Observation observation;
        do {
            if (pendingObservations.isEmpty()) {
                return;
            }
            pending = pendingObservations.removeFirst();
            observation = pending.forDispatch(clock.instant());
        } while (observation == null);

        long requestGeneration = generation;
        final CompletableFuture<?> request;
        try {
            request = gateway.observe(observation);
        } catch (RuntimeException exception) {
            scheduleTimedObservationRetry(pending, exception);
            return;
        }
        nextObservationAttemptAtMillis = 0L;
        observationInFlight = request;
        PendingObservation submitted = pending;
        Observation submittedObservation = observation;
        request.whenComplete((ignored, error) ->
                completeObservation(requestGeneration, request, submitted, submittedObservation, error));
    }

    private synchronized void completeObservation(
            long requestGeneration,
            CompletableFuture<?> request,
            PendingObservation pending,
            Observation observation,
            Throwable error) {
        if (observationInFlight == request) {
            observationInFlight = null;
        }
        if (requestGeneration != generation) {
            return;
        }
        if (error != null) {
            ErrorDetails details = errorDetails(error);
            boolean retrying = scheduleTimedObservationRetry(pending, error);
            SeqClient.LOGGER.warn(
                    "[WarTerritoryQueue] Observation failed territory='{}' reporter='{}' code='{}' retrying={} message='{}'",
                    observation.territory(),
                    observation.minecraftUsername(),
                    details.code(),
                    retrying,
                    details.message());
            return;
        }
        nextObservationAttemptAtMillis = 0L;
    }

    private boolean scheduleTimedObservationRetry(PendingObservation pending, Throwable error) {
        if (!pending.timed()
                || pending.retryCount() >= MAX_TIMED_OBSERVATION_RETRIES
                || !isRetriableObservationFailure(error)) {
            return false;
        }
        Instant retryAt = clock.instant().plus(OBSERVATION_RETRY_DELAY);
        if (!pending.queueExpiresAt().isAfter(retryAt)) {
            return false;
        }
        boolean newerTimedObservation = pendingObservations.stream()
                .anyMatch(candidate -> candidate.timed() && candidate.sameQueue(pending));
        if (newerTimedObservation) {
            return false;
        }
        if (pendingObservations.size() >= MAX_PENDING_OBSERVATIONS) {
            pendingObservations.removeLast();
        }
        pendingObservations.addFirst(pending.nextRetry());
        nextObservationAttemptAtMillis = clock.millis() + OBSERVATION_RETRY_DELAY.toMillis();
        return true;
    }

    private synchronized void completeMembershipMutation(
            long queueId,
            long requestGeneration,
            PendingMembershipMutation pending,
            Throwable error) {
        if (requestGeneration != generation) {
            pending.result().complete(new ActionResult(
                    false, "queue_context_changed", "The war queue context changed before the update completed."));
            return;
        }
        if (error != null) {
            pendingMembershipMutations.remove(queueId, pending);
            ErrorDetails details = errorDetails(error);
            pending.result().complete(new ActionResult(false, details.code(), details.message()));
            return;
        }
        String message = pending.action() == MembershipAction.JOIN
                ? "Joined territory queue."
                : "Left territory queue.";
        if (pending.action() == MembershipAction.JOIN) {
            availability.refresh();
        }
        pending.result().complete(new ActionResult(true, null, message));
    }

    private synchronized void notifyMissedWar() {
        Instant now = serverNow();
        cleanupRecentQueueSnapshots(now);
        List<TerritoryQueue> candidates = recentQueueSnapshots.values().stream()
                .filter(queue -> !notifiedMissedWars.containsKey(queue.id()))
                .filter(queue -> isWithinMissedWarWindow(queue.expiresAt(), now))
                .sorted(Comparator.comparing(TerritoryQueue::expiresAt).thenComparingLong(TerritoryQueue::id))
                .toList();
        if (candidates.isEmpty()) {
            SeqClient.LOGGER.debug("[WarTerritoryQueue] Missed-war message had no recent queue candidate");
            return;
        }

        TerritoryQueue matched = candidates.size() == 1 ? candidates.getFirst() : uniqueLocalCandidate(candidates);
        if (matched == null) {
            SeqClient.LOGGER.debug(
                    "[WarTerritoryQueue] Missed-war message was ambiguous across {} recent queues",
                    candidates.size());
            return;
        }

        recentQueueSnapshots.remove(matched.id());
        notifiedMissedWars.put(matched.id(), now);
        trimRecentQueueState();
        try {
            if (missedWarMessagesEnabled.getAsBoolean()) {
                missedWarNotifier.accept(NoticeTopic.GUILD.normal(formatMissedWarBlame(matched)));
            }
        } catch (RuntimeException exception) {
            SeqClient.LOGGER.warn(
                    "[WarTerritoryQueue] Could not display missed-war notification for territory='{}'",
                    matched.territory(),
                    exception);
        }
    }

    private TerritoryQueue uniqueLocalCandidate(List<TerritoryQueue> candidates) {
        List<TerritoryQueue> localCandidates = candidates.stream()
                .filter(queue -> belongsToPlayer(queue, localPlayerUuid()))
                .toList();
        return localCandidates.size() == 1 ? localCandidates.getFirst() : null;
    }

    private static boolean belongsToPlayer(TerritoryQueue queue, String playerUuid) {
        if (queue == null || playerUuid == null || playerUuid.isBlank()) {
            return false;
        }
        return playerUuid.equalsIgnoreCase(queue.queuedBy()) || queue.hasParticipant(playerUuid);
    }

    static boolean isWithinMissedWarWindow(Instant expiresAt, Instant now) {
        if (expiresAt == null || now == null) {
            return false;
        }
        Instant earliest = expiresAt.plus(MISSED_WAR_MIN_DELAY);
        Instant latest = expiresAt.plus(MISSED_WAR_MAX_DELAY);
        return !now.isBefore(earliest) && !now.isAfter(latest);
    }

    static String formatMissedWarBlame(TerritoryQueue queue) {
        String territory = queue == null ? null : normalizeOptional(queue.territory());
        if (territory == null) {
            territory = "Unknown territory";
        }
        List<String> usernames = blamedUsernames(queue);
        String players = naturalLanguageList(usernames);
        int variant = queue == null
                ? 0
                : (int) Math.floorMod(queue.id(), (long) MISSED_WAR_BLAME_VARIANT_COUNT);
        return switch (variant) {
            case 1 -> territory + " called. " + players + " sent it straight to voicemail.";
            case 2 -> "The war at " + territory + " began exactly as " + players + " planned: without them.";
            case 3 -> players + " chose peace. Unfortunately, they queued a war at " + territory + ".";
            case 4 -> "Breaking: "
                    + players
                    + " successfully avoided the war they queued for at "
                    + territory
                    + ".";
            case 5 -> "Nobody entered "
                    + territory
                    + ". "
                    + players
                    + (usernames.size() == 1 ? " was" : " were")
                    + " last seen fighting the login button.";
            default -> territory
                    + " started with nobody inside. Blame "
                    + players
                    + ", apparently they queued for moral support.";
        };
    }

    static List<String> blamedUsernames(TerritoryQueue queue) {
        if (queue == null) {
            return List.of("Unknown");
        }

        LinkedHashMap<String, String> names = new LinkedHashMap<>();
        List<Participant> participants = queue.participants().stream()
                .sorted(Comparator.comparingInt(Participant::position))
                .toList();
        boolean hasOwnerPosition = participants.stream().anyMatch(participant -> participant.position() == 0);
        if (queue.provisional()) {
            addBlameName(names, null);
        } else if (!hasOwnerPosition) {
            addBlameName(names, queue.minecraftUsername());
        }

        for (Participant participant : participants) {
            String username = participant.minecraftUsername();
            if (username == null && participant.position() == 0) {
                username = queue.minecraftUsername();
            }
            addBlameName(names, username);
        }
        if (names.isEmpty()) {
            addBlameName(names, queue.minecraftUsername());
        }
        return List.copyOf(names.values());
    }

    private static void addBlameName(Map<String, String> names, String username) {
        String displayName = normalizeOptional(username);
        if (displayName == null) {
            displayName = "Unknown";
        }
        names.putIfAbsent(displayName.toLowerCase(Locale.ROOT), displayName);
    }

    private static String naturalLanguageList(List<String> values) {
        if (values.size() == 1) {
            return values.getFirst();
        }
        if (values.size() == 2) {
            return values.get(0) + " and " + values.get(1);
        }
        return String.join(", ", values.subList(0, values.size() - 1))
                + ", and "
                + values.getLast();
    }

    private void reconcileRecentQueueSnapshots(WarTerritoryQueueFeed received, Instant now) {
        Set<Long> liveQueueIds = new java.util.HashSet<>();
        for (TerritoryQueue queue : received.queues()) {
            if (isCacheableQueue(queue)) {
                liveQueueIds.add(queue.id());
            }
        }

        Iterator<Map.Entry<Long, TerritoryQueue>> iterator = recentQueueSnapshots.entrySet().iterator();
        while (iterator.hasNext()) {
            TerritoryQueue cached = iterator.next().getValue();
            boolean missing = !liveQueueIds.contains(cached.id());
            if (missing
                    && (now.isBefore(cached.expiresAt())
                            || wasReplacedBeforeExpiry(cached, received.queues()))) {
                iterator.remove();
            }
        }
        for (TerritoryQueue queue : received.queues()) {
            if (isCacheableQueue(queue) && !notifiedMissedWars.containsKey(queue.id())) {
                recentQueueSnapshots.put(queue.id(), queue);
            }
        }
        cleanupRecentQueueSnapshots(now);
        trimRecentQueueState();
    }

    private static boolean wasReplacedBeforeExpiry(TerritoryQueue cached, List<TerritoryQueue> liveQueues) {
        return liveQueues.stream()
                .filter(WarTerritoryQueueManager::isCacheableQueue)
                .filter(queue -> queue.id() != cached.id())
                .filter(queue -> queue.territory().equalsIgnoreCase(cached.territory()))
                .anyMatch(queue -> queue.queuedAt() != null && queue.queuedAt().isBefore(cached.expiresAt()));
    }

    private static boolean isCacheableQueue(TerritoryQueue queue) {
        return queue != null && queue.id() > 0 && !queue.territory().isBlank() && queue.expiresAt() != null;
    }

    private void cleanupRecentQueueSnapshots(Instant now) {
        recentQueueSnapshots.entrySet().removeIf(entry -> {
            Instant expiresAt = entry.getValue().expiresAt();
            return expiresAt == null || !expiresAt.plus(MISSED_WAR_CACHE_RETENTION).isAfter(now);
        });
        notifiedMissedWars.entrySet().removeIf(
                entry -> !entry.getValue().plus(MISSED_WAR_CACHE_RETENTION).isAfter(now));
    }

    private void trimRecentQueueState() {
        trimOldestEntries(recentQueueSnapshots, MAX_RECENT_QUEUE_SNAPSHOTS);
        trimOldestEntries(notifiedMissedWars, MAX_RECENT_QUEUE_SNAPSHOTS);
    }

    private static <K, V> void trimOldestEntries(LinkedHashMap<K, V> entries, int maximumSize) {
        while (entries.size() > maximumSize) {
            Iterator<K> iterator = entries.keySet().iterator();
            iterator.next();
            iterator.remove();
        }
    }

    private void cleanupRecentObservations(Instant now) {
        Iterator<Map.Entry<String, Instant>> iterator = recentObservations.entrySet().iterator();
        while (iterator.hasNext()) {
            Instant observedAt = iterator.next().getValue();
            if (!observedAt.plus(OBSERVATION_DEDUPE_WINDOW).isAfter(now)) {
                iterator.remove();
            }
        }
    }

    private void trimRecentObservations() {
        while (recentObservations.size() > MAX_RECENT_OBSERVATIONS) {
            Iterator<String> iterator = recentObservations.keySet().iterator();
            iterator.next();
            iterator.remove();
        }
    }

    private static CompletableFuture<ActionResult> completedFailure(String code, String message) {
        return CompletableFuture.completedFuture(new ActionResult(false, code, message));
    }

    private static ErrorDetails errorDetails(Throwable throwable) {
        Throwable cause = unwrap(throwable);
        if (cause instanceof ApiClient.ApiException apiException) {
            String code = "territory_queue_request_failed";
            String message = "Territory queue request failed.";
            try {
                JsonObject body = JsonParser.parseString(apiException.getResponseBody()).getAsJsonObject();
                if (body.has("code") && !body.get("code").isJsonNull()) {
                    code = body.get("code").getAsString();
                } else if (body.has("error") && !body.get("error").isJsonNull()) {
                    code = body.get("error").getAsString();
                }
                if (body.has("message") && !body.get("message").isJsonNull()) {
                    message = body.get("message").getAsString();
                }
            } catch (RuntimeException ignored) {
                message = safeMessage(apiException);
            }
            return new ErrorDetails(code, message);
        }
        return new ErrorDetails("territory_queue_request_failed", safeMessage(cause));
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current != null
                && (current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current == null ? new IllegalStateException("Unknown territory queue failure") : current;
    }

    private static boolean isRetriableObservationFailure(Throwable throwable) {
        Throwable cause = unwrap(throwable);
        if (cause instanceof ApiClient.ApiException apiException) {
            int status = apiException.getStatusCode();
            return status == 408 || status == 429 || status >= 500;
        }
        return true;
    }

    private static String safeMessage(Throwable throwable) {
        if (throwable == null || throwable.getMessage() == null || throwable.getMessage().isBlank()) {
            return "Territory queue request failed.";
        }
        return throwable.getMessage();
    }

    private static String normalizeRequired(String value, String label) {
        String normalized = normalizeOptional(value);
        if (normalized == null) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return normalized;
    }

    private static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private static long parseOptionalLong(String value) {
        return value == null ? 0L : Long.parseLong(value);
    }

    private enum MembershipAction {
        JOIN,
        LEAVE
    }

    private record PendingMembershipMutation(
            MembershipAction action,
            CompletableFuture<WarTerritoryQueueFeed> request,
            CompletableFuture<ActionResult> result) {

        boolean isContainedIn(long revision, TerritoryQueue queue, String playerUuid) {
            WarTerritoryQueueFeed answer = request.isCompletedExceptionally() ? null : request.getNow(null);
            return answer != null && answer.revision() <= revision
                    || queue.hasParticipant(playerUuid) == (action == MembershipAction.JOIN);
        }
    }

    private record PendingObservation(Observation observation, Instant queueExpiresAt, int retryCount) {
        static PendingObservation untimed(Observation observation) {
            return new PendingObservation(observation, null, 0);
        }

        boolean timed() {
            return queueExpiresAt != null;
        }

        boolean sameQueue(PendingObservation other) {
            return other != null
                    && observation.territory().equalsIgnoreCase(other.observation.territory())
                    && (observation.provisional()
                            || other.observation.provisional()
                            || observation.minecraftUsername().equalsIgnoreCase(other.observation.minecraftUsername()));
        }

        Observation forDispatch(Instant now) {
            if (!timed()) {
                return observation;
            }
            long remainingMillis = Duration.between(now, queueExpiresAt).toMillis();
            if (remainingMillis <= 0L) {
                return null;
            }
            int remainingSeconds = (int) Math.max(1L, Math.min(3_600L, (remainingMillis + 999L) / 1_000L));
            return new Observation(
                    observation.minecraftUsername(),
                    observation.nickname(),
                    observation.territory(),
                    observation.defenseRating(),
                    remainingSeconds);
        }

        PendingObservation nextRetry() {
            return new PendingObservation(observation, queueExpiresAt, retryCount + 1);
        }
    }

    private record ErrorDetails(String code, String message) {}

    private record ApiGateway(ApiClient api) implements Gateway {
        @Override
        public CompletableFuture<?> observe(Observation observation) {
            if (observation.provisional()) {
                return api.submitWarTerritoryQueueConfirmation(
                        observation.territory(), observation.queueDurationSeconds());
            }
            return api.submitWarTerritoryQueueObservation(
                    observation.minecraftUsername(),
                    observation.nickname(),
                    observation.territory(),
                    observation.defenseRating(),
                    observation.queueDurationSeconds());
        }

        @Override
        public CompletableFuture<WarTerritoryQueueFeed> join(long queueId) {
            return api.joinWarTerritoryQueue(queueId);
        }

        @Override
        public CompletableFuture<WarTerritoryQueueFeed> leave(long queueId) {
            return api.leaveWarTerritoryQueue(queueId);
        }
    }

    private record PlannerAvailability(java.util.function.Supplier<WarPlannerManager> planner)
            implements Availability {
        @Override
        public boolean available() {
            return !planner.get().ownAvailabilityRemaining().isZero();
        }

        @Override
        public void refresh() {
            planner.get().refreshNow();
        }
    }
}
