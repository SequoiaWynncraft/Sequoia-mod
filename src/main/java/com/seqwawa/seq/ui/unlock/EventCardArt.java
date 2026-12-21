package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.ui.unlock.EventCard.Bar;
import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.util.ArrayList;
import java.util.List;

public final class EventCardArt {

    static final long EVENT_MS = 5_200;
    static final long LEAD_MS = 2_400;
    static final long FIRST_TICK_MS = 850;
    static final long SECOND_TICK_MS = 1_150;
    static final long SWEEP_MS = 500;
    static final long FLIGHT_MS = 520;
    static final long BURST_MS = 700;

    static final float P = UnlockOverlay.SMALL_PIXEL;
    static final int WIDTH = 176;
    static final int TWO_LINES = 41;
    static final int ONE_LINE = 39;
    static final float TOP = 6 * P;
    static final float NAME_Y = 13;
    static final float HERO_Y = 33;
    static final float LINE_Y = 55;
    static final float SECOND_Y = 70;
    static final float END_INSET = 28;
    private static final int SPARKS = 6;

    private EventCardArt() {}

    record Cue(long atMs, float pitch, boolean full) {}

    static long duration(EventCard card) {
        return card.leadIn() ? LEAD_MS : EVENT_MS;
    }

    static Cue cue(EventCard card, long atMs) {
        if (atMs == FIRST_TICK_MS) {
            Bar first = card.guild() != null ? card.guild() : card.you();
            return first == null ? null : new Cue(FIRST_TICK_MS, 0.9f, first.crossing());
        }
        boolean both = card.guild() != null && card.you() != null;
        return both && atMs == SECOND_TICK_MS ? new Cue(SECOND_TICK_MS, 1.3f, card.you().crossing()) : null;
    }

    static List<Cue> cues(EventCard card) {
        List<Cue> cues = new ArrayList<>(2);
        for (long at : new long[] {FIRST_TICK_MS, SECOND_TICK_MS}) {
            Cue cue = cue(card, at);
            if (cue != null) cues.add(cue);
        }
        return cues;
    }

    static float ratio(Bar bar, long tickMs, long elapsed) {
        if (elapsed >= tickMs) return bar.ratio(bar.to());
        return bar.ratio(bar.from()) * UnlockAnimation.progress(elapsed, tickMs - SWEEP_MS - 100, tickMs - 100);
    }

    static int height(EventCard card) {
        return card.guild() != null && card.you() != null ? TWO_LINES : ONE_LINE;
    }

    static float width(float screenWidth) {
        return PixelArt.snap(Math.min(WIDTH * P, Math.max(120 * P, screenWidth - 16 * P)), P);
    }

    private static final class Plan {
        EventCard card;
        float screenWidth;
        EventSky sky;
        Bar main;
        Bar second;
        long mainTick;
        float x;
        float w;
        float h;
        String name;
        String heroFrom;
        String heroTo;
        float heroFromWidth;
        float heroToWidth;
        String goal;
        String secondFrom;
        String secondTo;
        String secondGoal;
        float secondWidth;
        float secondGoalWidth;
        float[] marks = new float[0];
        int markCount;
        final float[] text = new float[24];
        int texts;
        UiImage icon;
        UiImage ring;
        UiImage emblem;
        UiImage flash;

        void plan(EventCard shown, float width) {
            card = shown;
            screenWidth = width;
            sky = EventSky.of(shown.look());
            main = shown.you() != null ? shown.you() : shown.guild();
            second = shown.you() != null ? shown.guild() : null;
            mainTick = second == null ? FIRST_TICK_MS : SECOND_TICK_MS;
            w = width(width);
            h = height(shown) * P;
            x = PixelArt.snap((width - w) / 2, P);
            name = PixelArt.fit(shown.name(), w - 24, 10);
            float title = PixelArt.measure(name, 10) / 2 + 6;
            texts = EventSky.keepClear(text, 0, -title, NAME_Y - 7, title, NAME_Y + 7);
            icon = PixelArt.asset(shown.icon());
            ring = shown.reward() == null ? null : PixelArt.asset("unlock_medal_ring_" + shown.reward().tier());
            emblem = shown.reward() == null ? null : PixelArt.asset(shown.reward().emblem());
            flash = PixelArt.asset("unlock_medal_ring_flash");
            if (main == null) return;
            heroFrom = UnlockPopup.formatCount(main.from());
            heroTo = UnlockPopup.formatCount(main.to());
            heroFromWidth = PixelArt.measure(heroFrom, 30);
            heroToWidth = PixelArt.measure(heroTo, 30);
            goal = main.end() > main.start() ? "/ " + UnlockPopup.formatCount(main.end()) : null;
            if (marks.length < main.marks().size()) marks = new float[main.marks().size()];
            markCount = 0;
            for (long mark : main.marks()) {
                float at = main.ratio(mark);
                if (at > 0 && (at < 1 || ring == null)) marks[markCount++] = at;
            }
            float half = w / 2;
            float hero = Math.max(heroFromWidth, heroToWidth) / 2;
            float beside = goal == null ? 0 : PixelArt.measure(goal, 10) + 5;
            texts = EventSky.keepClear(text, texts, -hero - 24, HERO_Y - 15, hero + beside + 8, HERO_Y + 13);
            texts = EventSky.keepClear(text, texts, END_INSET - half, LINE_Y - 5, half - END_INSET, LINE_Y + 5);
            texts = EventSky.keepClear(text, texts, END_INSET - half - 19, LINE_Y - 19, END_INSET - half + 19, LINE_Y + 19);
            texts = EventSky.keepClear(text, texts, half - END_INSET - 19, LINE_Y - 19, half - END_INSET + 19, LINE_Y + 19);
            if (second == null) return;
            secondFrom = UnlockPopup.formatCount(second.from());
            secondTo = UnlockPopup.formatCount(second.to());
            secondGoal = second.end() > second.start() ? "/ " + UnlockPopup.formatCount(second.end()) : null;
            secondWidth = Math.max(PixelArt.measure(secondFrom, 10), PixelArt.measure(secondTo, 10));
            secondGoalWidth = secondGoal == null ? 0 : PixelArt.measure(secondGoal, 10) + 4;
            float line = (11 + secondWidth + secondGoalWidth) / 2 + 6;
            texts = EventSky.keepClear(text, texts, -line, SECOND_Y - 7, line, SECOND_Y + 7);
        }
    }

    private static final Plan PLAN = new Plan();

    private static Plan plan(EventCard card, float screenWidth) {
        if (PLAN.card != card || PLAN.screenWidth != screenWidth) PLAN.plan(card, screenWidth);
        return PLAN;
    }

    static void draw(UiCanvas canvas, EventCard card, long elapsed, float screenWidth, boolean handsOver) {
        long total = duration(card);
        if (elapsed < 0 || elapsed >= total) return;
        Plan plan = plan(card, screenWidth);
        float shown = handsOver ? 1f : UnlockAnimation.fadeOut(elapsed, total, 400);
        float body = handsOver ? UnlockAnimation.fadeOut(elapsed, total, 260) : shown;
        float y = canvas.metrics().snap(TOP - (1 - UnlockAnimation.progress(elapsed, 0, 360)) * (plan.h + 16));
        plan.sky.panel(canvas, plan.x, y, plan.w, plan.h, elapsed, shown, 0, plan.text, plan.texts);
        if (plan.main != null && body > 0) body(canvas, plan, y, elapsed, body);
        EventSky.text(canvas, plan.sky.accent, shown, plan.name, plan.x + plan.w / 2, y + NAME_Y, 10, CENTER);
    }

    private static void body(UiCanvas canvas, Plan plan, float y, long elapsed, float a) {
        EventSky sky = plan.sky;
        Bar bar = plan.main;
        float x = plan.x;
        float mid = x + plan.w / 2;
        float lineY = y + LINE_Y;
        long since = elapsed - plan.mainTick;
        boolean ticked = since >= 0;
        boolean gained = bar.to() > bar.from();

        float iconX = x + END_INSET;
        float endX = x + plan.w - END_INSET;
        float left = iconX + 20;
        float right = plan.ring == null ? endX : endX - 15;
        float ratio = ratio(bar, plan.mainTick, elapsed);
        float landing = left + (right - left) * bar.ratio(bar.to());

        EventSky.glow(canvas, sky.accent, iconX, lineY, 24, 0.55f * a);
        if (plan.icon != null && plan.icon.width() <= 32) {
            float side = plan.icon.width() * P;
            canvas.drawImage(plan.icon, iconX - side / 2, lineY - side / 2, side, side, a);
        } else {
            EventSky.mark(canvas, Mark.STAR, iconX, lineY, 3, sky.accent.at(a));
        }

        if (gained && since >= -FLIGHT_MS && since < 0) {
            float flight = 1 + since / (float) FLIGHT_MS;
            float fromX = landing > mid ? x + plan.w * 0.08f : x + plan.w * 0.92f;
            sky.comet(canvas, fromX, y + 5, landing + (landing > mid ? -12 : 12), y + 4, landing, lineY,
                    flight * flight, a);
        }

        float head = sky.line(canvas, left, lineY, right - left, ratio, a);
        for (int i = 0; i < plan.markCount; i++) {
            boolean reached = ratio > 0 && plan.marks[i] <= ratio;
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, left + (right - left) * plan.marks[i], lineY, 1,
                    reached ? sky.accent2.at(a) : sky.white.at(MUTED * a));
        }

        boolean full = ratio >= 1;
        if (plan.ring != null) {
            if (full) EventSky.glow(canvas, sky.accent2, endX, lineY, 26, 0.7f * a);
            EventSky.medal(canvas, plan.ring, plan.emblem, endX, lineY, 1, full ? a : 0.82f * a);
        } else if (bar.end() > bar.start() || full) {
            EventSky.mark(canvas, full ? Mark.STAR : Mark.HOLLOW, endX, lineY, 1,
                    full ? sky.accent2.at(a) : sky.white.at(MUTED * a));
        }

        if (ticked && gained && since < BURST_MS) burst(canvas, plan, head, lineY, endX, since, full, a);

        float lift = ticked && gained && since < 320 ? bump(since / 320f) * 3 : 0;
        float lit = ticked && gained && since < 700 ? 1 - since / 700f : 0;
        String hero = ticked ? plan.heroTo : plan.heroFrom;
        if (lit > 0) EventSky.glow(canvas, sky.accent, mid, y + HERO_Y, 30, 0.5f * lit * a);
        EventSky.text(canvas, sky.white, a, hero, mid, y + HERO_Y - lift, 30, CENTER);
        if (lit > 0) EventSky.text(canvas, sky.accent2, lit * a, hero, mid, y + HERO_Y - lift, 30, CENTER);
        float heroWidth = ticked ? plan.heroToWidth : plan.heroFromWidth;
        EventSky.text(canvas, sky.white, MUTED * a, plan.goal, mid + heroWidth / 2 + 5, y + HERO_Y + 7, 10, LEFT);
        if (plan.card.you() == null) {
            EventSky.mark(canvas, Mark.BANNER, mid - heroWidth / 2 - 13, y + HERO_Y, 2, sky.accent2.at(0.8f * a));
        }

        if (plan.second != null) second(canvas, plan, mid, y + SECOND_Y, elapsed - FIRST_TICK_MS, a);
    }

    private static void second(UiCanvas canvas, Plan plan, float mid, float cy, long since, float a) {
        EventSky sky = plan.sky;
        boolean ticked = since >= 0;
        float lit = ticked && plan.second.to() > plan.second.from() && since < 600 ? 1 - since / 600f : 0;
        float x = mid - (11 + plan.secondWidth + plan.secondGoalWidth) / 2;
        EventSky.mark(canvas, Mark.BANNER, x + 3.5f, cy, 1, sky.accent2.at(0.8f * a));
        String count = ticked ? plan.secondTo : plan.secondFrom;
        EventSky.text(canvas, sky.white, EventSky.BODY * a, count, x + 11, cy, 10, LEFT);
        if (lit > 0) EventSky.text(canvas, sky.accent2, lit * a, count, x + 11, cy, 10, LEFT);
        EventSky.text(canvas, sky.white, MUTED * 0.8f * a, plan.secondGoal, x + 11 + plan.secondWidth + 4, cy, 10, LEFT);
    }

    private static float bump(float t) {
        return t < 0.3f ? t / 0.3f : 1 - (t - 0.3f) / 0.7f;
    }

    private static void burst(UiCanvas canvas, Plan plan, float head, float lineY, float endX, long since, boolean full,
            float a) {
        EventSky sky = plan.sky;
        float t = since / (float) BURST_MS;
        float fade = 1 - t;
        float spread = UnlockAnimation.progress(since, 0, BURST_MS);
        EventSky.glow(canvas, sky.accent2, head, lineY, 7 + 14 * spread, fade * a);
        canvas.fillRect(head - 2, lineY - 2, 4, 4, sky.white.at(fade * fade * a));
        for (int i = 0; i < SPARKS; i++) {
            double angle = -Math.PI * (0.12 + 0.76 * i / (SPARKS - 1));
            float reach = (9 + 5 * (i % 2)) * spread;
            float sx = head + (float) Math.cos(angle) * reach * 1.5f;
            float sy = lineY + (float) Math.sin(angle) * reach + 4 * t * t;
            canvas.fillRect(canvas.metrics().snap(sx), canvas.metrics().snap(sy), 1, 1,
                    (i % 2 == 0 ? sky.white : sky.star).at(fade * a));
        }
        if (!full || plan.ring == null) return;
        if (since < 260 && plan.flash != null) {
            canvas.drawImage(plan.flash, endX - 16, lineY - 16, 32, 32, (1 - since / 260f) * a);
        }
        canvas.strokeCircle(endX, lineY, 16 + 18 * spread, 0.5f + 1.5f * fade, sky.accent2.at(fade * a));
    }
}
