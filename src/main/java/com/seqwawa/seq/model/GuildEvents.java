package com.seqwawa.seq.model;

import com.google.gson.annotations.SerializedName;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public record GuildEvents(List<Event> events) {

    public static final GuildEvents EMPTY = new GuildEvents(List.of());
    public static final String LIVE = "live";
    public static final String UPCOMING = "upcoming";
    public static final String RAIDS = "raids";

    public GuildEvents {
        events = events == null
                ? List.of()
                : events.stream().filter(event -> event != null && event.slug() != null && event.name() != null).toList();
    }

    public Event event(String slug) {
        for (Event event : events) {
            if (event.slug().equals(slug)) return event;
        }
        return null;
    }

    public GuildEvents with(Event changed) {
        return new GuildEvents(events.stream().map(event -> event.slug().equals(changed.slug()) ? changed : event).toList());
    }

    public record Event(
            String slug,
            String name,
            String tagline,
            String url,
            String status,
            Instant startsAt,
            Instant endsAt,
            Theme theme,
            String iconUrl,
            String unit,
            String raid,
            Goal goal,
            You you,
            List<Standing> top) {

        public Event {
            unit = unit == null || unit.isBlank() ? RAIDS : unit;
            raid = raid == null || raid.isBlank() ? null : raid;
            top = top == null ? List.of() : top.stream().filter(Objects::nonNull).toList();
        }

        public boolean live(Instant now) {
            boolean open = LIVE.equals(status) || UPCOMING.equals(status) && startsAt != null && !now.isBefore(startsAt);
            return open && (endsAt == null || now.isBefore(endsAt));
        }

        public boolean upcoming(Instant now) {
            return UPCOMING.equals(status) && (startsAt == null || now.isBefore(startsAt));
        }

        public boolean countsRaid(String raidName, Instant now) {
            if (!live(now) || !RAIDS.equals(unit) || raidName == null) return false;
            return raid == null || raidKey(raid).equals(raidKey(raidName));
        }

        public Duration left(Instant now) {
            return endsAt == null ? null : Duration.between(now, endsAt);
        }

        public Event plusOne(String username) {
            return plus(1, username);
        }

        public Event plus(long raids, String username) {
            if (raids <= 0) return this;
            Goal bumpedGoal = goal == null || goal.current() == null ? goal : goal.withCurrent(goal.current() + raids);
            You bumpedYou = you == null ? null : you.withCount(you.count() + raids);
            List<Standing> standings = new ArrayList<>(top.size());
            for (Standing row : top) {
                standings.add(username != null && username.equalsIgnoreCase(row.username())
                        ? new Standing(row.username(), row.uuid(), bumpedYou == null ? row.count() + raids : bumpedYou.count())
                        : row);
            }
            standings.sort(Comparator.comparingLong(Standing::count).reversed());
            for (int place = 0; bumpedYou != null && username != null && place < standings.size(); place++) {
                if (username.equalsIgnoreCase(standings.get(place).username())) bumpedYou = bumpedYou.withRank(place + 1);
            }
            return new Event(slug, name, tagline, url, status, startsAt, endsAt, theme, iconUrl, unit, raid, bumpedGoal,
                    bumpedYou, standings);
        }

        public Event counting(Long yours, Long guild) {
            You counted = you == null || yours == null ? you : you.withCount(yours);
            Goal reached = goal == null || guild == null ? goal : goal.withCurrent(guild);
            return new Event(slug, name, tagline, url, status, startsAt, endsAt, theme, iconUrl, unit, raid, reached, counted,
                    top);
        }

        public Event fromZero() {
            if (!UPCOMING.equals(status) || goal == null || goal.current() != null) return this;
            return new Event(slug, name, tagline, url, status, startsAt, endsAt, theme, iconUrl, unit, raid,
                    goal.withCurrent(0), you, top);
        }

        public Long yourCountOnSite() {
            if (you != null) return you.count();
            return UPCOMING.equals(status) ? Long.valueOf(0) : null;
        }

        public Long guildCountOnSite() {
            return goal == null ? null : goal.current();
        }

        public String key(Milestone mark) {
            return (slug + ":you:" + (mark.id() == null ? Long.toString(mark.at()) : mark.id())).replace(',', '_');
        }

        public String key(GoalMilestone mark) {
            return (slug + ":goal:" + mark.at()).replace(',', '_');
        }
    }

    public static String raidKey(String name) {
        String key = name.strip().toLowerCase(Locale.ROOT);
        return key.startsWith("the ") ? key.substring(4) : key;
    }

    public record Theme(List<String> sky, String accent, String accentSecondary, String star) {}

    public record Goal(String label, Long current, long target, List<GoalMilestone> milestones) {

        public Goal {
            label = label == null ? "" : label;
            milestones = milestones == null
                    ? List.of()
                    : milestones.stream().filter(Objects::nonNull).sorted(Comparator.comparingLong(GoalMilestone::at)).toList();
        }

        Goal withCurrent(long count) {
            return new Goal(label, count, target, milestones);
        }

        public List<GoalMilestone> crossed(Goal later) {
            if (current == null || later == null || later.current() == null) return List.of();
            return later.milestones().stream().filter(mark -> current < mark.at() && mark.at() <= later.current()).toList();
        }
    }

    public record GoalMilestone(long at, String unlock, String label) {}

    public record You(@SerializedName("count") Long counted, Integer rank, List<Milestone> milestones) {

        public You {
            milestones = milestones == null
                    ? List.of()
                    : milestones.stream().filter(Objects::nonNull).sorted(Comparator.comparingLong(Milestone::at)).toList();
        }

        public long count() {
            return counted == null ? 0 : counted;
        }

        You withCount(long raised) {
            return new You(raised, rank,
                    milestones.stream().map(mark -> mark.reached() || mark.at() > raised ? mark : mark.asReached()).toList());
        }

        You withRank(int place) {
            return new You(counted, place, milestones);
        }

        public Milestone next() {
            for (Milestone mark : milestones) {
                if (mark.at() > count()) return mark;
            }
            return null;
        }

        public long reachedBefore() {
            long before = 0;
            for (Milestone mark : milestones) {
                if (mark.at() <= count()) before = mark.at();
            }
            return before;
        }

        public List<Milestone> crossed(You later) {
            if (later == null) return List.of();
            return later.milestones().stream().filter(mark -> count() < mark.at() && mark.at() <= later.count()).toList();
        }
    }

    public record Milestone(String id, long at, String unlock, Long leaf, boolean reached) {

        Milestone asReached() {
            return new Milestone(id, at, unlock, leaf, true);
        }

        public long leafOrZero() {
            return leaf == null ? 0 : Math.max(0, leaf);
        }
    }

    public record Standing(String username, String uuid, long count) {}
}
