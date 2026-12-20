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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

        boolean celebrated(String key);

        void celebrate(String key);
    }

    static final long REFRESH_INTERVAL_MS = Duration.ofMinutes(5).toMillis();
    static final long RAID_SETTLE_DELAY_MS = Duration.ofSeconds(6).toMillis();
    static final long OWN_COUNT_KEPT_MS = Duration.ofMinutes(20).toMillis();
    static final int REMEMBERED = 24;
    static final int CELEBRATED = 96;

    private final LongSupplier clock;
    private final Supplier<Instant> wallClock;
    private final BooleanSupplier connected;
    private final TickQueue ticks;
    private final Player player;
    private final Refreshable<GuildEvents> reads;
    private final Map<String, ArrayDeque<Long>> own = new HashMap<>();

    private GuildEvents shown;
    private GuildEvents site;
    private Instant nextStart;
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
        site = null;
        nextStart = null;
        reads.reset();
    }

    public void tick(boolean allowRefresh) {
        boolean online = connected.getAsBoolean();
        if (online && !wasConnected) reset();
        wasConnected = online;
        offline = !allowRefresh;
        if (nextStart != null && !wallClock.get().isBefore(nextStart)) {
            nextStart = null;
            reads.markStale();
        }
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
            Set<String> fresh = new HashSet<>();
            for (Event event : before.events()) {
                if (!event.countsRaid(raidName, now)) continue;
                Event counted = event.plusOne(player.username());
                own.computeIfAbsent(event.slug(), slug -> new ArrayDeque<>()).addLast(clock.getAsLong() + OWN_COUNT_KEPT_MS);
                after = after.with(counted);
                uncelebrated(event, counted, fresh);
                if (player.popups()) EventCard.popups(event, counted, now, fresh::contains).forEach(player::show);
            }
            shown = after;
            announce(before, after, now, fresh);
        }
        cancelRaidRefresh();
        pendingRaidRefresh = ticks.after(RAID_SETTLE_DELAY_MS, () -> {
            pendingRaidRefresh = null;
            refreshNow();
        });
    }

    private void fetched(GuildEvents server) {
        Instant now = wallClock.get();
        long nowMs = clock.getAsLong();
        List<Event> events = new ArrayList<>(server.events().size());
        nextStart = null;
        for (Event event : server.events()) {
            events.add(event.plus(unconfirmed(event, nowMs), player.username()));
            if (event.upcoming(now) && event.startsAt() != null && (nextStart == null || event.startsAt().isBefore(nextStart))) {
                nextStart = event.startsAt();
            }
        }
        site = server;
        GuildEvents before = shown;
        GuildEvents after = new GuildEvents(events);
        shown = after;
        Set<String> fresh = new HashSet<>();
        if (before != null) {
            for (Event event : after.events()) {
                Event earlier = before.event(event.slug());
                if (earlier == null) continue;
                uncelebrated(earlier, event, fresh);
                if (player.popups() && event.live(now)) {
                    EventCard.ceremonies(earlier, event, fresh::contains).forEach(player::show);
                }
            }
        }
        announce(before, after, now, fresh);
    }

    private int unconfirmed(Event event, long nowMs) {
        ArrayDeque<Long> mine = own.get(event.slug());
        if (mine == null) return 0;
        while (!mine.isEmpty() && mine.peekFirst() <= nowMs) mine.removeFirst();
        Event last = site == null ? null : site.event(event.slug());
        for (long counted = last == null ? 0 : event.countedSince(last); counted > 0 && !mine.isEmpty(); counted--) {
            mine.removeFirst();
        }
        if (mine.isEmpty()) own.remove(event.slug());
        return mine.size();
    }

    private void uncelebrated(Event earlier, Event event, Set<String> fresh) {
        List<String> crossed = new ArrayList<>();
        if (earlier.you() != null && event.you() != null) {
            earlier.you().crossed(event.you()).forEach(mark -> crossed.add(event.key(mark)));
        }
        if (earlier.goal() != null && event.goal() != null) {
            earlier.goal().crossed(event.goal()).forEach(mark -> crossed.add(event.key(mark)));
        }
        for (String key : crossed) {
            if (player.celebrated(key)) continue;
            player.celebrate(key);
            fresh.add(key);
        }
    }

    private void announce(GuildEvents before, GuildEvents after, Instant now, Set<String> fresh) {
        List<Notice> notices = GuildEventNotices.between(before, after, now, player, fresh::contains);
        if (player.notices()) notices.forEach(player::tell);
    }

    private void cancelRaidRefresh() {
        if (pendingRaidRefresh != null) {
            pendingRaidRefresh.cancel();
            pendingRaidRefresh = null;
        }
    }

    static String remember(String remembered, String slug) {
        return remember(remembered, slug, REMEMBERED);
    }

    static String remember(String remembered, String slug, int kept) {
        List<String> slugs = new ArrayList<>(Arrays.stream(remembered.split(",")).filter(each -> !each.isBlank()).toList());
        slugs.remove(slug);
        slugs.add(slug);
        return String.join(",", slugs.subList(Math.max(0, slugs.size() - kept), slugs.size()));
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

        @Override
        public boolean celebrated(String key) {
            Setting.StringSetting setting = SeqClient.eventsCelebratedSetting;
            return setting != null && remembers(setting.getValue(), key);
        }

        @Override
        public void celebrate(String key) {
            Setting.StringSetting setting = SeqClient.eventsCelebratedSetting;
            if (setting == null) return;
            setting.setValue(remember(setting.getValue(), key, CELEBRATED));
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
