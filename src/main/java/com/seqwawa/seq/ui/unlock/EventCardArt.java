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
    static final long CRACK_MS = 90;
    static final long OPEN_MS = 560;
    static final long SCATTER_MS = 900;
    static final long CLOSE_MS = 560;

    static final float TWO_LINES = 84;
    static final float ONE_LINE = 74;
    static final float NAME_Y = 14;
    static final float HERO_Y = 37;
    static final float SECOND_Y = 62;
    static final float BEAD = 0.78f;
    static final float WIDER = 1.22f;
    static final float DEEPER = 1.32f;
    private static final int SPARKS = 6;
    private static final int SCATTERED = 30;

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

    static float depth(EventCard card) {
        return card.guild() != null && card.you() != null ? TWO_LINES : ONE_LINE;
    }

    static float half(float screenWidth) {
        return Math.max(Math.min(130, screenWidth / 2 - 8), Math.min(200, screenWidth * 0.275f));
    }

    static float push(long elapsed) {
        if (elapsed <= CRACK_MS) return 0;
        if (elapsed >= OPEN_MS) return 1;
        float back = (elapsed - CRACK_MS) / (float) (OPEN_MS - CRACK_MS) - 1;
        return 1 + 3.4f * back * back * back + 2.4f * back * back;
    }

    static float bottomAt(float screenWidth, float depth, float half, float x) {
        return depth * DEEPER * EventLight.dip((x - screenWidth / 2) / (half * WIDER));
    }

    private static final class Plan {
        EventCard card;
        float screenWidth;
        EventSky sky;
        Bar main;
        Bar second;
        long mainTick;
        float cx;
        float half;
        float depth;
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
        final float[] text = new float[16];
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
            half = half(width);
            depth = depth(shown);
            name = PixelArt.fit(shown.name(), half, 10);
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
            float hero = Math.max(heroFromWidth, heroToWidth) / 2;
            float beside = goal == null ? 0 : PixelArt.measure(goal, 10) + 6;
            texts = EventSky.keepClear(text, texts, -hero - 22, HERO_Y - 15, hero + beside + 8, HERO_Y + 13);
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

    private static float arrive(long elapsed, long from) {
        return UnlockAnimation.smooth(elapsed, from, from + 240);
    }

    private static float rise(long elapsed, long from) {
        return (1 - UnlockAnimation.progress(elapsed, from, from + 300)) * 6;
    }

    static void draw(UiCanvas canvas, EventCard card, long elapsed, float screenWidth, boolean handsOver) {
        long total = duration(card);
        if (elapsed < 0 || elapsed >= total) return;
        Plan plan = plan(card, screenWidth);
        EventSky sky = plan.sky;
        float closing = handsOver ? 0 : UnlockAnimation.smooth(elapsed, total - CLOSE_MS, total - 80);
        float shown = handsOver ? 1f : UnlockAnimation.fadeOut(elapsed, total, 90);
        float body = 1 - UnlockAnimation.smooth(elapsed, total - CLOSE_MS - 140, total - CLOSE_MS + 60);
        float widen = UnlockAnimation.progress(elapsed, 0, 260);
        float wide = (0.4f + 0.6f * widen) * (1 - 0.45f * closing);
        float reach = push(elapsed) * (1 - closing * closing);
        float stir = 1 + 1.8f * (1 - UnlockAnimation.smooth(elapsed, 250, 1_100)) + 1.6f * closing;
        float light = 1.6f - 1.1f * UnlockAnimation.smooth(elapsed, 300, 1_300) + 1.0f * closing;
        float out = UnlockAnimation.smooth(elapsed, 350, 1_150) * (1 - UnlockAnimation.smooth(elapsed, total - 760, total - 380));
        float seam = UnlockAnimation.smooth(elapsed, 0, 100) * (1 - UnlockAnimation.smooth(elapsed, 280, 760))
                + (handsOver ? 0 : UnlockAnimation.smooth(elapsed, total - 320, total - 110));
        float breakHalf = plan.half * WIDER;
        float breakDepth = plan.depth * DEEPER;

        sky.breach(canvas, plan.cx, breakHalf, breakDepth, wide, reach, stir, elapsed, shown, light, out, 0, 0, plan.text,
                plan.texts);
        sky.seam(canvas, plan.cx, breakHalf * wide * 0.9f, seam * shown);
        scatter(canvas, plan, elapsed, shown);
        float swell = UnlockAnimation.smooth(elapsed, 240, 500) * (1 - 0.8f * UnlockAnimation.smooth(elapsed, 500, 950));
        EventLight.glow(canvas, sky.accent, plan.cx, HERO_Y, 44 + 30 * swell, 28 + 16 * swell, 0.75f * swell * body * shown);
        if (plan.main != null && body > 0) body(canvas, plan, elapsed, body * shown);
        EventSky.text(canvas, sky.accent, (handsOver ? 1f : body) * shown * arrive(elapsed, 430), plan.name, plan.cx,
                NAME_Y - rise(elapsed, 430), 10, CENTER);
    }

    private static void scatter(UiCanvas canvas, Plan plan, long elapsed, float a) {
        if (elapsed < 300 || elapsed >= 300 + 260 + SCATTER_MS) return;
        for (int i = 0; i < SCATTERED; i++) {
            long since = elapsed - 300 - (long) (spread(i, 0.7548f) * 260);
            if (since < 0 || since >= SCATTER_MS) continue;
            float t = since / (float) SCATTER_MS;
            float out = UnlockAnimation.progress(since, 0, SCATTER_MS);
            float fade = (1 - t) * (1 - t) * a;
            float s = spread(i, 0.61803f) * 1.7f - 0.85f;
            float reach = (6 + 38 * spread(i, 0.38197f)) * out;
            float x = plan.cx + s * plan.half * WIDER + s * reach * 1.3f;
            float y = plan.depth * DEEPER * EventLight.dip(s) + reach * (0.5f + 0.5f * (1 - Math.abs(s))) + 10 * t * t;
            if (i % 5 == 0) {
                EventLight.glow(canvas, plan.sky.accent, x, y, 12 + 10 * out, 7 + 5 * out, 0.4f * fade);
            } else if (i % 5 == 1) {
                EventLight.sparkle(canvas, plan.sky.star, x, y, 6f, fade);
            } else {
                EventLight.glow(canvas, plan.sky.star, x, y, 2f + (i % 3) * 0.6f, fade);
            }
        }
    }

    private static float spread(int index, float step) {
        float value = (index + 1) * step;
        return value - (float) Math.floor(value);
    }

    private static void body(UiCanvas canvas, Plan plan, long elapsed, float a) {
        EventSky sky = plan.sky;
        Bar bar = plan.main;
        float mid = plan.cx;
        float half = plan.half;
        float depth = plan.depth;
        long since = elapsed - plan.mainTick;
        boolean ticked = since >= 0;
        boolean gained = bar.to() > bar.from();

        float edge = a * arrive(elapsed, 420);
        float ratio = ratio(bar, plan.mainTick, elapsed);
        float lit = -BEAD + 2 * BEAD * ratio;
        float landing = -BEAD + 2 * BEAD * bar.ratio(bar.to());
        float headX = mid + lit * half;
        float headY = depth * EventLight.dip(lit);
        float landX = mid + landing * half;
        float landY = depth * EventLight.dip(landing);

        if (gained && since >= -FLIGHT_MS && since < 0) {
            float flight = 1 + since / (float) FLIGHT_MS;
            float side = landing > 0 ? -1 : 1;
            EventLight.comet(canvas, sky.star, sky.white, mid + side * half * 0.62f, 7, landX + side * half * 0.2f, 5, landX,
                    landY, flight * flight, a);
        }

        sky.arc(canvas, mid, half, depth, -BEAD, BEAD, sky.white, 0.22f * edge);
        if (ratio > 0) {
            sky.arc(canvas, mid, half, depth, -BEAD, lit, sky.accent2, edge);
            EventLight.glow(canvas, sky.accent2, headX, headY, 8, 0.9f * edge);
            EventLight.glow(canvas, sky.white, headX, headY, 2.6f, edge);
        }
        for (int i = 0; i < plan.markCount; i++) {
            float at = -BEAD + 2 * BEAD * plan.marks[i];
            boolean reached = ratio > 0 && plan.marks[i] <= ratio;
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, mid + at * half, depth * EventLight.dip(at), 1,
                    reached ? sky.accent2.at(edge) : sky.white.at(MUTED * edge));
        }

        float beadY = depth * EventLight.dip(BEAD);
        float orbX = mid - BEAD * half;
        EventLight.glow(canvas, sky.accent, orbX, beadY, 26, 0.6f * edge);
        if (plan.icon != null && plan.icon.width() <= 32) {
            EventLight.sprite(canvas, plan.icon, orbX, beadY, 2, edge);
        } else {
            EventSky.mark(canvas, Mark.STAR, orbX, beadY, 3, sky.accent.at(edge));
        }
        boolean full = ratio >= 1;
        float endX = mid + BEAD * half;
        if (plan.ring != null) {
            if (full) EventLight.glow(canvas, sky.accent2, endX, beadY, 30, 0.8f * edge);
            EventLight.medal(canvas, plan.ring, plan.emblem, endX, beadY, 1, full ? edge : 0.88f * edge);
        } else if (bar.end() > bar.start() || full) {
            EventSky.mark(canvas, full ? Mark.STAR : Mark.HOLLOW, endX, beadY, 1,
                    full ? sky.accent2.at(edge) : sky.white.at(MUTED * edge));
        }

        if (ticked && gained && since < BURST_MS) burst(canvas, plan, headX, headY, endX, beadY, since, full, a);

        float hero = a * arrive(elapsed, 500);
        float lift = rise(elapsed, 500) + (ticked && gained && since < 320 ? bump(since / 320f) * 4 : 0);
        float flash = ticked && gained && since < 700 ? 1 - since / 700f : 0;
        String count = ticked ? plan.heroTo : plan.heroFrom;
        float heroWidth = ticked ? plan.heroToWidth : plan.heroFromWidth;
        EventLight.glow(canvas, sky.accent, mid, HERO_Y, heroWidth / 2 + 30, 24, (0.16f + 0.5f * flash) * hero);
        EventSky.text(canvas, sky.white, hero, count, mid, HERO_Y - lift, 30, CENTER);
        if (flash > 0) EventSky.text(canvas, sky.accent2, flash * hero, count, mid, HERO_Y - lift, 30, CENTER);
        EventSky.text(canvas, sky.white, MUTED * hero, plan.goal, mid + heroWidth / 2 + 5, HERO_Y + 7 - rise(elapsed, 500), 10,
                LEFT);
        if (plan.card.you() == null) {
            EventSky.mark(canvas, Mark.BANNER, mid - heroWidth / 2 - 13, HERO_Y - rise(elapsed, 500), 2,
                    sky.accent2.at(0.8f * hero));
        }
        if (plan.second != null) second(canvas, plan, mid, elapsed, a * arrive(elapsed, 580));
    }

    private static void second(UiCanvas canvas, Plan plan, float mid, long elapsed, float a) {
        EventSky sky = plan.sky;
        long since = elapsed - FIRST_TICK_MS;
        boolean ticked = since >= 0;
        float cy = SECOND_Y - rise(elapsed, 580);
        float flash = ticked && plan.second.to() > plan.second.from() && since < 600 ? 1 - since / 600f : 0;
        float x = mid - (11 + plan.secondWidth + plan.secondGoalWidth) / 2;
        EventSky.mark(canvas, Mark.BANNER, x + 3.5f, cy, 1, sky.accent2.at(0.8f * a));
        String count = ticked ? plan.secondTo : plan.secondFrom;
        EventSky.text(canvas, sky.white, EventSky.BODY * a, count, x + 11, cy, 10, LEFT);
        if (flash > 0) EventSky.text(canvas, sky.accent2, flash * a, count, x + 11, cy, 10, LEFT);
        EventSky.text(canvas, sky.white, MUTED * 0.8f * a, plan.secondGoal, x + 11 + plan.secondWidth + 4, cy, 10, LEFT);
    }

    private static float bump(float t) {
        return t < 0.3f ? t / 0.3f : 1 - (t - 0.3f) / 0.7f;
    }

    private static void burst(UiCanvas canvas, Plan plan, float headX, float headY, float endX, float endY, long since,
            boolean full, float a) {
        EventSky sky = plan.sky;
        float t = since / (float) BURST_MS;
        float fade = 1 - t;
        float out = UnlockAnimation.progress(since, 0, BURST_MS);
        EventLight.glow(canvas, sky.accent2, headX, headY, 12 + 22 * out, fade * a);
        EventLight.sparkle(canvas, sky.white, headX, headY, 10 + 12 * out, fade * fade * a);
        for (int i = 0; i < SPARKS; i++) {
            double angle = Math.PI * (0.1 + 0.8 * i / (SPARKS - 1));
            float reach = (12 + 8 * (i % 2)) * out;
            EventLight.glow(canvas, i % 2 == 0 ? sky.white : sky.star, headX + (float) Math.cos(angle) * reach * 1.4f,
                    headY + (float) Math.sin(angle) * reach + 6 * t * t, 1.8f, fade * a);
        }
        if (!full || plan.ring == null) return;
        if (since < 260 && plan.flash != null) EventLight.sprite(canvas, plan.flash, endX, endY, 1, (1 - since / 260f) * a);
        canvas.strokeCircle(endX, endY, 16 + 20 * out, 0.5f + 1.5f * fade, sky.accent2.at(fade * a));
        EventLight.glow(canvas, sky.white, endX, endY, 24, fade * fade * a);
    }
}
