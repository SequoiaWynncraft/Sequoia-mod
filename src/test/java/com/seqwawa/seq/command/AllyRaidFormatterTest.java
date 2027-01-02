package com.seqwawa.seq.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.model.AllyRaidReport;
import com.seqwawa.seq.model.AllyRaidReport.GuildActivity;
import com.seqwawa.seq.utils.ComponentTextEditor;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

class AllyRaidFormatterTest {
    private static final Instant NOW = Instant.parse("2026-07-12T12:00:00Z");

    @Test
    void onlyTheGuildLabelTakesTheGuildColour() {
        var raided = new GuildActivity("Imperial", "Imp", NOW.minus(Duration.ofMinutes(5)), 1, true);
        Notice notice = AllyRaidFormatter.notice(report(List.of(raided), List.of()), (name, prefix) -> 0x287AD4);

        List<String> coloured = notice.lines().stream()
                .flatMap(line -> ComponentTextEditor.flatten(line).stream())
                .filter(part -> TextColor.fromRgb(0x287AD4).equals(part.style().getColor()))
                .map(ComponentTextEditor.Fragment::text)
                .toList();
        assertEquals(List.of("Imperial [Imp]"), coloured);
    }

    @Test
    void timesAreMeasuredFromTheReportAndQuietAlliesFromTheFullDay() {
        var raided = new GuildActivity("Imperial", "Imp", NOW.minus(Duration.ofMinutes(5)), 1, true);
        var quiet = new GuildActivity("Eden", null, null, 0, true);
        String text = AllyRaidFormatter.notice(report(List.of(raided), List.of(quiet)), (name, prefix) -> null).text();

        assertTrue(text.contains("Imperial [Imp]: 5 min ago"), text);
        assertTrue(text.contains("Eden: no shared raid in 24h"), text);
    }

    @Test
    void anEmptyReportHasNoSections() {
        Notice notice = AllyRaidFormatter.notice(report(List.of(), List.of()), (name, prefix) -> null);

        assertEquals(2, notice.lines().size());
        assertFalse(notice.text().contains("(0)"));
    }

    private static AllyRaidReport report(List<GuildActivity> recent, List<GuildActivity> review) {
        return new AllyRaidReport(1, NOW, 30, List.of(), recent, review, List.of());
    }
}
