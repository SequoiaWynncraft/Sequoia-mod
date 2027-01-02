package com.seqwawa.seq.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.seqwawa.seq.model.AllyRaidReport;
import com.seqwawa.seq.model.AllyRaidReport.GuildActivity;
import java.time.Instant;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class AllyRaidFormatterTest {
    @Test
    void showsOnlyPopulatedSectionsAndKeepsGuildColorOffRaidDetails() {
        var recent = new GuildActivity("Imperial", "Imp", Instant.now(), 1, true);
        var quiet = new GuildActivity("Eden", "EDN", null, 0, true);
        var report = new AllyRaidReport(1, Instant.now(), 30, List.of(), List.of(recent), List.of(quiet), List.of());

        var lines = AllyRaidFormatter.lines(report, (name, prefix) ->
                name.equals("Imperial") && prefix.equals("Imp") ? 0x287AD4 : null);

        assertEquals(6, lines.size());
        assertEquals("Ally raid coverage • Cutoff 30m", lines.getFirst().getString());
        assertEquals("Raided recently (1)", lines.get(1).getString());
        assertEquals(ChatFormatting.GREEN.getColor(), color(lines.get(1)));
        assertTrue(lines.get(2).getString().startsWith("• Imperial [Imp]: "));
        assertTrue(lines.get(2).getString().endsWith("• 1 observed run"));
        assertEquals(ChatFormatting.GRAY.getColor(), color(lines.get(2)));
        assertEquals(0x287AD4, color(lines.get(2).getSiblings().getFirst()));
        assertEquals(ChatFormatting.GRAY.getColor(), color(lines.get(2).getSiblings().getLast()));
        assertEquals("Safe to unally review (1)", lines.get(3).getString());
        assertEquals(ChatFormatting.GOLD.getColor(), color(lines.get(3)));
        assertEquals(ChatFormatting.GRAY.getColor(), color(lines.get(4)));
        assertEquals(0xFFFFFF, color(lines.get(4).getSiblings().getFirst()));
        assertTrue(lines.getLast().getString().contains("Review before changing alliances."));
    }

    @Test
    void preservesProtectedAndUnassessedAlliesWithoutPrefixes() {
        var permanent = new GuildActivity("Permanent", null, null, 0, false);
        var unknown = new GuildActivity("Unknown", " ", null, 0, false);
        var report = new AllyRaidReport(1, Instant.now(), 90, List.of(permanent), List.of(), List.of(), List.of(unknown));

        var lines = AllyRaidFormatter.lines(report, (name, prefix) -> fail("No prefix to match"));

        assertEquals("Permanent allies / do not remove (1)", lines.get(1).getString());
        assertEquals("• Permanent: roster unavailable", lines.get(2).getString());
        assertEquals("Not assessed (1)", lines.get(3).getString());
        assertEquals("• Unknown: roster unavailable", lines.get(4).getString());
    }

    @Test
    void emptyReportHasOneExplanationAndNoPlaceholders() {
        var report = new AllyRaidReport(1, Instant.now(), 60, List.of(), List.of(), List.of(), List.of());

        var lines = AllyRaidFormatter.lines(report, (name, prefix) -> fail("No guilds to match"));

        assertEquals(List.of("Ally raid coverage • Cutoff 60m", "No current allies to report."),
                lines.stream().map(Component::getString).toList());
    }

    private static int color(Component component) {
        return component.getStyle().getColor().getValue();
    }
}
