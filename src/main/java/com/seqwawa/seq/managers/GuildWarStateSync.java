package com.seqwawa.seq.managers;

import com.seqwawa.seq.model.war.GuildWarObservation;
import com.seqwawa.seq.model.war.GuildWarState;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public final class GuildWarStateSync {
    static final long MAX_PENDING_AGE_MS = 30_000;
    private static final int MAX_PENDING = 24;
    public interface Gateway {
        CompletableFuture<?> observe(GuildWarObservation report);
    }

    private final Gateway gateway;
    private final LiveWarState war;
    private final LongSupplier clock;
    private final BooleanSupplier canSync;
    private final Consumer<Runnable> executor;
    private final CheapestQueueTracker tracker;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final LinkedHashMap<String, CheapestQueueTracker.Observation> recent = new LinkedHashMap<>();
    private CompletableFuture<?> inFlight;
    private GuildWarState applied;
    private long nextAttempt;
    private long generation;
    private long deniedUntil;
    private boolean previouslyAllowed;

    public GuildWarStateSync(Gateway gateway, LiveWarState war, LongSupplier clock, BooleanSupplier canSync,
            Consumer<Runnable> executor, Consumer<String> effect) {
        this.gateway = gateway;
        this.war = war;
        this.clock = clock;
        this.canSync = canSync;
        this.executor = executor;
        tracker = new CheapestQueueTracker(clock, effect, this::observed);
    }

    public CheapestQueueTracker tracker() { return tracker; }

    private void observed(CheapestQueueTracker.Observation observation) {
        if (!canSync.getAsBoolean() || clock.getAsLong() < deniedUntil) return;
        String key = "HQ_MENU";
        var previous = recent.get(key);
        if (observation.source().equals("HQ_MENU") && previous != null
                && Objects.equals(previous.territory(), observation.territory())
                && observation.capturedAtMs() - previous.capturedAtMs() < 60_000) return;
        if (observation.source().equals("HQ_CHANGED")) recent.clear();
        if (observation.source().equals("HQ_MENU")) recent.put(key, observation);
        if (pending.size() == MAX_PENDING) pending.removeFirst();
        pending.addLast(new Pending(observation, 0));
    }

    public void tick() {
        if (!canSync.getAsBoolean()) {
            if (previouslyAllowed) reset();
            return;
        }
        previouslyAllowed = true;
        long now = clock.getAsLong();
        applyPushedState();
        pending.removeIf(p -> now - p.event().capturedAtMs() >= MAX_PENDING_AGE_MS);
        tracker.expireEvidence();
        if (inFlight == null && now >= nextAttempt && !pending.isEmpty()) send(pending.removeFirst());
    }

    private void applyPushedState() {
        var current = war.current();
        if (current == null || current.guildState() == applied) return;
        applied = current.guildState();
        tracker.applySharedState(applied.hqTerritory(), applied.hqStyle(),
                localTime(applied.hqObservedAt()), localTime(applied.styleObservedAt()),
                localTime(applied.stylesInvalidatedAt()));
    }

    private void send(Pending sent) {
        long requestGeneration = generation;
        var event = sent.event();
        CompletableFuture<?> request;
        try {
            request = gateway.observe(new GuildWarObservation(event.source(), event.territory(), event.style(),
                    war.serverTimeAt(event.capturedAtMs())));
        } catch (RuntimeException error) {
            failed(sent);
            return;
        }
        inFlight = request;
        request.whenComplete((ignored, error) -> executor.accept(() -> {
            if (requestGeneration != generation || inFlight != request) return;
            inFlight = null;
            if (accessDenied(error)) {
                reset();
                deniedUntil = clock.getAsLong() + 60_000;
                nextAttempt = deniedUntil;
            } else if (error != null) {
                failed(sent);
            } else {
                nextAttempt = 0;
            }
        }));
    }

    private long localTime(Instant observedAt) {
        return observedAt == null ? Long.MIN_VALUE : war.monotonicAt(observedAt);
    }

    private void failed(Pending sent) {
        if (sent.attempts() < 2 && pending.size() < MAX_PENDING
                && clock.getAsLong() - sent.event().capturedAtMs() < MAX_PENDING_AGE_MS) {
            pending.addFirst(new Pending(sent.event(), sent.attempts() + 1));
        }
        nextAttempt = clock.getAsLong() + 5_000;
    }

    private static boolean accessDenied(Throwable error) {
        while (error != null && (error instanceof java.util.concurrent.CompletionException
                || error instanceof java.util.concurrent.ExecutionException)) error = error.getCause();
        return error instanceof com.seqwawa.seq.network.ApiClient.ApiException api
                && (api.getStatusCode() == 401 || api.getStatusCode() == 403);
    }

    public void reset() {
        generation++;
        inFlight = null;
        pending.clear();
        recent.clear();
        applied = null;
        nextAttempt = 0;
        deniedUntil = 0;
        previouslyAllowed = false;
        tracker.reset();
    }

    private record Pending(CheapestQueueTracker.Observation event, int attempts) {}
}
