package com.seqwawa.seq.ui.unlock;

import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.GoalMilestone;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.seqwawa.seq.model.GuildEvents.You;
import com.seqwawa.seq.model.SeqRaid;
import com.seqwawa.seq.ui.unlock.UnlockPopup.Kind;
import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

public record EventCard(String name, Look look, String icon, String ends, Bar guild, Bar you, boolean leadIn,
        Reward reward) {

    static final List<String> LADDER = List.of("bronze", "silver", "gold", "platinum", "diamond", "obsidian", "mythril");

    public record Look(Color sky, Color deep, Color accent, Color accentSecondary, Color star) {

        static final Look PLAIN = new Look(new Color(30, 30, 46), new Color(17, 16, 29), new Color(203, 166, 247),
                new Color(234, 215, 255), new Color(253, 251, 255));

        public static Look of(GuildEvents.Theme theme) {
            if (theme == null) return PLAIN;
            List<String> sky = theme.sky() == null ? List.of() : theme.sky();
            Color deep = hex(sky.isEmpty() ? null : sky.getFirst(), PLAIN.deep());
            return new Look(hex(sky.size() < 2 ? null : sky.get(1), sky.isEmpty() ? PLAIN.sky() : deep), deep,
                    hex(theme.accent(), PLAIN.accent()), hex(theme.accentSecondary(), PLAIN.accentSecondary()),
                    hex(theme.star(), PLAIN.star()));
        }

        static Color hex(String value, Color fallback) {
            if (value == null || !value.matches("#[0-9a-fA-F]{6}")) return fallback;
            return new Color(Integer.parseInt(value.substring(1), 16));
        }

        public Color muted() {
            return PixelArt.mix(Color.WHITE, sky, 0.38f);
        }
    }

    public record Reward(String tier, String emblem) {}

    public record Bar(long from, long to, long start, long end, List<Long> marks, String unit, String caption, long leaf,
            boolean crossing) {

        public float ratio(long count) {
            if (end <= start) return count >= end ? 1f : 0f;
            return Math.max(0f, Math.min(1f, (float) (count - start) / (end - start)));
        }
    }

    public static EventCard of(Event before, Event after, Instant now) {
        return of(before, after, now, !ceremonies(before, after).isEmpty());
    }

    static EventCard of(Event before, Event after, Instant now, boolean leadIn) {
        Bar guild = guildBar(before.goal(), after.goal());
        Bar you = yourBar(before.you(), after.you(), after.unit());
        if (guild == null && you == null) return null;
        return new EventCard(after.name(), Look.of(after.theme()), icon(after), endsLine(after, now), guild, you, leadIn,
                you == null ? goalReward(after) : nextReward(before.you(), after));
    }

    static Reward nextReward(You before, Event after) {
        Milestone next = before.next();
        if (next == null) return null;
        List<Milestone> ladder = after.you().milestones();
        for (int rung = 0; rung < ladder.size(); rung++) {
            if (ladder.get(rung).at() == next.at()) return new Reward(tier(rung, ladder.size()), emblem(after));
        }
        return null;
    }

    static Reward goalReward(Event after) {
        boolean ends = after.goal().milestones().stream().anyMatch(mark -> mark.at() == after.goal().target());
        return ends ? new Reward("mythril", emblem(after)) : null;
    }

    public static Bar guildBar(Goal before, Goal after) {
        if (before == null || after == null || before.current() == null || after.current() == null || after.target() <= 0) {
            return null;
        }
        List<Long> marks = after.milestones().stream().map(GoalMilestone::at)
                .filter(at -> at > 0 && at <= after.target()).toList();
        return new Bar(before.current(), after.current(), 0, after.target(), marks, after.label(), null, 0,
                !before.crossed(after).isEmpty());
    }

    public static Bar yourBar(You before, You after, String unit) {
        if (before == null || after == null) return null;
        Milestone next = before.next();
        if (next == null) {
            long last = before.milestones().isEmpty() ? before.count() : before.milestones().getLast().at();
            return new Bar(before.count(), after.count(), last, last, List.of(), unit,
                    before.milestones().isEmpty() ? null : "All " + before.milestones().size() + " milestones reached", 0,
                    false);
        }
        boolean crossing = after.count() >= next.at();
        List<Long> reached = before.milestones().stream().map(Milestone::at).filter(at -> at < next.at()).toList();
        String unlock = next.unlock() == null || next.unlock().isBlank()
                ? UnlockPopup.formatCount(next.at()) + " " + unit
                : next.unlock().strip();
        return new Bar(before.count(), after.count(), 0, next.at(), reached, unit, (crossing ? "" : "Next: ") + unlock,
                next.leafOrZero(), crossing);
    }

    public static String reward(Milestone mark) {
        String unlock = mark.unlock() == null ? "" : mark.unlock().strip();
        if (mark.leafOrZero() <= 0) return unlock;
        String leaf = "+" + UnlockPopup.formatCount(mark.leafOrZero()) + " Leaf";
        return unlock.isEmpty() ? leaf : unlock + ", " + leaf;
    }

    public static String icon(Event event) {
        if (!GuildEvents.RAIDS.equals(event.unit())) return UnlockPopup.WAR_ICON;
        return UnlockPopup.raidIconByName(event.raid());
    }

    static String emblem(Event event) {
        if (!GuildEvents.RAIDS.equals(event.unit())) return UnlockPopup.WAR_ICON;
        if (event.raid() != null) {
            String lower = event.raid().toLowerCase(Locale.ROOT);
            for (SeqRaid raid : SeqRaid.values()) {
                if (lower.contains(raid.displayName().toLowerCase(Locale.ROOT))) return "unlock_emblem_" + raid.assetKey();
            }
        }
        return UnlockPopup.RAID_ICON;
    }

    public static String endsLine(Event event, Instant now) {
        Duration left = event.left(now);
        if (left == null) return "";
        return left.isNegative() || left.isZero() ? "Ended" : "Ends in " + span(left);
    }

    public static String span(Duration duration) {
        long minutes = Math.max(0, duration.toMinutes());
        long days = minutes / (24 * 60);
        long hours = minutes / 60 % 24;
        if (days > 0) return days + "d " + hours + "h";
        if (minutes >= 60) return hours + "h " + minutes % 60 + "m";
        if (minutes > 0) return minutes + "m";
        return "under a minute";
    }

    public static List<UnlockPopup> popups(Event before, Event after, Instant now) {
        return popups(before, after, now, key -> true);
    }

    public static List<UnlockPopup> popups(Event before, Event after, Instant now, Predicate<String> uncelebrated) {
        return popups(before, after, now, ceremonies(before, after, uncelebrated));
    }

    public static List<UnlockPopup> popups(Event before, Event after, Instant now, List<UnlockPopup> ceremonies) {
        List<UnlockPopup> popups = new ArrayList<>();
        EventCard card = of(before, after, now, !ceremonies.isEmpty());
        if (card != null) {
            popups.add(new UnlockPopup(Kind.CARD, null, after.name(), null, 0, 0, null, card.icon(), card));
        }
        popups.addAll(ceremonies);
        return popups;
    }

    public static List<UnlockPopup> ceremonies(Event before, Event after) {
        return ceremonies(before, after, key -> true);
    }

    public static List<UnlockPopup> ceremonies(Event before, Event after, Predicate<String> uncelebrated) {
        List<UnlockPopup> popups = new ArrayList<>();
        Look look = Look.of(after.theme());
        if (before.you() != null && after.you() != null) {
            List<Milestone> ladder = after.you().milestones();
            for (Milestone mark : before.you().crossed(after.you())) {
                if (!uncelebrated.test(after.key(mark))) continue;
                popups.add(new UnlockPopup(Kind.CEREMONY, after.name() + " · your milestone",
                        UnlockPopup.formatCount(mark.at()) + " " + after.unit(), blankToNull(mark.unlock()), mark.leafOrZero(),
                        0, tier(ladder.indexOf(mark), ladder.size()), emblem(after),
                        new EventCard(after.name(), look, icon(after), "", null, yourBar(after.you(), after.you(), after.unit()),
                                false, null)));
            }
        }
        if (before.goal() != null && after.goal() != null) {
            for (GoalMilestone mark : before.goal().crossed(after.goal())) {
                if (!uncelebrated.test(after.key(mark))) continue;
                popups.add(new UnlockPopup(Kind.CEREMONY, after.name() + " · guild goal",
                        UnlockPopup.formatCount(mark.at()) + " " + after.goal().label(), blankToNull(mark.unlock()), 0, 0,
                        mark.at() >= after.goal().target() ? "mythril" : "gold", emblem(after),
                        new EventCard(after.name(), look, icon(after), "", guildBar(after.goal(), after.goal()), null, false,
                                null)));
            }
        }
        return popups;
    }

    static String tier(int index, int count) {
        int rung = count > LADDER.size() ? Math.round((float) index * (LADDER.size() - 1) / Math.max(1, count - 1)) : index;
        return LADDER.get(Math.max(0, Math.min(LADDER.size() - 1, rung)));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
