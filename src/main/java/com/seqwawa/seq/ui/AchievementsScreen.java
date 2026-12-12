package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.managers.GuildRaidProgressService;
import com.seqwawa.seq.managers.GuildRaidProgressService.State;
import com.seqwawa.seq.model.GuildRaidProgress;
import com.seqwawa.seq.model.GuildRaidProgress.Category;
import com.seqwawa.seq.model.GuildRaidProgress.Milestone;
import com.seqwawa.seq.model.SeqRaid;
import com.seqwawa.seq.model.SeqTier;
import com.seqwawa.seq.ui.theme.UiColor;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

public final class AchievementsScreen extends SequoiaPanelScreen {

    private static final List<SeqRaid> RAID_ORDER = List.of(SeqRaid.NOTG, SeqRaid.NOL, SeqRaid.TCC, SeqRaid.TNA, SeqRaid.TWP);

    private static final float MARGIN = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float CARD_GAP = 6;
    private static final float SECTION_HEIGHT = 26;
    private static final float SUMMARY_HEIGHT = 28;
    private static final float SCROLL_SPEED = 30;

    private final ScrollPane scroll = new ScrollPane();
    private static GuildRaidProgressService service() {
        return GuildRaidProgressService.getInstance();
    }

    private List<Row> rows = List.of();
    private State state = State.LOADING;
    private GuildRaidProgress shown = GuildRaidProgress.EMPTY;

    public AchievementsScreen(Screen parent) {
        super(Component.literal("Sequoia Achievements"), parent, SequoiaSidebarNavigation.Destination.ACHIEVEMENTS);
    }

    @Override
    protected void init() {
        super.init();
        scroll.reset();
        refresh();
    }

    private void refresh() {
        state = service().state();
        shown = service().progress();
        rows = buildRows(shown);
        if (state != State.READY) {
            scroll.setMax(0);
        }
    }

    static List<Row> buildRows(GuildRaidProgress progress) {
        if (progress.categories() != null) {
            return progress.categories().stream().map(AchievementsScreen::row).toList();
        }
        List<Row> rows = new ArrayList<>(RAID_ORDER.size() + 1);
        for (SeqRaid raid : RAID_ORDER) {
            rows.add(legacyRow(raid.displayName(), raid.code(), raid.assetKey(),
                    progress.count(raid), progress.tier(raid), false));
        }
        rows.add(legacyRow("All Guild Raids", "All Raids", "icon",
                progress.totalCount(), progress.totalTier(), true));
        return List.copyOf(rows);
    }

    private static Row legacyRow(String name, String compactName, String icon, long count, SeqTier tier, boolean total) {
        return new Row("raid:" + compactName, name, compactName, icon, "raid", count, tier,
                tier == null ? null : tier.label(), 0, null, total, false, false, false, 0);
    }

    private static Row row(Category category) {
        String name = category.label() == null || category.label().isBlank() ? category.key() : category.label();
        String icon = "raid:all raids".equals(category.key()) ? "icon" : category.assetKey();
        for (SeqRaid raid : SeqRaid.values()) {
            if (("raid:" + raid.code()).equals(category.key())) icon = raid.assetKey();
        }
        Milestone next = category.next();
        return new Row(category.key(), name, name, icon, category.kind(),
                category.value() == null ? 0 : Math.max(0, category.value()),
                SeqTier.fromKey(category.tier()), category.tierLabel(),
                next == null ? 0 : next.at(), next == null ? null : next.label(),
                "raid:all raids".equals(category.key()),
                category.unknown() || category.value() == null, true, category.completed(),
                category.maxValue() == null ? 0 : Math.max(0, category.maxValue()));
    }

    @Override
    protected void beforeFrame() {
        if (state != service().state() || !shown.equals(service().progress())) {
            refresh();
            triggerImmediateNarration(true);
        }
    }

    @Override
    protected void draw(UiCanvas canvas) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        PanelLayout panel = panelLayout(width, height, Float.MAX_VALUE);
        SequoiaUiStyle.drawPanelFrame(canvas, HEADER_HEIGHT);
        UiKit.icon(canvas, UiKit.Icon.ACHIEVEMENTS, panel.x() + 9, HEADER_HEIGHT / 2, 17, color(ACCENT_PRIMARY));
        UiKit.label(canvas, UiKit.fit("Achievements", panel.width() - 24, 17, true), panel.x() + 24,
                HEADER_HEIGHT / 2, 17, color(TEXT_PRIMARY), LEFT, true);
        drawSidebar(canvas);

        if (state != State.READY || rows.isEmpty()) {
            scroll.setMax(0);
            UiBounds empty = new UiBounds(panel.x(), panel.y(), panel.width(), panel.height());
            UiKit.surface(canvas, empty, color(BACKGROUND_CONTENT));
            String message = state == State.READY ? "No achievements available" : statusLine();
            UiKit.icon(canvas, UiKit.Icon.ACHIEVEMENTS, empty.centerX(), empty.centerY() - 12, 22, color(ACCENT_PRIMARY));
            UiKit.label(canvas, UiKit.fit(message, panel.width() - 16, 13, true),
                    empty.centerX(), empty.centerY() + 14, 13, color(TEXT_PRIMARY), CENTER, true);
            return;
        }
        float gridWidth = Math.max(0, panel.width() - 6);
        List<CardPlacement> cards = cardPlacements(gridWidth, rows);
        scroll.setMax(contentHeight(cards) - panel.height());
        canvas.save();
        canvas.scissor(panel.x(), panel.y(), panel.width(), panel.height());
        Row hovered = renderProgress(canvas, cards, panel, gridWidth);
        canvas.restore();
        scroll.draw(canvas, new UiBounds(panel.right() - 3, panel.y(), 3, panel.height()));
        if (hovered != null) renderHoveredDetails(canvas, hovered);
    }

    private void renderHoveredDetails(UiCanvas canvas, Row row) {
        float mouseX = pointer.x();
        float mouseY = pointer.y();
        List<String> lines = new ArrayList<>();
        lines.add(row.name());
        String rank = rankLabel(row);
        lines.add(rank.equalsIgnoreCase(valueLabel(row)) ? valueLabel(row) : rank + " / " + progressValueLabel(row));
        lines.add(remainingLabel(row));
        float width = 0;
        for (String line : lines) width = Math.max(width, measure(line, 12) + 20);
        width = Math.min(width, Math.max(0, canvas.metrics().width() - 16));
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) wrapped.addAll(wrapText(line, Math.max(1, width - 20), 12));
        float height = Math.min(wrapped.size() * 16 + 16, Math.max(0, canvas.metrics().height() - 16));
        float x = Math.max(8, Math.min(mouseX + 10, canvas.metrics().width() - width - 8));
        float y = Math.max(0, Math.min(mouseY + 14, canvas.metrics().height() - height));
        UiKit.surface(canvas, new UiBounds(x, y, width, height), color(BACKGROUND_POPUP));
        canvas.save();
        canvas.scissor(x + 1, y + 1, Math.max(0, width - 2), Math.max(0, height - 2));
        for (int i = 0; i < wrapped.size(); i++) UiKit.label(canvas, wrapped.get(i), x + 10, y + 16 + i * 16,
                12, color(i == 0 ? TEXT_PRIMARY : TEXT_SECONDARY), LEFT, false);
        canvas.restore();
    }

    private static List<String> wrapText(String value, float width, float size) {
        List<String> lines = new ArrayList<>();
        String remaining = value;
        while (!remaining.isEmpty()) {
            int end = remaining.length();
            while (end > 1 && measure(remaining.substring(0, end), size) > width) end--;
            int space = remaining.lastIndexOf(' ', end);
            if (end < remaining.length() && space > 0) end = space;
            lines.add(remaining.substring(0, end));
            remaining = remaining.substring(end).stripLeading();
        }
        return lines;
    }

    private Row renderProgress(UiCanvas canvas, List<CardPlacement> cards, PanelLayout panel, float width) {
        float x = panel.x();
        float y = panel.y() - scroll.offset();
        long complete = rows.stream().filter(row -> !row.unknown()
                && ("event".equals(row.kind()) ? row.count() > 0 : row.completed())).count();
        String summary = complete + " of " + rows.size() + " complete";
        UiKit.label(canvas, UiKit.fit(summary, width, 12, true), x, y + 12, 12, color(ACCENT_PRIMARY), LEFT, true);
        float start = x + UiRenderer.measureText(summary, UiRenderer.BOLD, 12).width() + 12;
        if (start + 30 < x + width) drawProgressBar(canvas, start, y + 10, x + width - start, (float) complete / rows.size());

        Row hovered = null;
        for (CardPlacement placement : cards) {
            UiBounds card = new UiBounds(x + placement.x(), y + placement.y(), placement.width(), cardHeight(placement.width()));
            if (placement.section() != null) {
                UiKit.label(canvas, UiKit.fit(placement.section(), width, 13, true),
                        x, card.y() - 14, 13, color(TEXT_PRIMARY), LEFT, true);
            }
            if (card.y() > panel.bottom() || card.bottom() < panel.y()) continue;
            boolean over = pointer.y() >= panel.y() && pointer.y() < panel.bottom() && card.contains(pointer);
            if (over) hovered = placement.row();
            UiKit.surface(canvas, card, color(over ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT));
            renderCard(canvas, placement.row(), card.x(), card.y(), card.width());
        }
        return hovered;
    }

    private static void drawProgressBar(UiCanvas canvas, float x, float y, float width, float ratio) {
        if (width <= 0) return;
        canvas.fillRoundedRect(x, y, width, 4, 2, color(CONTROL_TRACK));
        if (ratio > 0) canvas.fillRoundedRect(x, y, width * ratio, 4, 2, color(ACCENT_PRIMARY));
    }

    static float cardHeight(float width) {
        return 108;
    }

    static int columnCount(float width) {
        return Math.max(1, Math.min(3, (int) ((width + CARD_GAP) / (232 + CARD_GAP))));
    }

    static List<CardPlacement> cardPlacements(float width, List<Row> rows) {
        int columns = columnCount(width);
        float cardWidth = Math.max(0, (width - CARD_GAP * (columns - 1)) / columns);
        List<CardPlacement> placements = new ArrayList<>(rows.size());
        float y = SUMMARY_HEIGHT;
        int start = 0;
        while (start < rows.size()) {
            String section = sectionLabel(rows.get(start));
            int end = start + 1;
            while (end < rows.size() && section.equals(sectionLabel(rows.get(end)))) end++;
            y += SECTION_HEIGHT;
            for (int i = start; i < end; i++) {
                int index = i - start;
                placements.add(new CardPlacement(rows.get(i), index % columns * (cardWidth + CARD_GAP),
                        y + index / columns * (cardHeight(cardWidth) + CARD_GAP), cardWidth,
                        i == start ? section : null));
            }
            y += ((end - start + columns - 1) / columns) * (cardHeight(cardWidth) + CARD_GAP);
            start = end;
        }
        return List.copyOf(placements);
    }

    static float contentHeight(float width, List<Row> rows) {
        return contentHeight(cardPlacements(Math.max(0, width - 6), rows));
    }

    private static float contentHeight(List<CardPlacement> cards) {
        if (cards.isEmpty()) return 0;
        CardPlacement last = cards.getLast();
        return last.y() + cardHeight(last.width());
    }

    static String sectionLabel(Row row) {
        return switch (row.kind() == null ? "" : row.kind()) {
            case "raid" -> "Guild raids";
            case "war" -> "Guild wars";
            case "profession" -> "Professions";
            case "role", "badge" -> "Honours & badges";
            case "event" -> "Raiding events";
            default -> "Achievements";
        };
    }

    static PanelLayout panelLayout(float screenWidth, float screenHeight, float desiredHeight) {
        float x = SequoiaSidebarNavigation.WIDTH + MARGIN;
        float width = Math.max(0, screenWidth - x - MARGIN);
        float y = Math.min(HEADER_HEIGHT + MARGIN, Math.max(0, screenHeight - MARGIN));
        float height = Math.min(Math.max(0, screenHeight - y - MARGIN), Math.max(0, desiredHeight));
        return new PanelLayout(x, y, width, height);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() == 0 && clickSidebar(UiPointer.at(click))) {
            return true;
        }
        return super.mouseClicked(click, outsideScreen);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        PanelLayout panel = panelLayout(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight(), Float.MAX_VALUE);
        UiPointer at = UiPointer.at(mouseX, mouseY);
        if (at.x() < panel.x() || at.x() >= panel.right() || at.y() < panel.y() || at.y() >= panel.bottom()) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        scrollBy((float) -scrollY * SCROLL_SPEED);
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        switch (event.key()) {
            case GLFW.GLFW_KEY_UP -> scrollBy(-SCROLL_SPEED);
            case GLFW.GLFW_KEY_DOWN -> scrollBy(SCROLL_SPEED);
            case GLFW.GLFW_KEY_PAGE_UP -> scrollBy(-pageScrollAmount());
            case GLFW.GLFW_KEY_PAGE_DOWN -> scrollBy(pageScrollAmount());
            case GLFW.GLFW_KEY_HOME -> scroll.reset();
            case GLFW.GLFW_KEY_END -> scroll.scrollTo(scroll.max());
            default -> {
                return super.keyPressed(event);
            }
        }
        return true;
    }

    private void scrollBy(float amount) {
        scroll.scrollBy(amount);
    }

    private float pageScrollAmount() {
        return Math.max(SCROLL_SPEED, panelLayout(MinecraftUiRenderer.screenWidth(),
                MinecraftUiRenderer.screenHeight(), Float.MAX_VALUE).height() - CARD_GAP);
    }

    private String statusLine() {
        return state == State.LOADING ? "Loading your achievements..." : "Progress unavailable right now";
    }

    private static void renderCard(UiCanvas canvas, Row row, float x, float y, float width) {
        float padding = width < 190 ? 8 : 12;
        float iconSize = width < 190 ? 32 : 44;
        boolean hasArtwork = AchievementBadgeRenderer.draw(canvas, row, x + padding, y + 32 - iconSize / 2, iconSize);
        float textX = x + padding + (hasArtwork ? iconSize + 10 : 0);
        float nameWidth = width - padding - (textX - x);
        boolean event = "event".equals(row.kind());
        float size = event || width < 190 ? 12 : 14;
        String name = UiRenderer.measureText(row.name(), UiRenderer.BOLD, size).width() <= nameWidth
                ? row.name() : row.compactName();
        UiKit.label(canvas, UiKit.fit(name, nameWidth, size, true), textX, y + 22, size, color(TEXT_PRIMARY), LEFT, true);
        String rank = rankLabel(row);
        boolean duplicateRank = rank.equalsIgnoreCase(valueLabel(row));
        if (!duplicateRank) fittedText(canvas, rank, textX, y + 42, nameWidth, 11,
                row.unknown() ? color(TEXT_MUTED) : tierColor(row.tier()));

        float progressWidth = Math.max(0, width - padding * 2);
        float left = x + padding;
        fittedText(canvas, event ? "Raiding event award" : progressValueLabel(row),
                left, y + 65, progressWidth, 12, color(TEXT_SECONDARY));
        boolean earned = !row.unknown() && (event ? row.count() > 0 : row.completed() && row.milestonesAvailable());
        if (earned) {
            UiKit.icon(canvas, UiKit.Icon.CHECK, left + 6, y + 90, 14, color(CONTROL_SUCCESS));
            fittedText(canvas, event ? valueLabel(row) : "Complete", left + 18, y + 90,
                    progressWidth - 18, 11, color(CONTROL_SUCCESS));
        } else if (event || row.unknown() || !row.milestonesAvailable() || row.nextAt() <= 0) {
            fittedText(canvas, event ? valueLabel(row) : remainingLabel(row), left, y + 90,
                    progressWidth, 11, color(TEXT_MUTED));
        } else {
            drawProgressBar(canvas, left, y + 76, progressWidth, progressRatio(row));
            fittedText(canvas, remainingLabel(row), left, y + 94, progressWidth, 11, color(TEXT_SECONDARY));
        }
    }

    static String progressValueLabel(Row row) {
        if (row.unknown() || row.completed() || !row.milestonesAvailable() || row.nextAt() <= 0) return valueLabel(row);
        String counts = formatCount(row.count()) + " / " + formatCount(row.nextAt());
        return switch (row.kind() == null ? "" : row.kind()) {
            case "profession" -> "Level " + counts;
            case "war" -> counts + " wars";
            case "raid" -> counts + " completions";
            case "role" -> valueLabel(row) + " (" + counts + ")";
            default -> valueLabel(row);
        };
    }

    private static void fittedText(UiCanvas canvas, String value, float x, float y, float width, float size, Color textColor) {
        UiKit.label(canvas, UiKit.fit(value, width, size, false), x, y, size, textColor, LEFT, false);
    }

    static float progressRatio(Row row) {
        if ("event".equals(row.kind())) return 0f;
        if (row.unknown() || !row.milestonesAvailable()) return 0f;
        if (row.completed()) return 1f;
        if (row.nextAt() <= 0) return 0f;
        return Math.min(1f, Math.max(0f, (float) row.count() / row.nextAt()));
    }

    static String rankLabel(Row row) {
        if (row.unknown()) return "Unknown";
        if (row.tierLabel() != null && !row.tierLabel().isBlank()) return row.tierLabel();
        return "Unranked";
    }

    static String valueLabel(Row row) {
        if ("event".equals(row.kind()))
            return row.unknown() ? "Status unknown" : row.count() > 0 ? "Earned" : "Not earned";
        if (row.unknown()) return "Progress unknown";
        return switch (row.kind() == null ? "" : row.kind()) {
            case "profession" -> "Level " + formatCount(row.count());
            case "war" -> formatCount(row.count()) + " wars";
            case "role" -> row.count() > 0 ? "Role held" : "No role held";
            case "badge" -> row.completed() ? "Badge earned" : "Badge not earned";
            default -> formatCount(row.count()) + " completions";
        };
    }

    static String targetLabel(Row row) {
        if ("event".equals(row.kind())) return valueLabel(row);
        if (row.unknown()) return "Progress unknown";
        if (!row.milestonesAvailable()) return "Milestones unavailable";
        if (row.completed()) return "Complete";
        return row.nextAt() > 0 ? formatCount(row.count()) + " / " + formatCount(row.nextAt())
                : "Milestones unavailable";
    }

    static String remainingLabel(Row row) {
        if ("event".equals(row.kind())) return "Raiding event award";
        if (row.unknown()) return "Awaiting source data";
        if (!row.milestonesAvailable()) return "Waiting for achievement details";
        if (row.completed()) return "All milestones complete";
        if (row.nextAt() <= 0) return "Milestones unavailable";
        String label = row.nextLabel() == null || row.nextLabel().isBlank() ? "next milestone" : row.nextLabel();
        return formatCount(Math.max(0, row.nextAt() - row.count())) + " to " + label;
    }

    static UiColor tierToken(SeqTier tier) {
        return switch (tier) {
            case BRONZE -> ACHIEVEMENT_BRONZE;
            case SILVER -> ACHIEVEMENT_SILVER;
            case GOLD -> ACHIEVEMENT_GOLD;
            case PLATINUM -> ACHIEVEMENT_PLATINUM;
            case DIAMOND -> ACHIEVEMENT_DIAMOND;
            case OBSIDIAN -> ACHIEVEMENT_OBSIDIAN;
            case MYTHRIL -> ACHIEVEMENT_MYTHRIL;
        };
    }

    static Color tierColor(SeqTier tier) {
        return tier == null ? color(TEXT_DISABLED) : color(tierToken(tier));
    }

    static String formatCount(long count) {
        return String.format(Locale.US, "%,d", count);
    }

    @Override
    public Component getNarrationMessage() {
        StringBuilder narration = new StringBuilder("Sequoia Achievements. ");
        if (state != State.READY) {
            return Component.literal(narration.append(statusLine()).toString());
        }
        if (rows.isEmpty()) narration.append("No achievements available. ");
        for (Row row : rows) {
            narration.append(row.name()).append(": ").append(valueLabel(row)).append(", ");
            if ("event".equals(row.kind())) {
                narration.append(rankLabel(row)).append(", Raiding event award. ");
                continue;
            }
            narration.append(rankLabel(row)).append(", ").append(targetLabel(row));
            narration.append(", ").append(remainingLabel(row)).append(". ");
        }
        return Component.literal(narration.toString());
    }

    private static float measure(String value, float size) {
        return UiRenderer.measureText(value, UiRenderer.FONT, size).width();
    }

    record Row(
            String key,
            String name,
            String compactName,
            String icon,
            String kind,
            long count,
            SeqTier tier,
            String tierLabel,
            long nextAt,
            String nextLabel,
            boolean total,
            boolean unknown,
            boolean milestonesAvailable,
            boolean completed,
            long maxValue) {}

    record CardPlacement(Row row, float x, float y, float width, String section) {}

    record PanelLayout(float x, float y, float width, float height) {
        float right() {
            return x + width;
        }

        float bottom() {
            return y + height;
        }
    }
}
