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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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

        String account();

        boolean popups();

        boolean notices();

        void show(UnlockPopup popup);

        void tell(Notice notice);

        boolean celebrated(String key);

        void celebrate(String key);
    }

    static final long REFRESH_INTERVAL_MS = Duration.ofMinutes(5).toMillis();
    static final long RAID_SETTLE_DELAY_MS = Duration.ofSeconds(6).toMillis();
    static final long OWN_COUNT_KEPT_MS = OwnRaids.SHOWN_MS;
    static final int REMEMBERED = 24;
    static final int CELEBRATED = 96;

    private final LongSupplier clock;
    private final Supplier<Instant> wallClock;
    private final BooleanSupplier connected;
    private final TickQueue ticks;
    private final Player player;
    private final Refreshable<GuildEvents> reads;
    private final Map<String, Own> own = new HashMap<>();
    private final Map<String, Known> known = new HashMap<>();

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

    private record Known(Long yours, Long guild) {}

    private record Own(Long yourCount, Long guildCount, List<Long> holds) {

        long countedSince(Event event) {
            Long yours = event.yourCountOnSite();
            if (yours != null && yourCount != null) return yours - yourCount;
            Long guild = event.guildCountOnSite();
            return yours == null && guild != null && guildCount != null ? guild - guildCount : 0;
        }

        Own at(Event event, List<Long> left) {
            Long yours = event.yourCountOnSite();
            Long guild = event.guildCountOnSite();
            return new Own(yours == null ? yourCount : yours, guild == null ? guildCount : guild, left);
        }
    }

    public GuildEvents events() {
        return site == null ? GuildEvents.EMPTY : shown(clock.getAsLong());
    }

    private GuildEvents shown(long nowMs) {
        List<Event> events = new ArrayList<>(site.events().size());
        for (Event event : site.events()) {
            Own mine = own.get(event.slug());
            if (mine == null) {
                events.add(event);
                continue;
            }
            Long yours = event.yourCountOnSite();
            OwnRaids.Shown shown = OwnRaids.shown(yours == null ? 0 : yours, mine.countedSince(event), mine.holds(), nowMs);
            if (shown.holds().isEmpty()) {
                own.remove(event.slug());
            } else {
                own.put(event.slug(), mine.at(event, shown.holds()));
            }
            events.add(event.plus(shown.held(), player.username()));
        }
        return new GuildEvents(events);
    }

    public State state() {
        if (site != null) return State.READY;
        Refreshable.State<GuildEvents> current = reads.state();
        if (current.loading()) return State.LOADING;
        return current.failure() != null || offline ? State.UNAVAILABLE : State.LOADING;
    }

    public void reset() {
        cancelRaidRefresh();
        own.clear();
        known.clear();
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
        long nowMs = clock.getAsLong();
        if (site != null) {
            GuildEvents before = shown(nowMs);
            Set<String> counted = new HashSet<>();
            for (Event event : site.events()) {
                if (!event.countsRaid(raidName, now)) continue;
                counted.add(event.slug());
                Own mine = own.get(event.slug());
                List<Long> holds = new ArrayList<>(mine == null ? List.of() : mine.holds());
                holds.add(nowMs);
                own.put(event.slug(), (mine == null ? new Own(null, null, List.of()) : mine).at(event, holds));
            }
            GuildEvents after = shown(nowMs);
            GuildEvents onSite = lastCounted(site);
            GuildEvents withThisRaid = onSite;
            Set<String> fresh = new HashSet<>();
            for (Event counts : onSite.events()) {
                if (!counted.contains(counts.slug())) continue;
                Event plusThisRaid = counts.plusOne(player.username());
                withThisRaid = withThisRaid.with(plusThisRaid);
                uncelebrated(counts, plusThisRaid, fresh);
                if (!player.popups()) continue;
                EventCard.popups(before.event(counts.slug()), after.event(counts.slug()), now,
                        EventCard.ceremonies(counts, plusThisRaid, fresh::contains)).forEach(player::show);
            }
            announce(onSite, withThisRaid, now, fresh);
        }
        cancelRaidRefresh();
        pendingRaidRefresh = ticks.after(RAID_SETTLE_DELAY_MS, () -> {
            pendingRaidRefresh = null;
            refreshNow();
        });
    }

    private void fetched(GuildEvents server) {
        Instant now = wallClock.get();
        nextStart = null;
        for (Event event : server.events()) {
            if (event.upcoming(now) && event.startsAt() != null && (nextStart == null || event.startsAt().isBefore(nextStart))) {
                nextStart = event.startsAt();
            }
        }
        GuildEvents before = site == null ? null : lastCounted(site);
        GuildEvents after = new GuildEvents(server.events().stream().map(Event::fromZero).toList());
        site = after;
        shown(clock.getAsLong());
        Set<String> fresh = new HashSet<>();
        for (Event event : after.events()) {
            Known last = known.get(event.slug());
            if (last != null) {
                Event earlier = event.counting(last.yours(), last.guild());
                uncelebrated(earlier, event, fresh);
                if (player.popups() && event.live(now)) {
                    EventCard.ceremonies(earlier, event, fresh::contains).forEach(player::show);
                }
            }
            known.put(event.slug(), new Known(
                    event.you() != null ? Long.valueOf(event.you().count()) : last == null ? null : last.yours(),
                    event.guildCountOnSite() != null ? event.guildCountOnSite() : last == null ? null : last.guild()));
        }
        announce(before, after, now, fresh);
    }

    private GuildEvents lastCounted(GuildEvents events) {
        return new GuildEvents(events.events().stream().map(event -> {
            Known last = known.get(event.slug());
            return last == null ? event : event.counting(last.yours(), last.guild());
        }).toList());
    }

    private void uncelebrated(Event earlier, Event event, Set<String> fresh) {
        Map<String, String> crossed = new LinkedHashMap<>();
        if (earlier.you() != null && event.you() != null) {
            String account = String.valueOf(player.account()).toLowerCase(Locale.ROOT);
            earlier.you().crossed(event.you()).forEach(mark -> crossed.put(event.key(mark),
                    event.key(mark).replace(":you:", ":you:" + account + ":")));
        }
        if (earlier.goal() != null && event.goal() != null) {
            earlier.goal().crossed(event.goal()).forEach(mark -> crossed.put(event.key(mark), event.key(mark)));
        }
        crossed.forEach((key, remembered) -> {
            if (player.celebrated(remembered)) return;
            player.celebrate(remembered);
            fresh.add(key);
        });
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
        public String account() {
            UUID profile = SeqClient.currentMinecraftProfileId();
            return profile == null ? null : profile.toString();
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
