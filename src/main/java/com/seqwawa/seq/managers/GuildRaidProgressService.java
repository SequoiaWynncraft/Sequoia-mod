package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.Refreshable;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.model.GuildRaidProgress;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.session.SessionManager;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class GuildRaidProgressService {

    public enum State {
        LOADING,
        READY,
        UNAVAILABLE
    }

    static final long REFRESH_INTERVAL_MS = Duration.ofMinutes(5).toMillis();

    static final long RAID_SETTLE_DELAY_MS = Duration.ofSeconds(6).toMillis();

    private final BooleanSupplier connected;
    private final TickQueue ticks;
    private final BiConsumer<List<String>, BooleanSupplier> announcer;
    private final Refreshable<GuildRaidProgress> progress;

    private long session;
    private boolean wasConnected;
    private boolean offline;
    private TickQueue.Timer pendingRaidRefresh;
    private GuildRaidProgress lastLogged = GuildRaidProgress.EMPTY;

    GuildRaidProgressService(
            Supplier<CompletableFuture<GuildRaidProgress>> fetcher,
            LongSupplier clock,
            BooleanSupplier connected,
            TickQueue ticks,
            BiConsumer<List<String>, BooleanSupplier> announcer) {
        this.connected = connected;
        this.ticks = ticks;
        this.announcer = announcer;
        this.wasConnected = connected.getAsBoolean();
        this.progress = Refreshable.builder("guild raid progress", fetcher)
                .clock(clock)
                .handBack(ticks)
                .refreshEveryMs(REFRESH_INTERVAL_MS)
                .emptyValue(GuildRaidProgress.EMPTY)
                .whenFetched(this::fetched)
                .whenFailed(failure -> SeqClient.LOGGER.warn("[Achievements] Could not read guild raid progress", failure))
                .build();
    }

    public static GuildRaidProgressService getInstance() {
        return SessionManager.getInstance().current().raidProgress();
    }

    public static GuildRaidProgressService create(ApiClient api) {
        return new GuildRaidProgressService(
                () -> api.getGuildRaidProgress(ChatManager.canAnnounceAchievements()),
                Clocks::monotonicMillis,
                ConnectionManager::isConnected,
                ClientThread.queue(),
                ChatManager::announceAchievements);
    }

    public GuildRaidProgress progress() {
        return progress.value();
    }

    public State state() {
        Refreshable.State<GuildRaidProgress> current = progress.state();
        if (current.hasValue()) return State.READY;
        if (current.loading()) return State.LOADING;
        return current.failure() != null || offline ? State.UNAVAILABLE : State.LOADING;
    }

    public void reset() {
        session++;
        cancelRaidRefresh();
        progress.reset();
    }

    public void tick() {
        tick(true);
    }

    public void tick(boolean allowRefresh) {
        boolean online = connected.getAsBoolean();
        if (online && !wasConnected) {
            reset();
        } else if (!online && wasConnected) {
            session++;
            cancelRaidRefresh();
            progress.cancel();
        }
        wasConnected = online;
        offline = !online || !allowRefresh;
        if (!offline) {
            progress.request();
        }
    }

    public void onLocalRaidCompleted() {
        cancelRaidRefresh();
        pendingRaidRefresh = ticks.after(RAID_SETTLE_DELAY_MS, () -> {
            pendingRaidRefresh = null;
            if (!connected.getAsBoolean()) {
                return;
            }
            progress.markStale();
            if (!offline) {
                progress.request();
            }
        });
    }

    public boolean requestRefresh() {
        return progress.request();
    }

    private void cancelRaidRefresh() {
        if (pendingRaidRefresh != null) {
            pendingRaidRefresh.cancel();
            pendingRaidRefresh = null;
        }
    }

    private void fetched(GuildRaidProgress fetched) {
        if (!fetched.equals(lastLogged)) {
            SeqClient.LOGGER.info("[Achievements] Guild raid progress updated, {} completions", fetched.totalCount());
            lastLogged = fetched;
        }
        if (!fetched.announcements().isEmpty()) {
            long fetchedIn = session;
            announcer.accept(fetched.announcements(), () -> fetchedIn == session && connected.getAsBoolean());
        }
    }
}
