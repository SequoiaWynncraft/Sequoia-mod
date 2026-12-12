package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.model.LeafQuests.Goal;
import com.seqwawa.seq.model.LeafQuests.Objective;
import com.seqwawa.seq.model.LeafQuests.Quest;
import com.seqwawa.seq.model.LeafQuests;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

final class QuestCard {

    static final float P = 2;
    static final int HEIGHT = 80;
    static final int TILE = 22;
    static final int PAD = 5;
    static final int PIP = 3;
    static final int GOAL_GAP = 3;

    static final int REROLL = 11;
    static final String[] REROLL_ARROW = {
            "..###.#",
            ".#...##",
            "#...###",
            "#......",
            "#.....#",
            ".#...#.",
            "..###..",
    };

    enum RerollLook {
        IDLE,
        HOVERED,
        ARMED,
        PENDING
    }

    private QuestCard() {}

    static UiBounds rerollBounds(float x, float y, float width) {
        return new UiBounds(x + width - (4 + REROLL) * P, y + 3 * P, REROLL * P, REROLL * P);
    }

    record RerollLine(String words, long leaf) {}

    static RerollLine rerollLine(RerollLook look, long cost) {
        if (look == null) return null;
        return switch (look) {
            case HOVERED -> cost > 0 ? new RerollLine("Reroll:", cost) : new RerollLine("Reroll: free", -1);
            case ARMED -> cost > 0 ? new RerollLine("Click again:", cost) : new RerollLine("Click again: free", -1);
            case PENDING -> new RerollLine("Rerolling...", -1);
            case IDLE -> null;
        };
    }

    static String tileIcon(Objective objective) {
        if (objective == null) return UnlockPopup.RAID_ICON;
        return UnlockPopup.objectiveIcon(objective.type(), objective.raid());
    }

    static String goalIcon(Goal goal) {
        return UnlockPopup.objectiveIcon(goal.type(), goal.raid());
    }

    record Columns(float leftX, float leftWidth, float rightX, float rightWidth) {}

    static Columns columns(float x, float width, float p) {
        float inside = width - 2 * PAD * p;
        float left = Math.max(0, (float) Math.floor((inside - GOAL_GAP * p) / 2 / p) * p);
        float rightX = x + PAD * p + left + GOAL_GAP * p;
        return new Columns(x + PAD * p, left, rightX, x + width - PAD * p - rightX);
    }

    static String rewardText(long leaf, float room, Function<String, Float> leafWidth) {
        String full = "+" + QuestBoardScreen.formatCount(leaf);
        if (leafWidth.apply(full) <= room) return full;
        String shortened = "+" + QuestBoardScreen.shortCount(leaf);
        return leafWidth.apply(shortened) <= room ? shortened : null;
    }

    record RewardLine(String leaf, String xp) {}

    static RewardLine rewardLine(long leaf, long xp, float room, float gap, Function<String, Float> leafWidth,
            Function<String, Float> xpWidth) {
        String leafText = rewardText(leaf, room, leafWidth);
        if (leafText == null) return null;
        String xpText = xp > 0 ? "+" + QuestBoardScreen.formatCount(xp) + " XP" : null;
        boolean both = xpText != null && leafWidth.apply(leafText) + gap + xpWidth.apply(xpText) <= room;
        return new RewardLine(leafText, both ? xpText : null);
    }

    static List<String> wrap(String value, float width, Function<String, Float> textWidth) {
        List<String> lines = new ArrayList<>();
        if (value == null) return lines;
        StringBuilder line = new StringBuilder();
        for (String word : value.split(" ")) {
            String tried = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && textWidth.apply(tried) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(tried);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        lines.replaceAll(each -> PixelArt.fit(each, width, textWidth));
        return lines;
    }

    static List<String> titleLines(String title, float width, Function<String, Float> textWidth) {
        if (title == null) return List.of();
        if (textWidth.apply(title) <= width) return List.of(title);
        int or = title.lastIndexOf(" or ");
        if (or > 0) {
            String first = title.substring(0, or);
            String second = title.substring(or + 1);
            if (textWidth.apply(first) <= width && textWidth.apply(second) <= width) return List.of(first, second);
        }
        List<String> lines = wrap(title, width, textWidth);
        if (lines.size() <= 2) return lines;
        return List.of(lines.get(0), PixelArt.fit(String.join(" ", lines.subList(1, lines.size())), width, textWidth));
    }

    static int notches(long target) {
        return target >= 2 && target <= 12 ? (int) target : 0;
    }

    static String slotName(String slot) {
        return UnlockPopup.slotName(slot);
    }

    static void render(UiCanvas canvas, QuestBoardScreen.Card card, float x, float y, float width) {
        render(canvas, card, x, y, width, null, null);
    }

    static void render(UiCanvas canvas, QuestBoardScreen.Card card, float x, float y, float width, RerollLook reroll,
            String notice) {
        float p = P;
        float w = width;
        float h = HEIGHT * p;
        Color accent = color(QuestBoardScreen.slotAccent(card.slot()));
        PixelArt.pixelPanel(canvas, x, y, w, h, p, PixelArt.mix(accent, color(BACKGROUND_POPUP), 0.35f), 1f,
                PixelArt.SEE_THROUGH);
        float cx = x + w / 2;
        float inner = w - 2 * PAD * p;

        String name = slotName(card.slot());
        float nameWidth = PixelArt.outlinedInkWidth(name, 20);
        int pips = card.bankSize();
        float pipsWidth = pips > 0 ? pips * PIP * p + (pips - 1) * p : 0;
        float groupWidth = nameWidth + (pips > 0 ? 3 * p + pipsWidth : 0);
        float left = PixelArt.snap(cx - groupWidth / 2, p);
        PixelArt.outlinedText(canvas, name, left, y + 9 * p, 20, accent, 1f, HorizontalAlign.LEFT);
        for (int i = 0; i < pips; i++) {
            float px = left + nameWidth + 3 * p + i * (PIP + 1) * p;
            float py = y + 8 * p;
            canvas.fillRect(px - p, py - p, (PIP + 2) * p, (PIP + 2) * p, new Color(8, 6, 12, 150));
            canvas.fillRect(px, py, PIP * p, PIP * p, i < card.banked() ? accent : PixelArt.mix(accent, color(CONTROL_INPUT), 0.8f));
            if (i < card.banked()) canvas.fillRect(px, py, PIP * p, p, PixelArt.mix(accent, Color.WHITE, 0.5f));
        }
        Quest quest = card.quest();
        RerollLine line = quest == null || quest.rerollLeaf() == null ? null : rerollLine(reroll, quest.rerollLeaf());
        if (notice != null) {
            PixelArt.text(canvas, PixelArt.fit(notice, inner, 10), cx, y + 17 * p, 10, color(CONTROL_WARNING),
                    HorizontalAlign.CENTER);
        } else if (line != null) {
            rerollLineText(canvas, line, cx, y + 17 * p, inner, reroll == RerollLook.ARMED ? accent : color(TEXT_SECONDARY));
        } else {
            PixelArt.text(canvas, PixelArt.fit(card.timer(), inner, 10), cx, y + 17 * p, 10, color(TEXT_MUTED),
                    HorizontalAlign.CENTER);
        }
        if (reroll != null && quest != null) rerollButton(canvas, rerollBounds(x, y, w), reroll, accent);

        if (quest == null) {
            List<String> lines = wrap(card.emptyLine(), inner, text -> PixelArt.measure(text, 10));
            float firstY = y + (40 - (lines.size() - 1) * 3) * p;
            for (int i = 0; i < lines.size(); i++) {
                PixelArt.text(canvas, lines.get(i), cx, firstY + i * 6 * p, 10, color(TEXT_SECONDARY), HorizontalAlign.CENTER);
            }
            return;
        }

        List<Goal> goals = quest.goalsOrObjective();
        boolean either = goals.size() > 1 && !quest.completed();
        Columns columns = columns(x, w, p);
        float tileY = y + 22 * p;
        if (either) {
            tile(canvas, goalIcon(goals.get(0)), columns.leftX() + columns.leftWidth() / 2, tileY, accent);
            tile(canvas, goalIcon(goals.get(1)), columns.rightX() + columns.rightWidth() / 2, tileY, accent);
            PixelArt.text(canvas, "or", cx, tileY + TILE * p / 2, 10, color(TEXT_MUTED), HorizontalAlign.CENTER);
        } else {
            tile(canvas, tileIcon(quest.objective()), cx, tileY, accent);
        }

        List<String> title = titleLines(quest.title(), inner, text -> PixelArt.measure(text, 10));
        float titleY = y + (title.size() > 1 ? 49 : 51) * p;
        for (int i = 0; i < title.size(); i++) {
            PixelArt.text(canvas, title.get(i), cx, titleY + i * 6 * p, 10, color(TEXT_PRIMARY), HorizontalAlign.CENTER);
        }

        float gap = 3 * p;
        RewardLine reward = quest.reward() == null ? null : rewardLine(quest.reward().leaf(), quest.reward().xp(), inner,
                gap, text -> PixelArt.leafAmountWidth(text, 10, p), text -> PixelArt.outlinedInkWidth(text, 10));
        if (reward != null) {
            float rewardWidth = PixelArt.leafAmountWidth(reward.leaf(), 10, p)
                    + (reward.xp() == null ? 0 : gap + PixelArt.outlinedInkWidth(reward.xp(), 10));
            float rewardY = y + 61 * p;
            float after = PixelArt.leafAmount(canvas, reward.leaf(), PixelArt.snap(cx - rewardWidth / 2, p), rewardY, 10,
                    1f, p);
            if (reward.xp() != null) {
                PixelArt.outlinedText(canvas, reward.xp(), after + gap, rewardY, 10, color(TEXT_SECONDARY), 1f,
                        HorizontalAlign.LEFT);
            }
        }
        float barY = y + 67 * p;
        float barH = 9 * p;
        if (either) {
            bar(canvas, goals.get(0), columns.leftX(), barY, columns.leftWidth(), barH, accent);
            bar(canvas, goals.get(1), columns.rightX(), barY, columns.rightWidth(), barH, accent);
            return;
        }
        float barX = x + PAD * p;
        float barW = w - 2 * PAD * p;
        if (quest.completed()) {
            PixelArt.progressBar(canvas, barX, barY, barW, barH, p, 1f, color(CONTROL_SUCCESS), 1f, 0);
            barLabel(canvas, "Done", barX, barY, barW, barH);
            return;
        }
        bar(canvas, goals.getFirst(), barX, barY, barW, barH, accent);
    }

    private static void rerollLineText(UiCanvas canvas, RerollLine line, float cx, float y, float room, Color ink) {
        if (line.leaf() < 0) {
            PixelArt.text(canvas, PixelArt.fit(line.words(), room, 10), cx, y, 10, ink, HorizontalAlign.CENTER);
            return;
        }
        String amount = QuestBoardScreen.formatCount(line.leaf());
        float gap = 3 * P;
        float wordsWidth = PixelArt.measure(line.words(), 10);
        float amountWidth = PixelArt.leafAmountWidth(amount, 10, P);
        float left = PixelArt.snap(cx - (wordsWidth + gap + amountWidth) / 2, P);
        PixelArt.text(canvas, line.words(), left, y, 10, ink, HorizontalAlign.LEFT);
        PixelArt.leafAmount(canvas, amount, left + wordsWidth + gap, y, 10, 1f, P);
    }

    private static void rerollButton(UiCanvas canvas, UiBounds bounds, RerollLook look, Color accent) {
        float p = P;
        boolean lit = look == RerollLook.HOVERED || look == RerollLook.ARMED;
        Color fill = look == RerollLook.ARMED ? PixelArt.mix(accent, color(CONTROL_INPUT), 0.55f) : color(CONTROL_INPUT);
        canvas.fillRect(bounds.x() + p, bounds.y() + p, bounds.width() - 2 * p, bounds.height() - 2 * p, fill);
        PixelArt.pixelBorder(canvas, bounds.x(), bounds.y(), bounds.width(), bounds.height(), p,
                lit ? accent : PixelArt.mix(accent, color(CONTROL_INPUT), 0.5f));
        Color ink = switch (look) {
            case PENDING -> color(TEXT_MUTED);
            case ARMED -> color(TEXT_PRIMARY);
            case HOVERED -> PixelArt.mix(accent, Color.WHITE, 0.35f);
            case IDLE -> color(TEXT_SECONDARY);
        };
        float glyphX = bounds.x() + 2 * p;
        float glyphY = bounds.y() + 2 * p;
        for (int row = 0; row < REROLL_ARROW.length; row++) {
            for (int column = 0; column < REROLL_ARROW[row].length(); column++) {
                if (REROLL_ARROW[row].charAt(column) == '#') {
                    canvas.fillRect(glyphX + column * p, glyphY + row * p, p, p, ink);
                }
            }
        }
    }

    private static void tile(UiCanvas canvas, String icon, float centreX, float y, Color accent) {
        PixelArt.iconTile(canvas, icon, PixelArt.snap(centreX - TILE * P / 2, P), y, TILE * P, P, accent, 1f);
    }

    private static void bar(UiCanvas canvas, Goal goal, float x, float y, float width, float height, Color accent) {
        PixelArt.progressBar(canvas, x, y, width, height, P, QuestBoardScreen.progressRatio(goal), accent, 1f,
                notches(goal.target()));
        barLabel(canvas, QuestBoardScreen.progressLabel(goal), x, y, width, height);
    }

    private static void barLabel(UiCanvas canvas, String label, float x, float y, float width, float height) {
        PixelArt.outlinedText(canvas, PixelArt.fit(label, width - 4 * P, 10), x + width / 2, y + height / 2, 10,
                color(TEXT_PRIMARY), 1f, HorizontalAlign.CENTER);
    }
}
