package com.seqwawa.seq.managers;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.Refreshable;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.ui.unlock.EventCard;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class GuildEventsService {

    public enum State {
        LOADING,
        READY,
        UNAVAILABLE
    }

    public interface Player extends GuildEventNotices.Seen {
        String username();

        boolean popups();

        boolean notices();

        void show(UnlockPopup popup);

        void tell(Notice notice);
    }

    static final long REFRESH_INTERVAL_MS = Duration.ofMinutes(5).toMillis();
    static final long RAID_SETTLE_DELAY_MS = Duration.ofSeconds(6).toMillis();
    static final long OWN_COUNT_KEPT_MS = Duration.ofMinutes(10).toMillis();
    static final int REMEMBERED = 24;

    private record Kept(Event event, long untilMs) {}

    private final LongSupplier clock;
    private final Supplier<Instant> wallClock;
    private final BooleanSupplier connected;
    private final TickQueue ticks;
    private final Player player;
    private final Refreshable<GuildEvents> reads;
    private final Map<String, Kept> own = new HashMap<>();

    private GuildEvents shown;
    private boolean wasConnected;
    private boolean offline;
    private TickQueue.Timer pendingRaidRefresh;

    GuildEventsService(
            Supplier<CompletableFuture<GuildEvents>> fetcher,
            LongSupplier clock,
            Supplier<Instant> wallClock,
            BooleanSupplier connected,
            TickQueue ticks,
            Player player) {
        this.clock = clock;
        this.wallClock = wallClock;
        this.connected = connected;
        this.ticks = ticks;
        this.player = player;
        this.wasConnected = connected.getAsBoolean();
        this.reads = Refreshable.builder("guild events", fetcher)
                .clock(clock)
                .handBack(ticks)
                .refreshEveryMs(REFRESH_INTERVAL_MS)
                .retryAfterMs(Duration.ofMinutes(1).toMillis())
                .emptyValue(GuildEvents.EMPTY)
                .whenFetched(this::fetched)
                .whenFailed(failure -> SeqClient.LOGGER.warn("[Events] Could not read guild events: {}", failure.toString()))
                .build();
    }

    public static GuildEventsService getInstance() {
        return SessionManager.getInstance().current().guildEvents();
    }

    public static GuildEventsService create(Supplier<CompletableFuture<GuildEvents>> fetcher, Consumer<UnlockPopup> show) {
        return new GuildEventsService(fetcher, Clocks::monotonicMillis, Instant::now, ConnectionManager::isConnected,
                ClientThread.queue(), new SettingsPlayer(show));
    }

    public GuildEvents events() {
        return shown == null ? GuildEvents.EMPTY : shown;
    }

    public State state() {
        if (shown != null) return State.READY;
        Refreshable.State<GuildEvents> current = reads.state();
        if (current.loading()) return State.LOADING;
        return current.failure() != null || offline ? State.UNAVAILABLE : State.LOADING;
    }

    public void reset() {
        cancelRaidRefresh();
        own.clear();
        shown = null;
        reads.reset();
    }

    public void tick(boolean allowRefresh) {
        boolean online = connected.getAsBoolean();
        if (online && !wasConnected) {
            reset();
        } else if (!online && wasConnected) {
            cancelRaidRefresh();
            reads.cancel();
        }
        wasConnected = online;
        offline = !online || !allowRefresh;
        if (!offline) reads.request();
    }

    public void refreshNow() {
        reads.markStale();
        if (!offline) reads.request();
    }

    public void onLocalRaidCompleted(String raidName) {
        Instant now = wallClock.get();
        if (shown != null) {
            GuildEvents before = shown;
            GuildEvents after = before;
            for (Event event : before.events()) {
                if (!event.countsRaid(raidName, now)) continue;
                Event counted = event.plusOne(player.username());
                own.put(event.slug(), new Kept(counted, clock.getAsLong() + OWN_COUNT_KEPT_MS));
                after = after.with(counted);
                if (player.popups()) EventCard.popups(event, counted, now).forEach(player::show);
            }
            shown = after;
            announce(before, after, now);
        }
        cancelRaidRefresh();
        pendingRaidRefresh = ticks.after(RAID_SETTLE_DELAY_MS, () -> {
            pendingRaidRefresh = null;
            if (connected.getAsBoolean()) refreshNow();
        });
    }

    private void fetched(GuildEvents server) {
        Instant now = wallClock.get();
        long nowMs = clock.getAsLong();
        own.values().removeIf(kept -> kept.untilMs() <= nowMs);
        List<Event> events = new ArrayList<>(server.events().size());
        for (Event event : server.events()) {
            Kept kept = own.get(event.slug());
            events.add(kept == null ? event : event.atLeast(kept.event()));
        }
        GuildEvents before = shown;
        GuildEvents after = new GuildEvents(events);
        shown = after;
        if (before != null && player.popups()) {
            for (Event event : after.events()) {
                Event earlier = before.event(event.slug());
                if (earlier != null && event.live(now)) EventCard.ceremonies(earlier, event).forEach(player::show);
            }
        }
        announce(before, after, now);
    }

    private void announce(GuildEvents before, GuildEvents after, Instant now) {
        List<Notice> notices = GuildEventNotices.between(before, after, now, player);
        if (player.notices()) notices.forEach(player::tell);
    }

    private void cancelRaidRefresh() {
        if (pendingRaidRefresh != null) {
            pendingRaidRefresh.cancel();
            pendingRaidRefresh = null;
        }
    }

    static String remember(String remembered, String slug) {
        List<String> slugs = new ArrayList<>(Arrays.stream(remembered.split(",")).filter(each -> !each.isBlank()).toList());
        slugs.remove(slug);
        slugs.add(slug);
        return String.join(",", slugs.subList(Math.max(0, slugs.size() - REMEMBERED), slugs.size()));
    }

    static boolean remembers(String remembered, String slug) {
        return Arrays.asList(remembered.split(",")).contains(slug);
    }

    private record SettingsPlayer(Consumer<UnlockPopup> popupSink) implements Player {

        @Override
        public String username() {
            return SeqClient.mc == null || SeqClient.mc.getUser() == null ? null : SeqClient.mc.getUser().getName();
        }

        @Override
        public boolean popups() {
            return SeqClient.eventPopupsSetting == null || SeqClient.eventPopupsSetting.getValue();
        }

        @Override
        public boolean notices() {
            return SeqClient.eventNoticesSetting == null || SeqClient.eventNoticesSetting.getValue();
        }

        @Override
        public void show(UnlockPopup popup) {
            popupSink.accept(popup);
        }

        @Override
        public void tell(Notice notice) {
            NoticeLines.show(notice);
        }

        @Override
        public boolean seen(GuildEventNotices.Kind kind, String slug) {
            Setting.StringSetting setting = setting(kind);
            return setting != null && remembers(setting.getValue(), slug);
        }

        @Override
        public void mark(GuildEventNotices.Kind kind, String slug) {
            Setting.StringSetting setting = setting(kind);
            if (setting == null) return;
            setting.setValue(remember(setting.getValue(), slug));
            SeqClient.configManager.save();
        }

        private static Setting.StringSetting setting(GuildEventNotices.Kind kind) {
            return switch (kind) {
                case STARTED -> SeqClient.eventsSeenStartedSetting;
                case LAST_DAY -> SeqClient.eventsSeenLastDaySetting;
                case ENDED -> SeqClient.eventsSeenEndedSetting;
            };
        }
    }
}
