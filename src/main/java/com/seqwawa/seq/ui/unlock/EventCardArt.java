package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.ui.unlock.EventCard.Bar;
import com.seqwawa.seq.ui.unlock.EventSky.Ink;
import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.awt.Color;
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
    static final long FALL_MS = 300;
    static final long SETTLE_MS = 560;
    static final long SCATTER_MS = 800;
    static final long LEAVE_MS = 440;

    static final float TWO_LINES = 98;
    static final float ONE_LINE = 86;
    static final float NAME_Y = 16;
    static final float HERO_Y = 43;
    static final float SECOND_Y = 73;
    static final float BEAD = 0.78f;
    static final float ORB = 26;
    static final float MEDAL = 30;
    private static final int SPARKS = 6;
    private static final int SCATTERED = 28;
    private static final Color SOOT = new Color(8, 6, 12);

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
        return Math.max(Math.min(150, screenWidth / 2 - 8), Math.min(250, screenWidth * 0.34f));
    }

    static float drop(long elapsed) {
        if (elapsed <= 0) return 0;
        if (elapsed < FALL_MS) {
            float fall = elapsed / (float) FALL_MS;
            return fall * fall;
        }
        if (elapsed >= SETTLE_MS) return 1;
        float settle = (elapsed - FALL_MS) / (float) (SETTLE_MS - FALL_MS);
        return 1 + 0.136f * (float) Math.sin(settle * Math.PI) * (1 - settle);
    }

    static float bottomAt(float screenWidth, float depth, float half, float x) {
        return depth * EventLight.dip((x - screenWidth / 2) / half);
    }

    static final class Medal {
        Ink metal;
        Ink dark;
        Ink shine;
        EventLight.Art art;
        UiImage sprite;

        void cast(String tier, String emblem) {
            Color colour = color(UnlockOverlay.tierToken(tier));
            metal = new Ink(colour);
            dark = new Ink(PixelArt.mix(colour, SOOT, 0.66f));
            shine = new Ink(PixelArt.mix(colour, Color.WHITE, 0.65f));
            art = EventLight.art(emblem);
            sprite = PixelArt.asset(emblem);
        }

        void draw(UiCanvas canvas, EventSky sky, float cx, float cy, float size, float a) {
            EventLight.medal(canvas, metal, dark, shine, sky.black, art, sprite, cx, cy, size, a);
        }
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
        EventLight.Art art;
        UiImage sprite;
        boolean rewarded;
        final Medal medal = new Medal();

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
            art = EventLight.art(shown.icon());
            sprite = PixelArt.asset(shown.icon());
            rewarded = shown.reward() != null;
            if (rewarded) medal.cast(shown.reward().tier(), shown.reward().emblem());
            if (main == null) return;
            heroFrom = UnlockPopup.formatCount(main.from());
            heroTo = UnlockPopup.formatCount(main.to());
            heroFromWidth = PixelArt.measure(heroFrom, 40);
            heroToWidth = PixelArt.measure(heroTo, 40);
            goal = main.end() > main.start() ? "/ " + UnlockPopup.formatCount(main.end()) : null;
            if (marks.length < main.marks().size()) marks = new float[main.marks().size()];
            markCount = 0;
            for (long mark : main.marks()) {
                float at = main.ratio(mark);
                if (at > 0 && (at < 1 || !rewarded)) marks[markCount++] = at;
            }
            float hero = Math.max(heroFromWidth, heroToWidth) / 2;
            float beside = goal == null ? 0 : PixelArt.measure(goal, 10) + 6;
            texts = EventSky.keepClear(text, texts, -hero - 26, HERO_Y - 19, hero + beside + 8, HERO_Y + 17);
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
        float away = handsOver ? 0 : UnlockAnimation.smooth(elapsed, total - 300, total);
        float shown = handsOver ? 1f : UnlockAnimation.fadeOut(elapsed, total, 140);
        float body = 1 - UnlockAnimation.smooth(elapsed, total - LEAVE_MS, total - LEAVE_MS + 200);
        float drop = drop(elapsed) * (1 - away * away);
        float depth = plan.depth * drop;
        float half = plan.half * (0.9f + 0.1f * Math.min(1f, drop));
        sky.dome(canvas, plan.cx, 0, half, depth, elapsed, shown, 0, plan.text, plan.texts);
        scatter(canvas, plan, elapsed, shown);
        if (plan.main != null && body > 0) body(canvas, plan, half, depth, elapsed, body * shown);
        EventSky.text(canvas, sky.accent, (handsOver ? 1f : body) * shown * arrive(elapsed, 320), plan.name, plan.cx,
                NAME_Y - rise(elapsed, 320), 10, CENTER);
    }

    private static void scatter(UiCanvas canvas, Plan plan, long elapsed, float a) {
        long since = elapsed - FALL_MS;
        if (since < 0 || since >= SCATTER_MS) return;
        float t = since / (float) SCATTER_MS;
        float out = UnlockAnimation.progress(since, 0, SCATTER_MS);
        float fade = (1 - t) * (1 - t) * a;
        for (int i = 0; i < SCATTERED; i++) {
            float s = spread(i, 0.61803f) * 1.7f - 0.85f;
            float startX = plan.cx + s * plan.half;
            float startY = plan.depth * EventLight.dip(s);
            float reach = (16 + 34 * spread(i, 0.38197f)) * out;
            float x = startX + s * reach * 1.3f;
            float y = startY + reach * (0.55f + 0.45f * (1 - Math.abs(s))) + 10 * t * t;
            if (i % 4 == 0) {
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

    private static void body(UiCanvas canvas, Plan plan, float half, float depth, long elapsed, float a) {
        EventSky sky = plan.sky;
        Bar bar = plan.main;
        float mid = plan.cx;
        long since = elapsed - plan.mainTick;
        boolean ticked = since >= 0;
        boolean gained = bar.to() > bar.from();

        float edge = a * arrive(elapsed, 260);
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

        if (ratio > 0) {
            sky.rim(canvas, mid, 0, half, depth, -BEAD, lit, sky.accent2, edge, 1.25f);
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
        EventLight.glow(canvas, sky.accent, orbX, beadY, ORB * 0.95f, 0.6f * edge);
        if (plan.art != null || plan.sprite != null) {
            EventLight.icon(canvas, plan.art, plan.sprite, orbX, beadY, ORB, edge);
        } else {
            EventSky.mark(canvas, Mark.STAR, orbX, beadY, 3, sky.accent.at(edge));
        }
        boolean full = ratio >= 1;
        float endX = mid + BEAD * half;
        if (plan.rewarded) {
            if (full) EventLight.glow(canvas, sky.accent2, endX, beadY, MEDAL * 1.1f, 0.8f * edge);
            plan.medal.draw(canvas, sky, endX, beadY, MEDAL, full ? edge : 0.9f * edge);
        } else if (bar.end() > bar.start() || full) {
            EventSky.mark(canvas, full ? Mark.STAR : Mark.HOLLOW, endX, beadY, 1,
                    full ? sky.accent2.at(edge) : sky.white.at(MUTED * edge));
        }

        if (ticked && gained && since < BURST_MS) burst(canvas, plan, headX, headY, endX, beadY, since, full, a);

        float hero = a * arrive(elapsed, 400);
        float lift = rise(elapsed, 400) + (ticked && gained && since < 320 ? bump(since / 320f) * 4 : 0);
        float flash = ticked && gained && since < 700 ? 1 - since / 700f : 0;
        String count = ticked ? plan.heroTo : plan.heroFrom;
        float heroWidth = ticked ? plan.heroToWidth : plan.heroFromWidth;
        EventLight.glow(canvas, sky.accent, mid, HERO_Y, heroWidth / 2 + 34, 30, (0.16f + 0.5f * flash) * hero);
        EventSky.text(canvas, sky.white, hero, count, mid, HERO_Y - lift, 40, CENTER);
        if (flash > 0) EventSky.text(canvas, sky.accent2, flash * hero, count, mid, HERO_Y - lift, 40, CENTER);
        EventSky.text(canvas, sky.white, MUTED * hero, plan.goal, mid + heroWidth / 2 + 6, HERO_Y + 10 - rise(elapsed, 400), 10,
                LEFT);
        if (plan.card.you() == null) {
            EventSky.mark(canvas, Mark.BANNER, mid - heroWidth / 2 - 14, HERO_Y - rise(elapsed, 400), 2,
                    sky.accent2.at(0.8f * hero));
        }
        if (plan.second != null) second(canvas, plan, mid, elapsed, a * arrive(elapsed, 480));
    }

    private static void second(UiCanvas canvas, Plan plan, float mid, long elapsed, float a) {
        EventSky sky = plan.sky;
        long since = elapsed - FIRST_TICK_MS;
        boolean ticked = since >= 0;
        float cy = SECOND_Y - rise(elapsed, 480);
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
        if (!full || !plan.rewarded) return;
        canvas.strokeCircle(endX, endY, MEDAL / 2 + 20 * out, 0.5f + 1.5f * fade, sky.accent2.at(fade * a));
        EventLight.glow(canvas, sky.white, endX, endY, MEDAL * 0.8f, fade * fade * a);
    }
}
