package com.seqwawa.seq.command;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.model.AllyRaidReport;
import com.seqwawa.seq.model.AllyRaidReport.GuildActivity;
import com.seqwawa.seq.model.KnownGuildMember;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

final class AllyRaidFormatter {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final AllyRaidReport report;
    private final BiFunction<String, String, Integer> guildColor;
    private final List<Component> rows = new ArrayList<>();

    private AllyRaidFormatter(AllyRaidReport report, BiFunction<String, String, Integer> guildColor) {
        this.report = report;
        this.guildColor = guildColor;
    }

    static Notice notice(AllyRaidReport report, BiFunction<String, String, Integer> guildColor) {
        return new AllyRaidFormatter(report, guildColor).notice();
    }

    private Notice notice() {
        String window = "the last " + report.cutoffMinutes() + " min";
        section("Permanent allies", ChatFormatting.LIGHT_PURPLE, report.protectedAllies());
        section("Raided in " + window, ChatFormatting.GREEN, report.recent());
        section("Up for review, no raid in " + window, ChatFormatting.GOLD, report.safeToReview());
        section("Not assessed", ChatFormatting.WHITE, report.unavailable());
        rows.add(Component.literal(rows.isEmpty()
                ? "No current allies to report."
                : "Only raids reported by the mod count. Check before changing alliances."));

        Notice notice = NoticeTopic.GUILD.normal(
                Component.literal("Ally raid coverage").withStyle(ChatFormatting.WHITE));
        for (Component row : rows) notice = notice.then(row);
        return notice;
    }

    private void section(String title, ChatFormatting color, List<GuildActivity> allies) {
        if (allies.isEmpty()) return;
        rows.add(Component.literal(title + " (" + allies.size() + ")").withStyle(color));
        for (GuildActivity ally : allies) {
            String prefix = ally.guildPrefix();
            Integer rgb = guildColor.apply(ally.guildName(), prefix);
            String label = prefix == null || prefix.isBlank() ? ally.guildName() : ally.guildName() + " [" + prefix + "]";
            rows.add(Component.literal("• ")
                    .append(Component.literal(label).withColor(rgb == null ? 0xFFFFFF : rgb))
                    .append(": " + activity(ally)));
        }
    }

    private String activity(GuildActivity ally) {
        if (!ally.rosterAvailable()) return "roster unavailable";
        if (ally.lastRaidedAt() == null) return "no shared raid in 24h";
        return KnownGuildMember.formatAgo(ally.lastRaidedAt(), report.generatedAt())
                + " (" + CLOCK.format(ally.lastRaidedAt().atZone(ZoneId.systemDefault())) + ") • "
                + ally.raidCount() + (ally.raidCount() == 1 ? " shared raid" : " shared raids") + " in 24h";
    }
}
