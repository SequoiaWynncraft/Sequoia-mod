package com.seqwawa.seq.managers;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.GoalMilestone;
import com.seqwawa.seq.ui.unlock.EventCard;
import com.seqwawa.seq.ui.unlock.EventCard.Look;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;

public final class GuildEventNotices {

    static final Duration LAST_DAY = Duration.ofHours(24);
    static final Duration JUST_STARTED = Duration.ofHours(1);

    public enum Kind {
        STARTED,
        LAST_DAY,
        ENDED
    }

    public interface Seen {
        boolean seen(Kind kind, String slug);

        void mark(Kind kind, String slug);
    }

    private GuildEventNotices() {}

    static List<Notice> between(GuildEvents before, GuildEvents after, Instant now, Seen seen,
            Predicate<String> uncelebrated) {
        List<Notice> notices = new ArrayList<>();
        for (Event event : after.events()) {
            Event earlier = before == null ? null : before.event(event.slug());
            if (!event.live(now)) continue;
            Duration left = event.left(now);
            boolean lastDay = left != null && left.compareTo(LAST_DAY) <= 0;
            boolean newlySeen = !seen.seen(Kind.STARTED, event.slug());
            if (newlySeen) seen.mark(Kind.STARTED, event.slug());
            if (lastDay && !seen.seen(Kind.LAST_DAY, event.slug())) {
                seen.mark(Kind.LAST_DAY, event.slug());
                notices.add(line(event, " ends in " + EventCard.span(left) + "."));
            } else if (newlySeen) {
                boolean started = earlier != null && GuildEvents.UPCOMING.equals(earlier.status())
                        || event.startsAt() != null && Duration.between(event.startsAt(), now).compareTo(JUST_STARTED) < 0;
                notices.add(line(event, (started ? " has started." : " is live.")
                        + (left == null ? "" : " Ends in " + EventCard.span(left) + ".")));
            }
            if (earlier != null && earlier.goal() != null && event.goal() != null) {
                for (GoalMilestone mark : earlier.goal().crossed(event.goal())) {
                    if (!uncelebrated.test(event.key(mark))) continue;
                    notices.add(line(event, ": the guild reached " + count(mark.at()) + " " + event.goal().label() + "."
                            + (mark.unlock() == null || mark.unlock().isBlank() ? "" : " Unlocked: " + mark.unlock().strip())));
                }
            }
        }
        if (before == null) return notices;
        for (Event earlier : before.events()) {
            if (!GuildEvents.LIVE.equals(earlier.status()) || earlier.endsAt() == null || now.isBefore(earlier.endsAt())) {
                continue;
            }
            if (seen.seen(Kind.ENDED, earlier.slug())) continue;
            seen.mark(Kind.ENDED, earlier.slug());
            Event last = after.event(earlier.slug()) == null ? earlier : after.event(earlier.slug());
            notices.add(line(last, " has ended." + total(last.goal())));
        }
        return notices;
    }

    private static String total(Goal goal) {
        if (goal == null || goal.current() == null || goal.target() <= 0) return "";
        return " Guild total: " + count(goal.current()) + " / " + count(goal.target()) + " " + goal.label() + ".";
    }

    private static Notice line(Event event, String rest) {
        MutableComponent name = Component.literal(event.name())
                .withStyle(style -> style.withColor(TextColor.fromRgb(Look.of(event.theme()).accent().getRGB() & 0xFFFFFF)));
        return NoticeTopic.EVENTS.normal(Component.empty().append(name).append(Component.literal(rest)));
    }

    private static String count(long value) {
        return String.format(Locale.US, "%,d", value);
    }
}
