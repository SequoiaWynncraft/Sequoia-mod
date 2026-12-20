package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.TEXT_PRIMARY;
import static com.seqwawa.seq.ui.unlock.PixelArt.*;

import com.seqwawa.seq.ui.unlock.EventCard.Bar;
import com.seqwawa.seq.ui.unlock.EventCard.Look;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

public final class EventCardArt {

    static final long EVENT_MS = 5_200;
    static final long LEAD_MS = 2_400;
    static final long FIRST_TICK_MS = 850;
    static final long SECOND_TICK_MS = 1_150;
    static final long SWEEP_MS = 500;
    static final long ROLL_MS = 160;
    static final long BURST_MS = 700;

    static final float P = UnlockOverlay.SMALL_PIXEL;
    static final int WIDTH = 176;
    static final int ROW = 20;
    static final int CAPTION = 6;
    public static final int BAR = 7;
    private static final int SPARKS = 7;

    private EventCardArt() {}

    record Cue(long atMs, float pitch, boolean full) {}

    record Row(String label, Bar bar, long tickMs) {}

    static long duration(EventCard card) {
        return card.leadIn() ? LEAD_MS : EVENT_MS;
    }

    static List<Row> rows(EventCard card) {
        List<Row> rows = new ArrayList<>(2);
        if (card.guild() != null) rows.add(new Row("Guild", card.guild(), FIRST_TICK_MS));
        if (card.you() != null) rows.add(new Row("You", card.you(), rows.isEmpty() ? FIRST_TICK_MS : SECOND_TICK_MS));
        return rows;
    }

    static List<Cue> cues(EventCard card) {
        return rows(card).stream()
                .map(row -> new Cue(row.tickMs(), row.tickMs() == FIRST_TICK_MS ? 0.9f : 1.3f, row.bar().crossing()))
                .toList();
    }

    static long shown(Bar bar, long sinceTick) {
        return sinceTick >= ROLL_MS ? bar.to() : bar.from();
    }

    static float ratio(Bar bar, long tickMs, long elapsed) {
        if (elapsed >= tickMs) return bar.ratio(bar.to());
        return bar.ratio(bar.from()) * UnlockAnimation.progress(elapsed, tickMs - SWEEP_MS - 100, tickMs - 100);
    }

    static void draw(UiCanvas canvas, EventCard card, long elapsed, float screenWidth) {
        long total = duration(card);
        if (elapsed < 0 || elapsed >= total) return;
        float p = P;
        Look look = card.look();
        List<Row> rows = rows(card);
        float a = UnlockAnimation.fadeOut(elapsed, total, card.leadIn() ? 250 : 400);
        Row last = rows.isEmpty() ? null : rows.getLast();
        boolean captioned = last != null && last.bar().caption() != null;
        float w = snap(Math.min(WIDTH * p, Math.max(120 * p, screenWidth - 16 * p)), p);
        float h = height(card) * p;
        float x = snap((screenWidth - w) / 2, p);
        float y = snap(6 * p - UnlockAnimation.cardSlide(elapsed) * (h + 12 * p), p);

        panel(canvas, x, y, w, h, p, look, a);
        iconTile(canvas, card.icon(), x + 5 * p, y + 6 * p, 22 * p, p, look.accent(), a);

        float left = x + 32 * p;
        float right = x + w - 6 * p;
        float endsWidth = card.ends().isEmpty() ? 0 : measure(card.ends(), 10) + 4 * p;
        String name = fit(card.name(), right - left - endsWidth, 10);
        float nameEnd = left + outlinedInkWidth(name, 10) + 4 * p;
        stars(canvas, look, nameEnd, y + 4 * p, right - endsWidth - nameEnd, 8 * p, p, elapsed, a);
        UnlockOverlay.shine(canvas, x, y, w, h, p, elapsed, a);
        outlinedText(canvas, name, left, y + 8 * p, 10, look.accent(), a, HorizontalAlign.LEFT);
        text(canvas, card.ends(), right, y + 8 * p, 10, withAlpha(look.muted(), a), HorizontalAlign.RIGHT);

        if (!rows.isEmpty()) row(canvas, rows.getFirst(), look, left, right, y + 12 * p, elapsed, a);
        if (rows.size() > 1) row(canvas, rows.get(1), look, x + 6 * p, right, y + (12 + ROW) * p, elapsed, a);
        if (captioned) {
            caption(canvas, last, look, rows.size() > 1 ? x + 6 * p : left, right, y + h - 5 * p, elapsed, a);
        }
    }

    static int height(EventCard card) {
        List<Row> rows = rows(card);
        boolean captioned = !rows.isEmpty() && rows.getLast().bar().caption() != null;
        return 13 + Math.max(1, rows.size()) * ROW + (captioned ? CAPTION : 0);
    }

    private static void caption(UiCanvas canvas, Row row, Look look, float left, float right, float cy, long elapsed,
            float a) {
        float p = P;
        Bar bar = row.bar();
        boolean ticked = elapsed >= row.tickMs();
        float leafWidth = 0;
        if (bar.leaf() > 0) {
            String amount = "+" + UnlockPopup.formatCount(bar.leaf());
            leafWidth = leafAmountWidth(amount, 10, p) + 4 * p;
            leafAmount(canvas, amount, right - leafWidth + 4 * p, cy, 10, (bar.crossing() && !ticked ? 0.75f : 1f) * a, p);
        }
        Color ink = bar.crossing() && ticked ? look.accent() : look.muted();
        text(canvas, fit(caption(bar, ticked), right - left - leafWidth, 10), left, cy, 10, withAlpha(ink, a),
                HorizontalAlign.LEFT);
    }

    public static void stars(UiCanvas canvas, Look look, float x, float y, float w, float h, float p, long elapsed,
            float a) {
        if (w < 4 * p || h < 2 * p) return;
        int stars = Math.max(2, Math.min(40, Math.round(w * h / 420)));
        for (int i = 1; i <= stars; i++) {
            int phase = (int) ((elapsed / 380 + i * 2L) % 5);
            if (phase == 0) continue;
            float sx = x + snap(scatter(i, 1.7) * (w - p), p);
            float sy = y + snap(scatter(i, 9.2) * (h - p), p);
            canvas.fillRect(sx, sy, p, p, withAlpha(look.star(), (phase == 1 ? 0.35f : 0.7f) * a));
        }
    }

    private static float scatter(int index, double seed) {
        double value = Math.sin(index * 12.9898 + seed) * 43_758.5453;
        return (float) (value - Math.floor(value));
    }

    public static void panel(UiCanvas canvas, float x, float y, float w, float h, float p, Look look, float a) {
        canvas.fillRect(x + p, y + p, w - 2 * p, h - 2 * p, withAlpha(look.sky(), a));
        pixelBorder(canvas, x, y, w, h, p, withAlpha(look.accent(), a));
        canvas.fillRect(x + p, y + p, w - 2 * p, p, withAlpha(look.accent(), 0.42f * a));
        canvas.fillRect(x + p, y + 2 * p, w - 2 * p, p, withAlpha(look.accent(), 0.16f * a));
        canvas.fillRect(x + p, y + h - 2 * p, w - 2 * p, p, withAlpha(mix(look.accent(), Color.BLACK, 0.6f), 0.4f * a));
    }

    private static void row(UiCanvas canvas, Row row, Look look, float left, float right, float top, long elapsed,
            float a) {
        float p = P;
        Bar bar = row.bar();
        long sinceTick = elapsed - row.tickMs();
        boolean ticked = sinceTick >= 0;
        float cy = top + 5 * p;
        float small = cy + 2 * p;

        outlinedText(canvas, row.label(), left, small, 10, look.accentSecondary(), a, HorizontalAlign.LEFT);
        float cursor = left + outlinedInkWidth(row.label(), 10) + 3 * p;

        String before = UnlockPopup.formatCount(bar.from());
        String after = UnlockPopup.formatCount(bar.to());
        float countWidth = Math.max(outlinedInkWidth(before, 20), outlinedInkWidth(after, 20));
        roll(canvas, before, after, cursor, cy, countWidth, sinceTick, look, a);
        cursor += countWidth + 2 * p;

        String rest = (bar.end() > bar.start() ? "/ " + UnlockPopup.formatCount(bar.end()) + " " : "")
                + (bar.unit() == null ? "" : bar.unit());
        String gained = "+" + UnlockPopup.formatCount(Math.max(0, bar.to() - bar.from()));
        float gainedWidth = outlinedInkWidth(gained, 10) + 3 * p;
        String shownRest = fit(rest, right - cursor - gainedWidth, 10);
        text(canvas, shownRest, cursor, small, 10, withAlpha(look.muted(), a), HorizontalAlign.LEFT);
        cursor += measure(shownRest, 10) + 3 * p;

        if (ticked && bar.to() > bar.from()) {
            float pop = sinceTick < 90 ? -p : 0;
            float flash = sinceTick < 420 ? 1 - sinceTick / 420f : 0;
            outlinedText(canvas, gained, cursor, small + pop, 10, mix(look.accentSecondary(), Color.WHITE, flash), a,
                    HorizontalAlign.LEFT);
        }

        float by = top + 10 * p;
        float bh = BAR * p;
        float bw = right - left;
        float ratio = ratio(bar, row.tickMs(), elapsed);
        bar(canvas, bar, look, left, by, bw, bh, ratio, a);
        if (ticked && sinceTick < BURST_MS) burst(canvas, bar, look, left, by, bw, bh, ratio, sinceTick, a);
    }

    static String caption(Bar bar, boolean ticked) {
        if (bar.caption() == null) return null;
        return bar.crossing() ? (ticked ? "Unlocked: " : "Next: ") + bar.caption() : bar.caption();
    }

    public static void bar(UiCanvas canvas, Bar bar, Look look, float x, float y, float w, float h, float ratio,
            float a) {
        float p = P;
        progressBar(canvas, x, y, w, h, p, ratio, look.accent(), a);
        float inner = w - 2 * p;
        for (long mark : bar.marks()) {
            float mx = x + p + Math.min(inner - p, snap(inner * bar.ratio(mark), p));
            boolean reached = ratio > 0 && bar.ratio(mark) <= ratio;
            Color ink = reached ? mix(look.accentSecondary(), Color.WHITE, 0.5f) : look.accentSecondary();
            canvas.fillRect(mx, y - p, p, h + 2 * p, withAlpha(ink, (reached ? 1f : 0.75f) * a));
        }
    }

    private static void roll(UiCanvas canvas, String before, String after, float x, float cy, float width,
            long sinceTick, Look look, float a) {
        float p = P;
        Color ink = color(TEXT_PRIMARY);
        if (sinceTick < 0 || before.equals(after)) {
            outlinedText(canvas, before, x, cy, 20, ink, a, HorizontalAlign.LEFT);
            return;
        }
        if (sinceTick >= ROLL_MS) {
            float flash = sinceTick < 520 ? 1 - (sinceTick - ROLL_MS) / (520f - ROLL_MS) : 0;
            float pop = sinceTick < ROLL_MS + 90 ? -p : 0;
            outlinedText(canvas, after, x, cy + pop, 20, mix(ink, look.accent(), flash), a, HorizontalAlign.LEFT);
            return;
        }
        float t = UnlockAnimation.steps(sinceTick / (float) ROLL_MS, 4);
        float travel = 10 * p;
        canvas.save();
        canvas.scissor(x - p, cy - 5 * p, width + 3 * p, 10 * p);
        outlinedText(canvas, before, x, cy - t * travel, 20, ink, a, HorizontalAlign.LEFT);
        outlinedText(canvas, after, x, cy + (1 - t) * travel, 20, look.accent(), a, HorizontalAlign.LEFT);
        canvas.restore();
    }

    private static void burst(UiCanvas canvas, Bar bar, Look look, float x, float y, float w, float h, float ratio,
            long sinceTick, float a) {
        float p = P;
        float inner = w - 2 * p;
        float filled = barFill(inner, p, ratio);
        float t = sinceTick / (float) BURST_MS;
        float flash = sinceTick < 200 ? 1 - sinceTick / 200f : 0;
        boolean full = bar.crossing();
        if (flash > 0 && filled > 0) {
            canvas.fillRect(x + p, y + p, filled, h - 2 * p, withAlpha(Color.WHITE, (full ? 0.7f : 0.3f) * flash * a));
            float head = Math.max(x + p, x + p + filled - 2 * p);
            canvas.fillRect(head, y + p, Math.min(2 * p, filled), h - 2 * p, withAlpha(Color.WHITE, flash * a));
        }
        if (full && sinceTick < 320) pixelBorder(canvas, x, y, w, h, p, withAlpha(Color.WHITE, (1 - sinceTick / 320f) * a));

        float headX = x + p + filled;
        float headY = y + h / 2;
        float reach = (full ? 15 : 8) * p;
        float distance = UnlockAnimation.steps(1 - (1 - t) * (1 - t), 8) * reach;
        float fade = 1 - t * t;
        if (!full) {
            for (int i = 0; i < 5; i++) {
                float sx = snap(headX + distance * (0.4f + 0.15f * i), p);
                if (sx > x + w - 2 * p) continue;
                canvas.fillRect(sx, y + (1 + 2 * (i % 3)) * p, p, p,
                        withAlpha(i % 2 == 0 ? Color.WHITE : look.accentSecondary(), fade * a));
            }
            return;
        }
        for (int i = 0; i < SPARKS; i++) {
            double angle = -Math.PI * (0.08 + 0.84 * i / (SPARKS - 1));
            float sx = snap(headX + (float) Math.cos(angle) * distance * (full ? 1.5f : 1f), p);
            float sy = snap(headY + (float) Math.sin(angle) * distance + 5 * p * t * t, p);
            Color ink = i % 2 == 0 ? Color.WHITE : look.accentSecondary();
            canvas.fillRect(sx, sy, p, p, withAlpha(ink, fade * a));
        }
        int step = t < 0.35f ? 2 : t < 0.7f ? 1 : 0;
        for (int i = 0; i < 5; i++) {
            double angle = -Math.PI * (0.1 + 0.8 * i / 4);
            float sx = snap(headX + (float) Math.cos(angle) * distance * 1.9f - 3.5f * p, p);
            float sy = snap(headY + (float) Math.sin(angle) * distance * 1.1f - 3.5f * p, p);
            sprite(canvas, "unlock_sparkle_" + step, sx, sy, 7, p, fade * a);
        }
    }
}
