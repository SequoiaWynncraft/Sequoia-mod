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
    static final long OPEN_MS = 520;
    static final long LAND_MS = 240;
    static final long LEAVE_MS = 380;

    static final float ICON_Y = 22;
    static final float HERO_Y = 52;
    static final float LINE_Y = 72;
    static final float LINE_HALF = 104;
    static final float SECOND_Y = 90;
    static final float DEPTH = 98;
    static final float HALF = 130;
    static final float VEIL_Y = 62;
    static final float VEIL_TALL = 150;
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

    static float veilWide(float screenWidth) {
        return Math.max(200, Math.min(300, screenWidth * 0.44f));
    }

    static int landing(long since, int target) {
        if (since < 0) return 0;
        if (since < 70) return 1;
        return since < 160 ? target + 1 : target;
    }

    private static final class Plan {
        EventCard card;
        float screenWidth;
        EventSky sky;
        Bar main;
        Bar second;
        long mainTick;
        float cx;
        String name;
        float nameWidth;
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
        float rowWidth;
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
            cx = width / 2;
            icon = PixelArt.asset(shown.icon());
            ring = shown.reward() == null ? null : PixelArt.asset("unlock_medal_ring_" + shown.reward().tier());
            emblem = shown.reward() == null ? null : PixelArt.asset(shown.reward().emblem());
            flash = PixelArt.asset("unlock_medal_ring_flash");
            texts = EventSky.keepClear(text, 0, -22, 2, 22, ICON_Y + 20);
            texts = EventSky.keepClear(text, texts, -LINE_HALF - 6, LINE_Y - 6, LINE_HALF + 30, LINE_Y + 6);
            texts = EventSky.keepClear(text, texts, LINE_HALF - 8, LINE_Y - 19, LINE_HALF + 30, LINE_Y + 19);
            if (second != null) {
                secondFrom = UnlockPopup.formatCount(second.from());
                secondTo = UnlockPopup.formatCount(second.to());
                secondGoal = second.end() > second.start() ? "/ " + UnlockPopup.formatCount(second.end()) : null;
                secondWidth = Math.max(PixelArt.measure(secondFrom, 10), PixelArt.measure(secondTo, 10));
                secondGoalWidth = secondGoal == null ? 0 : PixelArt.measure(secondGoal, 10) + 4;
            }
            float counted = second == null ? 0 : 12 + 11 + secondWidth + secondGoalWidth;
            name = PixelArt.fit(shown.name(), 2 * HALF - counted, 10);
            nameWidth = PixelArt.measure(name, 10);
            rowWidth = nameWidth + counted;
            texts = EventSky.keepClear(text, texts, -rowWidth / 2 - 6, SECOND_Y - 7, rowWidth / 2 + 6, SECOND_Y + 7);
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
            float hero = Math.max(heroFromWidth, heroToWidth) / 2;
            float beside = goal == null ? 0 : PixelArt.measure(goal, 10) + 6;
            texts = EventSky.keepClear(text, texts, -hero - 22, HERO_Y - 15, hero + beside + 8, HERO_Y + 13);
        }
    }

    private static final Plan PLAN = new Plan();

    private static Plan plan(EventCard card, float screenWidth) {
        if (PLAN.card != card || PLAN.screenWidth != screenWidth) PLAN.plan(card, screenWidth);
        return PLAN;
    }

    private static float arrive(long elapsed, long from) {
        return UnlockAnimation.smooth(elapsed, from, from + 240);
    }

    private static float rise(long elapsed, long from) {
        return (1 - UnlockAnimation.progress(elapsed, from, from + 300)) * 5;
    }

    static void draw(UiCanvas canvas, EventCard card, long elapsed, float screenWidth, boolean handsOver) {
        long total = duration(card);
        if (elapsed < 0 || elapsed >= total) return;
        Plan plan = plan(card, screenWidth);
        EventSky sky = plan.sky;
        float mid = plan.cx;
        float leave = handsOver ? 0 : UnlockAnimation.smooth(elapsed, total - LEAVE_MS, total);
        float open = UnlockAnimation.progress(elapsed, 0, OPEN_MS);
        float veil = UnlockAnimation.smooth(elapsed, 0, 140) * (1 - leave);
        float grown = 0.45f + 0.55f * open;
        float veilY = ICON_Y + (VEIL_Y - ICON_Y) * open;
        float spin = (1 - open) * 360;
        float stir = UnlockAnimation.smooth(elapsed, 0, 160) * (1 - UnlockAnimation.smooth(elapsed, 260, 1_000));
        float out = UnlockAnimation.smooth(elapsed, 220, 1_000)
                * (handsOver ? 1 : 1 - UnlockAnimation.smooth(elapsed, total - LEAVE_MS - 140, total - LEAVE_MS + 120));
        sky.night(canvas, mid, veilY, veilWide(screenWidth) * grown, VEIL_TALL * grown, ICON_Y, spin, stir, elapsed, veil, out, 0,
                plan.text, plan.texts);
        float swirl = UnlockAnimation.smooth(elapsed, 60, 220) * (1 - UnlockAnimation.smooth(elapsed, 220, 640));
        EventLight.nebula(canvas, mid, ICON_Y, 60 + 110 * open, 40 + 70 * open, -2 * spin, sky.accent2.at(0.34f * swirl));
        EventLight.flare(canvas, sky, mid, ICON_Y, 36, 8, elapsed - 120, 420, 1f);

        float body = 1 - UnlockAnimation.smooth(elapsed, total - LEAVE_MS - 60, total - LEAVE_MS + 180);
        if (body <= 0) return;
        long landed = elapsed - LAND_MS;
        int pixel = landing(landed, 2);
        EventLight.glow(canvas, sky.accent, mid, ICON_Y, 24, 0.5f * body * arrive(elapsed, LAND_MS));
        if (pixel > 0 && plan.icon != null && plan.icon.width() <= 32) {
            EventLight.sprite(canvas, plan.icon, mid, ICON_Y, pixel, body);
        } else if (pixel > 0) {
            EventSky.mark(canvas, Mark.STAR, mid, ICON_Y, pixel + 1, sky.accent.at(body));
        }
        if (landed >= 0 && landed < 220) EventLight.glow(canvas, sky.white, mid, ICON_Y, 26, (1 - landed / 220f) * body);
        if (plan.main != null) body(canvas, plan, elapsed, total, body);
        second(canvas, plan, mid, elapsed, body * arrive(elapsed, 480));
    }

    private static void body(UiCanvas canvas, Plan plan, long elapsed, long total, float a) {
        EventSky sky = plan.sky;
        Bar bar = plan.main;
        float mid = plan.cx;
        long since = elapsed - plan.mainTick;
        boolean ticked = since >= 0;
        boolean gained = bar.to() > bar.from();

        float drawn = UnlockAnimation.progress(elapsed, 360, 700)
                * (1 - UnlockAnimation.smooth(elapsed, total - LEAVE_MS - 60, total - LEAVE_MS + 160));
        float half = LINE_HALF * drawn;
        float line = a * arrive(elapsed, 360);
        float ratio = ratio(bar, plan.mainTick, elapsed);
        float left = mid - LINE_HALF;
        float landX = left + 2 * LINE_HALF * bar.ratio(bar.to());

        if (gained && since >= -FLIGHT_MS && since < 0) {
            float flight = 1 + since / (float) FLIGHT_MS;
            float side = landX > mid ? -1 : 1;
            EventLight.comet(canvas, sky.star, sky.white, mid + side * 120, 8, landX + side * 40, 8, landX, LINE_Y,
                    flight * flight, a);
        }

        sky.beam(canvas, mid, LINE_Y, half, sky.white, 0.3f * line);
        float head = drawn >= 1 ? sky.shine(canvas, mid, LINE_Y, LINE_HALF, ratio, line) : left;
        for (int i = 0; i < plan.markCount && drawn >= 1; i++) {
            boolean reached = ratio > 0 && plan.marks[i] <= ratio;
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, left + 2 * LINE_HALF * plan.marks[i], LINE_Y, 1,
                    reached ? sky.accent2.at(line) : sky.white.at(MUTED * line));
        }

        boolean full = ratio >= 1;
        float endX = mid + LINE_HALF + 10;
        float reward = a * arrive(elapsed, 460);
        if (plan.ring != null) {
            if (full) EventLight.glow(canvas, sky.accent2, endX, LINE_Y, 28, 0.7f * reward);
            EventLight.medal(canvas, plan.ring, plan.emblem, endX, LINE_Y, 1, full ? reward : 0.85f * reward);
        } else if (bar.end() > bar.start() || full) {
            EventSky.mark(canvas, full ? Mark.STAR : Mark.HOLLOW, mid + LINE_HALF, LINE_Y, 1,
                    full ? sky.accent2.at(reward) : sky.white.at(MUTED * reward));
        }

        if (ticked && gained && since < BURST_MS) burst(canvas, plan, head, endX, since, full, a);
        if (head - left > 30) sky.glint(canvas, left, head, LINE_Y, since - 900, 600, line);

        float hero = a * arrive(elapsed, 330);
        float lift = rise(elapsed, 330) + (ticked && gained && since < 320 ? bump(since / 320f) * 4 : 0);
        float flash = ticked && gained && since < 700 ? 1 - since / 700f : 0;
        String count = ticked ? plan.heroTo : plan.heroFrom;
        float heroWidth = ticked ? plan.heroToWidth : plan.heroFromWidth;
        if (flash > 0) EventLight.glow(canvas, sky.accent, mid, HERO_Y, heroWidth / 2 + 28, 22, 0.45f * flash * hero);
        EventSky.text(canvas, sky.white, hero, count, mid, HERO_Y - lift, 30, CENTER);
        if (flash > 0) EventSky.text(canvas, sky.accent2, flash * hero, count, mid, HERO_Y - lift, 30, CENTER);
        EventSky.text(canvas, sky.white, MUTED * hero, plan.goal, mid + heroWidth / 2 + 5, HERO_Y + 7 - rise(elapsed, 330), 10,
                LEFT);
        if (plan.card.you() == null) {
            EventSky.mark(canvas, Mark.BANNER, mid - heroWidth / 2 - 13, HERO_Y - rise(elapsed, 330), 2,
                    sky.accent2.at(0.8f * hero));
        }
    }

    private static void second(UiCanvas canvas, Plan plan, float mid, long elapsed, float a) {
        EventSky sky = plan.sky;
        float cy = SECOND_Y - rise(elapsed, 480);
        float x = mid - plan.rowWidth / 2;
        EventSky.text(canvas, sky.accent, 0.9f * a, plan.name, x, cy, 10, LEFT);
        if (plan.second == null) return;
        long since = elapsed - FIRST_TICK_MS;
        boolean ticked = since >= 0;
        float flash = ticked && plan.second.to() > plan.second.from() && since < 600 ? 1 - since / 600f : 0;
        x += plan.nameWidth + 12;
        EventSky.mark(canvas, Mark.BANNER, x + 3.5f, cy, 1, sky.accent2.at(0.8f * a));
        String count = ticked ? plan.secondTo : plan.secondFrom;
        EventSky.text(canvas, sky.white, EventSky.BODY * a, count, x + 11, cy, 10, LEFT);
        if (flash > 0) EventSky.text(canvas, sky.accent2, flash * a, count, x + 11, cy, 10, LEFT);
        EventSky.text(canvas, sky.white, MUTED * a, plan.secondGoal, x + 11 + plan.secondWidth + 4, cy, 10, LEFT);
    }

    private static float bump(float t) {
        return t < 0.3f ? t / 0.3f : 1 - (t - 0.3f) / 0.7f;
    }

    private static void burst(UiCanvas canvas, Plan plan, float head, float endX, long since, boolean full, float a) {
        EventSky sky = plan.sky;
        float t = since / (float) BURST_MS;
        float fade = 1 - t;
        float out = UnlockAnimation.progress(since, 0, BURST_MS);
        EventLight.glow(canvas, sky.accent2, head, LINE_Y, 8 + 14 * out, 0.8f * fade * a);
        EventLight.sparkle(canvas, sky.white, head, LINE_Y, 8 + 12 * out, fade * fade * a);
        for (int i = 0; i < SPARKS; i++) {
            double angle = -Math.PI * (0.1 + 0.8 * i / (SPARKS - 1));
            float reach = (10 + 7 * (i % 2)) * out;
            EventLight.glow(canvas, i % 2 == 0 ? sky.white : sky.star, head + (float) Math.cos(angle) * reach * 1.4f,
                    LINE_Y + (float) Math.sin(angle) * reach + 5 * t * t, 1.6f, fade * a);
        }
        if (!full || plan.ring == null) return;
        if (since < 260 && plan.flash != null) EventLight.sprite(canvas, plan.flash, endX, LINE_Y, 1, (1 - since / 260f) * a);
        canvas.strokeCircle(endX, LINE_Y, 16 + 18 * out, 0.5f + fade, sky.accent2.at(fade * a));
    }
}
