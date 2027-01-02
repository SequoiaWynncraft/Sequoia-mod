package com.seqwawa.seq.command;

import com.seqwawa.seq.model.AllyRaidReport;
import com.seqwawa.seq.model.AllyRaidReport.GuildActivity;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

final class AllyRaidFormatter {
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private AllyRaidFormatter() {}

    static List<Component> lines(AllyRaidReport report, BiFunction<String, String, Integer> guildColor) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("Ally raid coverage").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(" • Cutoff ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(report.cutoffMinutes() + "m").withStyle(ChatFormatting.WHITE)));

        addSection(lines, "Permanent allies / do not remove", ChatFormatting.LIGHT_PURPLE,
                report.protectedAllies(), guildColor);
        addSection(lines, "Raided recently", ChatFormatting.GREEN, report.recent(), guildColor);
        addSection(lines, "Safe to unally review", ChatFormatting.GOLD, report.safeToReview(), guildColor);
        addSection(lines, "Not assessed", ChatFormatting.GRAY, report.unavailable(), guildColor);

        if (lines.size() == 1) {
            lines.add(Component.literal("No current allies to report.").withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.literal("Mod reports only. ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("Review before changing alliances.").withStyle(ChatFormatting.YELLOW)));
        }
        return lines;
    }

    private static void addSection(List<Component> lines, String title, ChatFormatting color,
            List<GuildActivity> activities, BiFunction<String, String, Integer> guildColor) {
        if (activities.isEmpty()) return;

        lines.add(Component.literal(title + " (" + activities.size() + ")").withStyle(color, ChatFormatting.BOLD));
        for (GuildActivity activity : activities) {
            String name = activity.guildName();
            String prefix = activity.guildPrefix();
            boolean hasPrefix = prefix != null && !prefix.isBlank();
            Integer rgb = hasPrefix ? guildColor.apply(name, prefix) : null;
            String label = hasPrefix ? name + " [" + prefix + "]" : name;
            lines.add(Component.literal("• ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(label).withColor(rgb == null ? 0xFFFFFF : rgb))
                    .append(Component.literal(": " + details(activity)).withStyle(ChatFormatting.GRAY)));
        }
    }

    private static String details(GuildActivity activity) {
        if (!activity.rosterAvailable()) return "roster unavailable";
        if (activity.lastRaidedAt() == null) return "no shared raid observed within cutoff";
        String runs = activity.raidCount() == 1 ? "1 observed run" : activity.raidCount() + " observed runs";
        return formatAllyRaidTime(activity.lastRaidedAt()) + " • " + runs;
    }

    private static String formatAllyRaidTime(Instant lastRaidedAt) {
        long minutes = Duration.between(lastRaidedAt, Instant.now()).toMinutes();
        String relative = minutes < 1 ? "just now"
                : minutes < 60 ? minutes + "m ago"
                : minutes < 1_440 ? minutes / 60 + "h " + minutes % 60 + "m ago"
                : minutes / 1_440 + "d ago";
        return relative + " (" + TIME_FORMAT.format(lastRaidedAt) + ")";
    }
}
