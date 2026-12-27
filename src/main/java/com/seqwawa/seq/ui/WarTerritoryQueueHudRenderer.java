package com.seqwawa.seq.ui;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.managers.ThemeManager;
import com.seqwawa.seq.managers.WarTerritoryQueueManager;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed.Participant;
import com.seqwawa.seq.model.war.WarTerritoryQueueFeed.TerritoryQueue;
import com.seqwawa.seq.ui.theme.UiColor;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.TextColor;

public final class WarTerritoryQueueHudRenderer {
    static final int DEFAULT_MAX_ROWS = 6;
    static final int MAX_CONFIGURABLE_ROWS = 20;
    static final float DEFAULT_TEXT_SIZE = 9f;
    private static final float ROW_GAP = 3f;
    private static final float HUD_MARGIN = 7f;
    private static final Duration OFFLINE_LABEL_AFTER = Duration.ofSeconds(3);
    private static final Duration SAMPLE_LOOP = Duration.ofSeconds(40);
    private static final String[][] SAMPLES = {
        {"Soup Person", "Alekin", "Very Low", "Very High", "3", "160"},
        {"Queue Owner", "Detlas", "Low", "Low", "1", "101"},
        {"Sleepy Treant", "Nesaak", "Medium", "Medium", "5", "75"},
        {"Fika", "Cinfras", "High", "Very High", "2", "214"},
        {"Lost Wybel", "Almuj", "Very Low", "Low", "4", "132"},
        {"Tower Tickler", "Ragni", "Medium", "High", "1", "188"},
    };

    enum Visibility {
        SHOWN,
        HIDDEN,
        NO_QUEUES,
        FILTERED
    }

    private static Visibility lastVisibility;
    private static UiBounds drawn;

    private WarTerritoryQueueHudRenderer() {}

    public static Setting.BooleanSetting createEnabledSetting() {
        Setting.BooleanSetting setting = new Setting.BooleanSetting("queue_hud_enabled", "war_planner", true);
        setting.setPresentation(
                "Show queue timers",
                "Show live territory queue timers. This does not mark you available for wars.",
                "War queue HUD");
        return setting;
    }

    public static void render(UiCanvas canvas) {
        drawn = null;
        WarTerritoryQueueManager manager = SeqClient.getWarTerritoryQueueManager();
        if (canvas == null || manager == null) {
            return;
        }
        if (!manager.isHudVisible()) {
            noteVisibility(Visibility.HIDDEN, manager.lastKnownQueues().size(), 0);
            return;
        }
        List<TerritoryQueue> knownQueues = manager.lastKnownQueues();
        float textSize = textSize(SeqClient.warQueueHudSizeSetting);
        int visibleRows = Math.min(
                maxRows(SeqClient.warQueueHudMaxRowsSetting),
                rowsFittingHeight(canvas.metrics().height(), textSize));
        List<TerritoryQueue> queues = displayedQueues(
                knownQueues,
                manager.localPlayerUuid(),
                onlyOwnedOrJoined(SeqClient.warQueueHudOnlyOwnedOrJoinedSetting),
                visibleRows);
        noteVisibility(visibility(knownQueues.size(), queues.size()), knownQueues.size(), queues.size());
        if (queues.isEmpty()) {
            return;
        }

        Instant now = manager.serverNow();
        List<List<Segment>> lines = queues.stream().map(queue -> styledSegments(queue, now)).toList();
        List<List<Segment>> current = manager.isCurrent() ? lines : outdatedLines(lines, manager.outdatedFor());
        drawn = linesBounds(current, textSize, canvas.metrics().width(), canvas.metrics().height());
        drawLines(canvas, current, drawn, textSize);
    }

    static List<List<Segment>> outdatedLines(List<List<Segment>> lines, Duration outdatedFor) {
        ArrayList<List<Segment>> outdated = new ArrayList<>();
        if (outdatedFor.compareTo(OFFLINE_LABEL_AFTER) >= 0) {
            outdated.add(List.of(new Segment(
                    "Offline for " + formatElapsed(outdatedFor.toSeconds()),
                    ThemeManager.color(UiColor.CONTROL_WARNING))));
        }
        Color disabled = ThemeManager.color(UiColor.TEXT_DISABLED);
        for (List<Segment> line : lines) {
            outdated.add(line.stream().map(segment -> new Segment(segment.text(), disabled)).toList());
        }
        return List.copyOf(outdated);
    }

    private static List<List<Segment>> sampleLines(float screenHeight, Duration open) {
        Instant now = Instant.EPOCH.plusSeconds(open.toSeconds() % SAMPLE_LOOP.toSeconds());
        int rows = Math.min(maxRows(SeqClient.warQueueHudMaxRowsSetting),
                rowsFittingHeight(screenHeight, textSize(SeqClient.warQueueHudSizeSetting)));
        ArrayList<List<Segment>> lines = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            String[] sample = SAMPLES[row % SAMPLES.length];
            List<Participant> joined = new ArrayList<>();
            for (int i = 1; i <= Integer.parseInt(sample[4]); i++) joined.add(new Participant("sample-" + i, null, i));
            lines.add(styledSegments(new TerritoryQueue(row, sample[1], null, sample[0], null, sample[2], sample[3],
                    Instant.EPOCH.minusSeconds(60L * (row + 1) + 12), Instant.EPOCH.plusSeconds(Long.parseLong(sample[5])), joined), now));
        }
        return lines;
    }

    static UiBounds sampleBounds(float screenWidth, float screenHeight) {
        return linesBounds(sampleLines(screenHeight, Duration.ZERO), textSize(SeqClient.warQueueHudSizeSetting),
                screenWidth, screenHeight);
    }

    static void drawSample(UiCanvas canvas, UiBounds at, long openedMillis) {
        drawLines(canvas, sampleLines(canvas.metrics().height(), Duration.ofMillis(openedMillis)), at,
                textSize(SeqClient.warQueueHudSizeSetting));
    }

    public static UiBounds drawn() {
        return drawn;
    }

    private static UiBounds linesBounds(List<List<Segment>> lines, float textSize, float screenWidth, float screenHeight) {
        float width = lines.stream().map(line -> lineWidth(line, UiRenderer.PIXEL, textSize)).max(Float::compare).orElse(0f);
        float height = lines.isEmpty() ? 0f : textSize + (lines.size() - 1) * rowHeight(textSize);
        Bounds bounds = positionBounds(screenWidth, screenHeight, width, height,
                position(SeqClient.warQueueHudXSetting, 1f), position(SeqClient.warQueueHudYSetting, 0f));
        return new UiBounds(bounds.x(), bounds.y(), bounds.width(), bounds.height());
    }

    private static void drawLines(UiCanvas canvas, List<List<Segment>> lines, UiBounds bounds, float textSize) {
        String font = UiRenderer.PIXEL;
        float side = position(SeqClient.warQueueHudXSetting, 1f);
        for (int row = 0; row < lines.size(); row++) {
            List<Segment> segments = lines.get(row);
            float x = canvas.metrics().snap(bounds.x() + side * (bounds.width() - lineWidth(segments, font, textSize)));
            float y = canvas.metrics().snap(bounds.y() + row * rowHeight(textSize));
            for (Segment segment : segments) {
                UiKit.shadowed(canvas, segment.text(), x, y, new UiCanvas.TextStyle(
                        font, textSize, segment.color(), UiCanvas.HorizontalAlign.LEFT, UiCanvas.VerticalAlign.TOP));
                x += UiRenderer.measureText(segment.text(), font, textSize).width();
            }
        }
    }

    private static float lineWidth(List<Segment> segments, String font, float textSize) {
        return segments.stream()
                .map(segment -> UiRenderer.measureText(segment.text(), font, textSize).width())
                .reduce(0f, Float::sum);
    }

    private static float position(Setting.FloatSetting setting, float fallback) {
        return setting == null || setting.getValue() == null ? fallback : Math.clamp(setting.getValue(), 0f, 1f);
    }

    static float textSize(Setting.IntSetting setting) {
        return setting == null || setting.getValue() == null ? DEFAULT_TEXT_SIZE
                : Math.round(setting.getValue() * DEFAULT_TEXT_SIZE / 10) / 10f;
    }

    static float rowHeight(float textSize) {
        return textSize + ROW_GAP;
    }

    static boolean onlyOwnedOrJoined(Setting.BooleanSetting setting) {
        return setting != null && Boolean.TRUE.equals(setting.getValue());
    }

    static int maxRows(Setting.IntSetting setting) {
        int configured = setting == null || setting.getValue() == null ? DEFAULT_MAX_ROWS : setting.getValue();
        return Math.max(1, Math.min(MAX_CONFIGURABLE_ROWS, configured));
    }

    static int rowsFittingHeight(float canvasHeight, float textSize) {
        if (!Float.isFinite(canvasHeight) || !Float.isFinite(textSize) || textSize <= 0f) {
            return 0;
        }
        float remainingAfterFirstRow = canvasHeight - HUD_MARGIN - textSize;
        if (remainingAfterFirstRow < 0f) {
            return 0;
        }
        return 1 + Math.max(0, (int) Math.floor(remainingAfterFirstRow / rowHeight(textSize)));
    }

    static List<TerritoryQueue> displayedQueues(
            List<TerritoryQueue> queues, String localPlayerUuid, boolean onlyOwnedOrJoined, int maxRows) {
        if (queues == null || queues.isEmpty() || maxRows <= 0) {
            return List.of();
        }
        ArrayList<TerritoryQueue> displayed = new ArrayList<>(Math.min(queues.size(), maxRows));
        for (TerritoryQueue queue : queues) {
            if (queue == null || (onlyOwnedOrJoined && !includesPlayer(queue, localPlayerUuid))) {
                continue;
            }
            displayed.add(queue);
            if (displayed.size() >= maxRows) {
                break;
            }
        }
        return List.copyOf(displayed);
    }

    static Visibility visibility(int activeQueueCount, int displayedQueueCount) {
        if (displayedQueueCount > 0) {
            return Visibility.SHOWN;
        }
        return activeQueueCount > 0 ? Visibility.FILTERED : Visibility.NO_QUEUES;
    }

    private static void noteVisibility(Visibility visibility, int queueCount, int displayedQueueCount) {
        if (visibility == lastVisibility) {
            return;
        }
        lastVisibility = visibility;
        SeqClient.LOGGER.info(
                "[WarTerritoryQueue] Queue HUD {} queues={} displayed={}",
                visibility.name().toLowerCase(Locale.ROOT),
                queueCount,
                displayedQueueCount);
    }

    private static boolean includesPlayer(TerritoryQueue queue, String playerUuid) {
        if (playerUuid == null || playerUuid.isBlank()) {
            return false;
        }
        return playerUuid.equalsIgnoreCase(queue.queuedBy()) || queue.hasParticipant(playerUuid);
    }

    static String formatLine(TerritoryQueue queue, Instant now) {
        StringBuilder line = new StringBuilder(compact(queue.displayName(), 30));
        String age = formatAge(queue.queuedAt(), now);
        if (!age.isEmpty()) {
            line.append(' ').append(age);
        }
        line.append(" - ").append(compact(queue.territory(), 36));
        String defenses = formatDefenses(queue.queuedDefenseRating(), queue.reportedDefenseRating());
        if (!defenses.isEmpty()) {
            line.append(' ').append(defenses);
        }
        line.append(' ').append(formatCountdown(queue.expiresAt(), now));
        line.append("  ").append(participantLabel(queue.participantCount()));
        return line.toString();
    }

    static String formatAge(Instant queuedAt, Instant now) {
        if (queuedAt == null || now == null) {
            return "";
        }
        return formatElapsed(Math.max(0L, Duration.between(queuedAt, now).getSeconds())) + " ago";
    }

    private static String formatElapsed(long elapsedSeconds) {
        long hours = elapsedSeconds / 3600;
        long minutes = elapsedSeconds / 60 % 60;
        long seconds = elapsedSeconds % 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return minutes > 0 ? minutes + "m " + seconds + "s" : seconds + "s";
    }

    static String formatCountdown(Instant expiresAt, Instant now) {
        if (expiresAt == null || now == null) {
            return "--:--";
        }
        long remainingSeconds = Math.max(0L, Duration.between(now, expiresAt).getSeconds());
        return String.format(Locale.ROOT, "%02d:%02d", remainingSeconds / 60, remainingSeconds % 60);
    }

    static String formatDefenses(String queuedDefense, String reportedDefense) {
        DefenseRatings defenses = defenseRatings(queuedDefense, reportedDefense);
        String queued = defenses.queued();
        String reported = defenses.reported();
        if (queued == null && reported == null) {
            return "(Unknown)";
        }
        if (queued == null) {
            return "(" + reported + ")";
        }
        if (reported == null) {
            return "(" + queued + ")";
        }
        return "(" + queued + "/" + reported + ")";
    }

    static String participantLabel(int participantCount) {
        return Math.max(0, Math.min(5, participantCount)) + "/5";
    }

    static List<Segment> styledSegments(TerritoryQueue queue, Instant now) {
        ArrayList<Segment> segments = new ArrayList<>();
        segments.add(new Segment(compact(queue.displayName(), 30), ThemeManager.color(UiColor.TEXT_PRIMARY)));

        String age = formatAge(queue.queuedAt(), now);
        if (!age.isEmpty()) {
            segments.add(new Segment(" " + age, ThemeManager.color(UiColor.TEXT_MUTED)));
        }
        segments.add(new Segment(" -", ThemeManager.color(UiColor.TEXT_MUTED)));
        segments.add(new Segment(" " + compact(queue.territory(), 36), ThemeManager.color(UiColor.TEXT_PRIMARY)));

        DefenseRatings defenses = defenseRatings(queue.queuedDefenseRating(), queue.reportedDefenseRating());
        String queuedDefense = defenses.queued();
        String reportedDefense = defenses.reported();
        if (queuedDefense == null && reportedDefense == null) {
            segments.add(new Segment(" (Unknown)", ThemeManager.color(UiColor.TEXT_MUTED)));
        } else {
            segments.add(new Segment(" (", ThemeManager.color(UiColor.TEXT_MUTED)));
            if (queuedDefense != null) {
                segments.add(new Segment(queuedDefense, defenseColor(queuedDefense)));
            }
            if (queuedDefense != null && reportedDefense != null) {
                segments.add(new Segment("/", ThemeManager.color(UiColor.TEXT_MUTED)));
            }
            if (reportedDefense != null) {
                segments.add(new Segment(reportedDefense, defenseColor(reportedDefense)));
            }
            segments.add(new Segment(")", ThemeManager.color(UiColor.TEXT_MUTED)));
        }

        segments.add(new Segment(
                " " + formatCountdown(queue.expiresAt(), now),
                ThemeManager.color(UiColor.MAP_TOTEM_RANGE)));
        segments.add(new Segment(
                "  " + participantLabel(queue.participantCount()),
                ThemeManager.color(queue.full() ? UiColor.CONTROL_WARNING : UiColor.TEXT_SECONDARY)));
        return List.copyOf(segments);
    }

    static Color defenseColor(String defense) {
        Color vanilla = vanillaDefenseColor(defense);
        return vanilla == null ? ThemeManager.color(UiColor.TEXT_SECONDARY) : vanilla;
    }

    static Color vanillaDefenseColor(String defense) {
        String normalized = normalize(defense);
        ChatFormatting formatting = normalized == null
                ? null
                : switch (normalized.toLowerCase(Locale.ROOT)) {
                    case "very low" -> ChatFormatting.DARK_GREEN;
                    case "low" -> ChatFormatting.GREEN;
                    case "medium" -> ChatFormatting.YELLOW;
                    case "high" -> ChatFormatting.RED;
                    case "very high" -> ChatFormatting.DARK_RED;
                    default -> null;
                };
        return formatting == null ? null : new Color(TextColor.fromLegacyFormat(formatting).getValue());
    }

    private static String compact(String value, int maxLength) {
        String normalized = normalize(value);
        if (normalized == null) {
            return "";
        }
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, Math.max(0, maxLength - 1)) + "…";
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    static DefenseRatings defenseRatings(String queuedDefense, String reportedDefense) {
        String queued = normalize(queuedDefense);
        String reported = normalize(reportedDefense);
        if (queued != null && reported != null && queued.equalsIgnoreCase(reported)) {
            reported = null;
        }
        return new DefenseRatings(queued, reported);
    }

    static Bounds positionBounds(
            float screenWidth,
            float screenHeight,
            float contentWidth,
            float contentHeight,
            float normalizedX,
            float normalizedY) {
        float travelX = Math.max(0f, screenWidth - HUD_MARGIN * 2f - contentWidth);
        float travelY = Math.max(0f, screenHeight - HUD_MARGIN * 2f - contentHeight);
        return new Bounds(
                HUD_MARGIN + Math.clamp(normalizedX, 0f, 1f) * travelX,
                HUD_MARGIN + Math.clamp(normalizedY, 0f, 1f) * travelY,
                contentWidth,
                contentHeight);
    }

    record Segment(String text, Color color) {}

    record Bounds(float x, float y, float width, float height) {}

    record DefenseRatings(String queued, String reported) {}
}
