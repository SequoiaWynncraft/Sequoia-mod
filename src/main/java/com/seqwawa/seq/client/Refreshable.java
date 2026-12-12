package com.seqwawa.seq.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * A value fetched in the background and kept for the game: the one implementation of
 * "fetch, throttle, keep the last good value, ignore stale results, give up after a
 * deadline".
 * <p>
 * Everything but the readers belongs to the game thread. A fetch runs wherever its
 * future runs, and its result is handed back through the builder's executor
 * ({@link ClientThread#executor()} in the game), so the value only ever changes on the
 * game thread. Readers on any thread see one consistent {@link State}.
 * <p>
 * {@link #reset()} and the deadline overtake a running fetch: its result is dropped when
 * it arrives, and its {@link Ticket} stops being current, so a reply meant for an account
 * that has since signed out never lands.
 */
public final class Refreshable<T> {

    public enum Phase {
        EMPTY,
        LOADING,
        READY,
        FAILED
    }

    public record State<T>(T value, boolean hasValue, long version, boolean loading, Throwable failure) {

        public Phase phase() {
            if (hasValue) {
                return Phase.READY;
            }
            if (loading) {
                return Phase.LOADING;
            }
            return failure == null ? Phase.EMPTY : Phase.FAILED;
        }
    }

    @FunctionalInterface
    public interface Ticket {
        boolean current();
    }

    private final String name;
    private final String owner;
    private final Function<Ticket, CompletableFuture<T>> fetch;
    private final LongSupplier clockMs;
    private final Executor handBack;
    private final long refreshEveryMs;
    private final long retryAfterMs;
    private final long deadlineMs;
    private final Predicate<Throwable> clearOnFailure;
    private final boolean keepEqualValue;
    private final boolean intervalFromFinish;
    private final T emptyValue;
    private final Consumer<T> whenFetched;
    private final Consumer<Throwable> whenFailed;

    private volatile State<T> state;
    private volatile Fetch running;
    private boolean attempted;
    private boolean lastFailed;
    private long intervalFromMs;
    private boolean stale;
    private CompletableFuture<State<T>> settled;

    private Refreshable(Builder<T> builder) {
        this.name = builder.name;
        this.owner = "Refreshable '" + builder.name + "'";
        this.fetch = Objects.requireNonNull(builder.fetch, "fetch");
        this.clockMs = builder.clockMs;
        this.handBack = builder.handBack;
        this.refreshEveryMs = builder.refreshEveryMs;
        this.retryAfterMs = builder.retryAfterMs < 0 ? builder.refreshEveryMs : builder.retryAfterMs;
        this.deadlineMs = builder.deadlineMs;
        this.clearOnFailure = builder.clearOnFailure;
        this.keepEqualValue = builder.keepEqualValue;
        this.intervalFromFinish = builder.intervalFromFinish;
        this.emptyValue = builder.emptyValue;
        this.whenFetched = builder.whenFetched;
        this.whenFailed = builder.whenFailed;
        this.state = new State<>(emptyValue, false, 0, false, null);
    }

    public static <T> Builder<T> builder(String name, Supplier<CompletableFuture<T>> fetch) {
        Objects.requireNonNull(fetch, "fetch");
        return new Builder<>(name, ticket -> fetch.get());
    }

    public static <T> Builder<T> builderWithTicket(String name, Function<Ticket, CompletableFuture<T>> fetch) {
        return new Builder<>(name, fetch);
    }

    public State<T> state() {
        return state;
    }

    public T value() {
        return state.value();
    }

    public boolean hasValue() {
        return state.hasValue();
    }

    public boolean isLoading() {
        return state.loading();
    }

    public boolean isDue() {
        ClientThread.check(owner);
        Fetch current = running;
        if (current != null) {
            long now = clockMs.getAsLong();
            long from = intervalFromFinish ? now : intervalFromMs;
            return deadlineMs > 0 && now - current.startedAtMs >= deadlineMs && (stale || now - from >= retryAfterMs);
        }
        return !attempted || stale || clockMs.getAsLong() - intervalFromMs >= (lastFailed ? retryAfterMs : refreshEveryMs);
    }

    /**
     * Fetches unless a fetch is running or the last one started too recently: within the
     * refresh interval after a success, the retry interval after a failure. The first
     * request, and the first after {@link #reset()} or {@link #markStale()}, always
     * fetches. A fetch that has run past the deadline fails first. Returns whether a
     * fetch started.
     */
    public boolean request() {
        ClientThread.check(owner);
        long now = clockMs.getAsLong();
        Fetch current = running;
        if (current != null) {
            if (deadlineMs <= 0 || now - current.startedAtMs < deadlineMs) {
                return false;
            }
            finish(current, null, new TimeoutException(name + " took longer than " + deadlineMs + " ms"));
        }
        if (attempted && !stale && now - intervalFromMs < (lastFailed ? retryAfterMs : refreshEveryMs)) {
            return false;
        }
        start(now);
        return true;
    }

    public boolean force() {
        ClientThread.check(owner);
        boolean wasStale = stale;
        stale = true;
        if (request()) {
            return true;
        }
        stale = wasStale;
        return false;
    }

    public void markStale() {
        ClientThread.check(owner);
        stale = true;
    }

    public void cancel() {
        ClientThread.check(owner);
        if (running == null) {
            return;
        }
        running = null;
        State<T> current = state;
        state = new State<>(current.value(), current.hasValue(), current.version(), false, current.failure());
        settle();
    }

    public void reset() {
        ClientThread.check(owner);
        running = null;
        attempted = false;
        lastFailed = false;
        stale = false;
        State<T> current = state;
        state = new State<>(emptyValue, false, current.hasValue() ? current.version() + 1 : current.version(), false, null);
        settle();
    }

    public boolean seed(T value) {
        ClientThread.check(owner);
        Objects.requireNonNull(value, "value");
        State<T> current = state;
        if (current.hasValue()) {
            return false;
        }
        state = new State<>(value, true, current.version() + 1, current.loading(), current.failure());
        return true;
    }

    /**
     * Changes the value now, for a change the server confirmed outside a fetch: a profile
     * it pushed, one the player saved. A fetch running now may have been answered before
     * the change, so the change is made again to whatever that fetch brings back, and a
     * slower, older answer can't undo it. With no value yet, it changes the empty value,
     * which then counts as one.
     */
    public void mutate(UnaryOperator<T> change) {
        ClientThread.check(owner);
        Objects.requireNonNull(change, "change");
        State<T> current = state;
        T changed = Objects.requireNonNull(change.apply(current.value()), "the change returned no value");
        state = new State<>(changed, true, current.version() + 1, current.loading(), current.failure());
        Fetch fetch = running;
        if (fetch != null) {
            fetch.changesSince.add(change);
        }
    }

    public CompletableFuture<State<T>> settled() {
        ClientThread.check(owner);
        if (running == null) {
            return CompletableFuture.completedFuture(state);
        }
        if (settled == null) {
            settled = new CompletableFuture<>();
        }
        return settled;
    }

    private void start(long now) {
        attempted = true;
        stale = false;
        intervalFromMs = now;
        Fetch started = new Fetch(now);
        running = started;
        State<T> current = state;
        state = new State<>(current.value(), current.hasValue(), current.version(), true, current.failure());
        CompletableFuture<T> future;
        try {
            future = Objects.requireNonNull(fetch.apply(started), "the fetch returned no future");
        } catch (RuntimeException failure) {
            finish(started, null, failure);
            return;
        }
        future.whenComplete((value, failure) -> handBack.execute(() -> finish(started, value, failure)));
    }

    private void finish(Fetch finished, T value, Throwable failure) {
        if (running != finished) {
            return;
        }
        running = null;
        if (intervalFromFinish) {
            intervalFromMs = clockMs.getAsLong();
        }
        Throwable cause = unwrap(failure);
        if (cause == null && value == null) {
            cause = new IllegalStateException(name + " fetched nothing");
        }
        if (cause == null) {
            try {
                for (UnaryOperator<T> change : finished.changesSince) {
                    value = Objects.requireNonNull(change.apply(value), "the change returned no value");
                }
            } catch (RuntimeException replayFailure) {
                cause = replayFailure;
            }
        }
        State<T> current = state;
        if (cause == null) {
            lastFailed = false;
            boolean same = keepEqualValue && current.hasValue() && current.value().equals(value);
            T kept = same ? current.value() : value;
            state = new State<>(kept, true, same ? current.version() : current.version() + 1, false, null);
            notify(whenFetched, kept);
        } else {
            lastFailed = true;
            state = clearOnFailure.test(cause) && current.hasValue()
                    ? new State<>(emptyValue, false, current.version() + 1, false, cause)
                    : new State<>(current.value(), current.hasValue(), current.version(), false, cause);
            notify(whenFailed, cause);
        }
        settle();
    }

    private void settle() {
        CompletableFuture<State<T>> waiting = settled;
        settled = null;
        if (waiting != null) {
            waiting.complete(state);
        }
    }

    private <V> void notify(Consumer<V> listener, V value) {
        try {
            listener.accept(value);
        } catch (RuntimeException failure) {
            SeqClient.LOGGER.warn("[{}] A listener failed", name, failure);
        }
    }

    private static Throwable unwrap(Throwable failure) {
        Throwable cause = failure;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    private final class Fetch implements Ticket {
        private final long startedAtMs;
        private final List<UnaryOperator<T>> changesSince = new ArrayList<>();

        private Fetch(long startedAtMs) {
            this.startedAtMs = startedAtMs;
        }

        @Override
        public boolean current() {
            return running == this;
        }
    }

    public static final class Builder<T> {
        private final String name;
        private final Function<Ticket, CompletableFuture<T>> fetch;
        private LongSupplier clockMs = Clocks::monotonicMillis;
        private Executor handBack = ClientThread.executor();
        private long refreshEveryMs = Long.MAX_VALUE;
        private long retryAfterMs = -1;
        private long deadlineMs;
        private Predicate<Throwable> clearOnFailure = failure -> false;
        private boolean keepEqualValue;
        private boolean intervalFromFinish;
        private T emptyValue;
        private Consumer<T> whenFetched = value -> {};
        private Consumer<Throwable> whenFailed = failure -> {};

        private Builder(String name, Function<Ticket, CompletableFuture<T>> fetch) {
            this.name = Objects.requireNonNull(name, "name");
            this.fetch = Objects.requireNonNull(fetch, "fetch");
        }

        public Builder<T> clock(LongSupplier clockMs) {
            this.clockMs = Objects.requireNonNull(clockMs, "clockMs");
            return this;
        }

        public Builder<T> handBack(Executor handBack) {
            this.handBack = Objects.requireNonNull(handBack, "handBack");
            return this;
        }

        public Builder<T> refreshEveryMs(long refreshEveryMs) {
            this.refreshEveryMs = refreshEveryMs;
            return this;
        }

        public Builder<T> retryAfterMs(long retryAfterMs) {
            this.retryAfterMs = retryAfterMs;
            return this;
        }

        /**
         * How long a fetch may run before the next request fails it with a
         * {@link TimeoutException} and drops its result. No limit, by default.
         */
        public Builder<T> deadlineMs(long deadlineMs) {
            this.deadlineMs = deadlineMs;
            return this;
        }

        public Builder<T> clearOnFailure() {
            return clearOnFailure(failure -> true);
        }

        public Builder<T> clearOnFailure(Predicate<Throwable> when) {
            this.clearOnFailure = Objects.requireNonNull(when, "when");
            return this;
        }

        public Builder<T> keepEqualValue() {
            this.keepEqualValue = true;
            return this;
        }

        public Builder<T> intervalFromFinish() {
            this.intervalFromFinish = true;
            return this;
        }

        public Builder<T> emptyValue(T emptyValue) {
            this.emptyValue = emptyValue;
            return this;
        }

        public Builder<T> whenFetched(Consumer<T> whenFetched) {
            this.whenFetched = Objects.requireNonNull(whenFetched, "whenFetched");
            return this;
        }

        public Builder<T> whenFailed(Consumer<Throwable> whenFailed) {
            this.whenFailed = Objects.requireNonNull(whenFailed, "whenFailed");
            return this;
        }

        public Refreshable<T> build() {
            return new Refreshable<>(this);
        }
    }
}
