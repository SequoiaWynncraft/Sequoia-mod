package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.Refreshable;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.model.LeafAccount;
import com.seqwawa.seq.model.LeafEvents;
import com.seqwawa.seq.model.LeafQuests;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.auth.NotSignedInException;
import com.seqwawa.seq.session.SessionManager;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;

public final class LeafQuestService {

    public enum State {
        LOADING,
        READY,
        NOT_MEMBER,
        SIGNED_OUT,
        UNAVAILABLE
    }

    public record Snapshot(LeafAccount account, LeafQuests quests, LeafEvents recent, boolean recentFailed) {
        public static final Snapshot EMPTY = new Snapshot(LeafAccount.EMPTY, LeafQuests.EMPTY);

        public Snapshot(LeafAccount account, LeafQuests quests) {
            this(account, quests, LeafEvents.EMPTY, false);
        }

        public Snapshot(LeafAccount account, LeafQuests quests, LeafEvents recent) {
            this(account, quests, recent, false);
        }

        public Snapshot {
            recent = recent == null ? LeafEvents.EMPTY : recent;
        }

        Snapshot withRerolled(LeafQuests.Rerolled rerolled) {
            LeafAccount shownAccount = account == null ? LeafAccount.EMPTY : account;
            LeafQuests shownQuests = quests == null ? LeafQuests.EMPTY : quests;
            return new Snapshot(shownAccount.withLeaf(rerolled.leaf()), shownQuests.withQuest(rerolled.quest()), recent,
                    recentFailed);
        }
    }

    static final long REFRESH_INTERVAL_MS = Duration.ofMinutes(1).toMillis();
    static final Duration READ_DEADLINE = Duration.ofSeconds(45);
    static final Duration EVENTS_DEADLINE = Duration.ofSeconds(20);

    record Read(BooleanSupplier wanted) {}

    public enum Reroll {
        DONE,
        NOT_ENOUGH_LEAF,
        CHANGED,
        COST_CHANGED,
        BUSY,
        FAILED
    }

    private final Executor gameThread;
    private final Function<LeafQuests.Quest, CompletableFuture<LeafQuests.Rerolled>> rerolls;
    private final Refreshable<Snapshot> reads;
    private Snapshot preview;
    private String rerolling;
    private int generation;

    LeafQuestService(Function<Read, CompletableFuture<Snapshot>> fetcher, LongSupplier clock, Duration readDeadline,
            TickQueue gameThread) {
        this(fetcher, quest -> CompletableFuture.failedFuture(new UnsupportedOperationException("No rerolls here")),
                clock, readDeadline, gameThread);
    }

    LeafQuestService(Function<Read, CompletableFuture<Snapshot>> fetcher,
            Function<LeafQuests.Quest, CompletableFuture<LeafQuests.Rerolled>> rerolls, LongSupplier clock,
            Duration readDeadline,
            TickQueue gameThread) {
        this.gameThread = gameThread;
        this.rerolls = rerolls;
        this.reads = Refreshable.<Snapshot>builderWithTicket("Leaf quests",
                        ticket -> fetcher.apply(new Read(ticket::current)))
                .clock(clock)
                .handBack(gameThread)
                .refreshEveryMs(REFRESH_INTERVAL_MS)
                .deadlineMs(readDeadline.toMillis())
                .emptyValue(Snapshot.EMPTY)
                .clearOnFailure(failure -> signedOut(failure) || ApiClient.isNotLeafMember(failure))
                .whenFailed(failure -> {
                    if (!signedOut(failure) && !ApiClient.isNotLeafMember(failure)) {
                        SeqClient.LOGGER.warn("[Quests] Could not read quests from Leaf", failure);
                    }
                })
                .build();
    }

    public static LeafQuestService getInstance() {
        return SessionManager.getInstance().current().leafQuests();
    }

    public static LeafQuestService forSession(Function<Boolean, CompletableFuture<String>> tokens) {
        return new LeafQuestService(read -> fetch(read, tokens),
                quest -> ApiClient.getInstance().rerollLeafQuest(quest, tokens), Clocks::monotonicMillis,
                READ_DEADLINE, ClientThread.queue());
    }

    private static CompletableFuture<Snapshot> fetch(Read read, Function<Boolean, CompletableFuture<String>> tokens) {
        ApiClient api = ApiClient.getInstance();
        Function<Boolean, CompletableFuture<String>> tokenFor = sessionToken(read.wanted(), tokens);
        return api.getLeafQuests(true, tokenFor).thenCompose(quests -> {
            CompletableFuture<LeafEvents> events = api.getLeafEvents(tokenFor)
                    .orTimeout(EVENTS_DEADLINE.toMillis(), TimeUnit.MILLISECONDS)
                    .thenApply(recent -> recent == null ? LeafEvents.EMPTY : recent)
                    .exceptionally(failure -> null);
            return api.getLeafAccount(tokenFor).thenCombine(events, (account, recent) -> recent == null
                    ? new Snapshot(account, quests, LeafEvents.EMPTY, true)
                    : new Snapshot(account, quests, recent, false));
        });
    }

    static Function<Boolean, CompletableFuture<String>> sessionToken(BooleanSupplier sessionCurrent,
            Function<Boolean, CompletableFuture<String>> tokens) {
        return force -> sessionCurrent.getAsBoolean()
                ? tokens.apply(force)
                : CompletableFuture.failedFuture(new CancellationException("The session this read started under has ended"));
    }

    static boolean signedOut(Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof java.util.concurrent.CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause instanceof NotSignedInException;
    }

    public Snapshot snapshot() {
        Snapshot shown = preview;
        return shown != null ? shown : reads.value();
    }

    public State state() {
        if (preview != null) return State.READY;
        Refreshable.State<Snapshot> current = reads.state();
        if (current.hasValue()) return State.READY;
        if (current.loading() || current.failure() == null) return State.LOADING;
        if (signedOut(current.failure())) return State.SIGNED_OUT;
        if (ApiClient.isNotLeafMember(current.failure())) return State.NOT_MEMBER;
        return State.UNAVAILABLE;
    }

    public boolean refreshFailed() {
        Refreshable.State<Snapshot> current = reads.state();
        return preview == null && current.hasValue() && current.failure() != null;
    }

    public void reset() {
        preview = null;
        rerolling = null;
        generation++;
        reads.reset();
    }

    public void markStale() {
        gameThread.execute(reads::markStale);
    }

    public void showPreview(Snapshot sample) {
        reads.cancel();
        preview = sample;
    }

    /**
     * Asks Leaf to swap {@code quest} for another, paying the cost the board showed with
     * it, {@link LeafQuests.Quest#rerollLeaf()}, and nothing else. Once Leaf has, the
     * snapshot shows the new quest and balance at once, and the next refresh reads the
     * rest. Completes on the game thread. Game thread only.
     */
    public CompletableFuture<Reroll> reroll(LeafQuests.Quest quest) {
        if (preview != null || quest == null || !quest.rerollable()) return CompletableFuture.completedFuture(Reroll.FAILED);
        if (rerolling != null) return CompletableFuture.completedFuture(Reroll.BUSY);
        String questId = quest.id();
        rerolling = questId;
        int started = generation;
        CompletableFuture<Reroll> outcome = new CompletableFuture<>();
        rerolls.apply(quest).whenComplete((rerolled, failure) -> gameThread.execute(() -> {
            if (started != generation) {
                outcome.complete(Reroll.FAILED);
                return;
            }
            rerolling = null;
            if (failure == null && rerolled != null && rerolled.quest() != null && rerolled.quest().slot() != null) {
                reads.mutate(shown -> shown.withRerolled(rerolled));
                reads.markStale();
                outcome.complete(Reroll.DONE);
                return;
            }
            String code = ApiClient.leafErrorCode(failure);
            if ("insufficient_leaf".equals(code)) {
                outcome.complete(Reroll.NOT_ENOUGH_LEAF);
                return;
            }
            reads.markStale();
            if ("cost_changed".equals(code)) {
                outcome.complete(Reroll.COST_CHANGED);
                return;
            }
            if ("not_current".equals(code) || "not_rerollable".equals(code)) {
                outcome.complete(Reroll.CHANGED);
                return;
            }
            if (!signedOut(failure)) SeqClient.LOGGER.warn("[Quests] Could not reroll {}", questId, failure);
            outcome.complete(Reroll.FAILED);
        }));
        return outcome;
    }

    public String rerolling() {
        return rerolling;
    }

    public boolean requestRefresh() {
        return preview == null && reads.request();
    }
}
