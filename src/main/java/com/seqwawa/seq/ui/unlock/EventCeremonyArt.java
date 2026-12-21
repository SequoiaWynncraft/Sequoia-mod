package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;

final class EventCeremonyArt {

    static final long TOTAL_MS = UnlockAnimation.CEREMONY_MS;
    static final long SETTLE_MS = TOTAL_MS - 1_700;
    static final long LEAVE_MS = 400;
    static final float HIT_MS = 240;
    static final int FULL_FROM = 240;
    static final int GRAND_FROM = 300;
    static final int[] DEPTH = {142, 186, 218};
    static final int[] HALF = {130, 170, 240};
    private static final int[] MEDAL_Y = {40, 58, 74};
    private static final int[] REWARD_Y = {88, 124, 158};
    private static final int[] LINE_Y = {103, 141, 178};
    private static final int[] LINE_HALF = {110, 150, 230};
    private static final int[] LAST_Y = {118, 159, 194};
    private static final int[] NAME_Y = {133, 177, 209};
    private static final int[] VEIL_Y = {84, 112, 138};
    private static final int[] VEIL_TALL = {160, 215, 270};
    private static final int[] SPARKS = {8, 10, 14};
    private static final int[] MOTES = {6, 7, 9};
    private static final int COUNT_STEPS = 32;
    private static final float COUNT_FROM = 440;
    private static final float COUNT_MS = 800;

    private EventCeremonyArt() {}

    static boolean guild(UnlockPopup popup) {
        return popup.event().you() == null;
    }

    static int size(UnlockPopup popup, float screenHeight) {
        if (guild(popup) && screenHeight >= GRAND_FROM) return 2;
        return screenHeight >= FULL_FROM ? 1 : 0;
    }

    static float depth(UnlockPopup popup, float screenHeight) {
        return DEPTH[size(popup, screenHeight)];
    }

    static float half(UnlockPopup popup, float screenHeight) {
        return HALF[size(popup, screenHeight)];
    }

    static float medalY(UnlockPopup popup, float screenHeight) {
        return MEDAL_Y[size(popup, screenHeight)];
    }

    static float veilWide(UnlockPopup popup, float screenWidth) {
        return guild(popup) ? screenWidth * 0.8f : Math.max(EventCardArt.veilWide(screenWidth), Math.min(340, screenWidth * 0.52f));
    }

    private static final class Plan {
        UnlockPopup popup;
        float screenWidth;
        float screenHeight;
        EventSky sky;
        boolean guild;
        int size;
        float cx;
        float veilWide;
        String name;
        String reward;
        float rewardSize;
        float rewardWidth;
        String last;
        float lastWidth;
        final String[] counts = new String[COUNT_STEPS + 1];
        final float[] countWidths = new float[COUNT_STEPS + 1];
        UiImage ring;
        UiImage emblem;
        UiImage flash;
        UiImage leaf;
        final float[] text = new float[20];
        int texts;

        void plan(UnlockPopup shown, float width, float height) {
            popup = shown;
            screenWidth = width;
            screenHeight = height;
            EventCard event = shown.event();
            sky = EventSky.of(event.look());
            guild = guild(shown);
            size = size(shown, height);
            cx = width / 2;
            veilWide = veilWide(shown, width);
            name = PixelArt.fit(event.name(), 2 * HALF[size], 10);
            ring = PixelArt.asset("unlock_medal_ring_" + (shown.tier() == null ? "gold" : shown.tier()));
            emblem = PixelArt.asset(shown.icon());
            flash = PixelArt.asset("unlock_medal_ring_flash");
            leaf = PixelArt.asset("leaf_glyph");

            boolean named = shown.detail() != null && !shown.detail().isBlank();
            reward = named ? shown.detail() : shown.title() == null ? "" : shown.title();
            float room = Math.min(width - 32, 2.4f * HALF[size]);
            rewardSize = size == 2 && PixelArt.measure(reward, 30) <= room ? 30 : PixelArt.measure(reward, 20) <= room ? 20 : 10;
            reward = PixelArt.fit(reward, room, rewardSize);
            last = shown.leaf() > 0 || !named ? null : shown.title();
            lastWidth = last == null ? 0 : PixelArt.measure(last, 10);
            for (int step = 0; step <= COUNT_STEPS; step++) {
                counts[step] = "+" + UnlockPopup.formatCount(Math.round(shown.leaf() * step / (double) COUNT_STEPS));
                countWidths[step] = PixelArt.measure(counts[step], 20);
            }
            float title = PixelArt.measure(name, 10) / 2 + 6;
            float clear = 16 * (size + 2) + 14;
            rewardWidth = PixelArt.measure(reward, rewardSize);
            float wording = rewardWidth / 2 + 8;
            float closing = Math.max(lastWidth + 11, countWidths[COUNT_STEPS] + 23) / 2 + 8;
            texts = EventSky.keepClear(text, 0, -title, NAME_Y[size] - 7, title, NAME_Y[size] + 7);
            texts = EventSky.keepClear(text, texts, -clear, MEDAL_Y[size] - clear, clear, MEDAL_Y[size] + clear);
            texts = EventSky.keepClear(text, texts, -wording, REWARD_Y[size] - rewardSize, wording, REWARD_Y[size] + rewardSize * 0.8f);
            texts = EventSky.keepClear(text, texts, -LINE_HALF[size], LINE_Y[size] - 5, LINE_HALF[size], LINE_Y[size] + 5);
            texts = EventSky.keepClear(text, texts, -closing, LAST_Y[size] - 12, closing, LAST_Y[size] + 12);
        }
    }

    private static final Plan PLAN = new Plan();

    private static Plan plan(UnlockPopup popup, float screenWidth, float screenHeight) {
        if (PLAN.popup != popup || PLAN.screenWidth != screenWidth || PLAN.screenHeight != screenHeight) {
            PLAN.plan(popup, screenWidth, screenHeight);
        }
        return PLAN;
    }

    static void draw(UiCanvas canvas, UnlockPopup popup, float at, float screenWidth, float screenHeight, float handedDepth) {
        if (at < 0 || at >= TOTAL_MS) return;
        Plan plan = plan(popup, screenWidth, screenHeight);
        EventSky sky = plan.sky;
        int size = plan.size;
        boolean handed = handedDepth > 0;
        float landed = at - (handed ? 0 : HIT_MS);
        float leaving = at - (TOTAL_MS - LEAVE_MS);
        float mid = plan.cx;
        float medalY = MEDAL_Y[size];

        float seep = handed ? 1f : Motion.gather(Motion.span(at, 0, HIT_MS));
        float burst = Motion.snap(Motion.span(landed, 0, 320));
        float relax = Motion.smooth(Motion.span(landed, 140, 680));
        float shut = Motion.rush(Motion.span(leaving, 160, LEAVE_MS));
        float swell = (1 + 0.09f * burst * (1 - relax)) * (1 - 0.75f * shut);
        float fromWide = handed ? EventCardArt.veilWide(screenWidth) * EventCardArt.HAND_GROWN : plan.veilWide * (0.2f + 0.14f * seep);
        float fromTall = handed ? EventCardArt.VEIL_TALL * EventCardArt.HAND_GROWN : VEIL_TALL[size] * (0.36f + 0.14f * seep);
        float fromY = handed ? EventCardArt.VEIL_Y : medalY * 0.45f - 60 * EventCardArt.poured(at, HIT_MS);
        float wide = Motion.mix(fromWide, plan.veilWide, burst) * swell;
        float tall = Motion.mix(fromTall, VEIL_TALL[size], burst) * swell;
        float veilY = Motion.mix(fromY, VEIL_Y[size], burst) * (1 - 0.7f * shut);
        float pivot = handed ? Motion.mix(EventCardArt.ICON_Y, medalY, burst) : medalY;
        float veil = (handed ? 1f : EventCardArt.seeped(at, HIT_MS)) * (1 - Motion.gather(Motion.span(leaving, 280, LEAVE_MS)));
        float pulse = Motion.strike(landed, 30, 190);
        float settled = 1 - Motion.smooth(Motion.span(at, SETTLE_MS, TOTAL_MS - LEAVE_MS));
        float risen = Motion.settle(Motion.span(landed, 120, 1_500));
        float dawn = risen * settled;
        float out = (handed ? 1f : Motion.settle(Motion.span(landed, -20, 800))) * (1 - Motion.smooth(Motion.span(leaving, 0, 280)));
        float depth = ((handed ? 1f : Motion.smooth(Motion.span(landed, 0, 450))) + 0.6f * pulse) * (1 - Motion.span(leaving, 100, 260));
        float drift = at + (handed ? EventCardArt.LEAD_MS : 0);

        if (plan.guild) {
            float dim = ((handed ? 0f : 0.14f * seep) + (handed ? 0.64f : 0.5f) * Motion.snap(Motion.span(landed, 0, 150))
                    - 0.14f * Motion.smooth(Motion.span(landed, 150, 700))) * (1 - Motion.smooth(Motion.span(leaving, 60, LEAVE_MS)));
            EventLight.night(canvas, mid, 0, screenWidth * 1.3f, screenHeight * 1.5f, 0, sky.deep.at(dim), sky.deep.at(dim));
        }
        sky.night(canvas, mid, veilY, wide, tall, pivot, drift, veil, out, depth, dawn, risen, 1.5f * pulse, plan.text, plan.texts);

        float radius = 16f * (size + 2);
        if (landed < 0) {
            EventLight.gather(canvas, sky, mid, medalY, radius * 0.8f, MOTES[size], Motion.span(at, 80, HIT_MS), veil);
            EventLight.pinpoint(canvas, sky, mid, medalY, Motion.rush(Motion.span(at, 40, HIT_MS)), 1f);
            return;
        }
        EventLight.burst(canvas, sky, mid, medalY, radius * 1.5f, SPARKS[size], landed, 1f);
        if (plan.guild && landed < 460) {
            float thin = 1 - Motion.span(landed, 60, 460);
            EventLight.glow(canvas, sky.white, mid, medalY, plan.veilWide * 0.55f * Motion.snap(Motion.span(landed, 0, 280)),
                    0.6f + 1.2f * thin, 0.8f * thin);
        }
        streaks(canvas, plan, veilY, wide, tall, landed, 1 - Motion.span(leaving, 0, 160));

        float pop = Motion.overshoot(Motion.span(landed, 0, 250), 2.2f);
        float gone = Motion.rush(Motion.span(leaving, 180, 300));
        float pixel = (size + 2) * (0.3f + 0.7f * pop) * (1 + 0.1f * Motion.arc(Motion.span(leaving, 110, 190))) * (1 - gone);
        float seatY = medalY + 2.5f * Motion.arc(Motion.span(landed, 120, 330));
        float breath = 0.5f + 0.5f * (float) Math.sin(at / 700.0);
        float lit = Motion.snap(Motion.span(landed, 0, 200)) * settled * (1 - Motion.span(leaving, 60, 220));
        EventLight.glow(canvas, sky.accent, mid, medalY, radius * 3.0f, radius * 2.2f, 0.2f * lit);
        EventLight.glow(canvas, sky.accent, mid, medalY, (radius * 1.9f + 5 * breath) * (1 + 0.4f * pulse), 0.55f * lit);
        EventLight.glow(canvas, sky.accent2, mid, medalY, radius * 1.4f, 0.35f * lit);
        float reach = Motion.snap(Motion.span(landed, 30, 400));
        EventLight.rays(canvas, sky.accent2, mid, medalY, radius + 14, radius + 14 + (radius * 0.85f - 14) * reach, at, lit * reach);
        if (plan.guild) ring(canvas, sky.accent2, mid, medalY, radius, landed - 60, 900, 4.4f, 0.7f);
        else ring(canvas, sky.white, mid, medalY, radius, landed - 90, 600, 2.2f, 0.8f);
        float held = Motion.smooth(Motion.span(landed, 600, 1_100)) * lit;
        canvas.strokeCircle(mid, medalY, radius + 5 + 1.5f * breath, 0.75f, sky.accent2.at(0.5f * held));
        canvas.strokeCircle(mid, medalY, radius + 11 + 2.5f * breath, 0.5f, sky.accent2.at(0.22f * held));
        float shown = Motion.span(landed, 0, 30);
        EventLight.medal(canvas, plan.ring, plan.emblem, mid, seatY, pixel, shown);
        EventLight.sprite(canvas, plan.flash, mid, seatY, pixel, 1 - Motion.span(landed, 30, 200));
        float hot = 1 - Motion.span(landed, 0, 260);
        EventLight.glow(canvas, sky.white, mid, medalY, radius * 1.6f, hot * hot);
        EventLight.pinpoint(canvas, sky, mid, medalY, 0.9f * Motion.arc(Motion.span(leaving, 210, 310)), 1f);
        glimmer(canvas, sky, mid + radius + 8, medalY - radius * 0.8f, radius * 0.2f, at, 2_600, 0, held);
        glimmer(canvas, sky, mid - radius - 9, medalY + radius * 0.5f, radius * 0.16f, at, 3_400, 1_500, held);

        float wordsOut = Motion.span(leaving, 70, 190);
        float named = Motion.span(landed, 150, 330) * (1 - wordsOut);
        float rewardY = REWARD_Y[size] + 7 * (1 - Motion.settle(Motion.span(landed, 150, 470))) - 4 * Motion.gather(wordsOut);
        float warm = 1 - Motion.span(landed, 150, 760);
        EventSky.text(canvas, sky.white, named, plan.reward, mid, rewardY, plan.rewardSize, CENTER);
        EventSky.text(canvas, sky.accent2, warm * warm * named, plan.reward, mid, rewardY, plan.rewardSize, CENTER);
        sky.glint(canvas, mid - plan.rewardWidth / 2 - 6, mid + plan.rewardWidth / 2 + 6, rewardY + plan.rewardSize * 0.42f, landed - 230,
                440, named);

        float lineY = LINE_Y[size];
        float half = LINE_HALF[size] * Motion.snap(Motion.span(landed, 240, 560)) * (1 - Motion.rush(Motion.span(leaving, 40, 200)));
        sky.beam(canvas, mid, lineY, half, sky.accent2, 0.9f);
        EventLight.glow(canvas, sky.accent, mid, lineY, half * 0.7f, 3, 0.3f);
        float tips = Motion.span(landed, 240, 300) * (1 - Motion.span(landed, 460, 640));
        if (tips > 0) {
            EventLight.glow(canvas, sky.white, mid - half, lineY, 6, 1.4f, 0.9f * tips);
            EventLight.glow(canvas, sky.white, mid + half, lineY, 6, 1.4f, 0.9f * tips);
        }
        sky.glint(canvas, mid - LINE_HALF[size] * 0.8f, mid + LINE_HALF[size] * 0.8f, lineY, landed - 1_500, 800, 1 - shut);

        float smallOut = 1 - Motion.span(leaving, 0, 110);
        float lastAlpha = Motion.span(landed, COUNT_FROM + 30, COUNT_FROM + 170) * smallOut;
        float lastY = LAST_Y[size];
        if (popup.leaf() > 0) {
            float counted = landed - COUNT_FROM - COUNT_MS;
            int step = Math.round(Motion.settle(Motion.span(landed, COUNT_FROM, COUNT_FROM + COUNT_MS)) * COUNT_STEPS);
            float amount = plan.countWidths[step];
            float left = mid - (amount + 5 + 18) / 2;
            float hop = 2.5f * Motion.arc(Motion.span(counted, 0, 200));
            float won = counted >= 0 ? 1 - Motion.span(counted, 0, 520) : 0;
            EventSky.text(canvas, sky.white, lastAlpha, plan.counts[step], left, lastY - hop, 20, LEFT);
            if (won > 0) EventSky.text(canvas, sky.accent2, won * lastAlpha, plan.counts[step], left, lastY - hop, 20, LEFT);
            if (plan.leaf != null && lastAlpha > 0) {
                canvas.drawImage(plan.leaf, canvas.metrics().snap(left + amount + 5), canvas.metrics().snap(lastY - 9.5f - hop), 18, 18,
                        lastAlpha);
            }
            float lit2 = Motion.arc(Motion.span(counted, 0, 340));
            if (lit2 > 0) EventLight.sparkle(canvas, sky.white, left + amount + 14, lastY - 2, 5 + 6 * lit2, 0.9f * lit2 * lastAlpha);
        } else if (plan.last != null) {
            float left = mid - (plan.lastWidth + (plan.guild ? 11 : 0)) / 2;
            if (plan.guild) EventSky.mark(canvas, Mark.BANNER, left + 3.5f, lastY, 1, sky.accent2.at(0.8f * lastAlpha));
            EventSky.text(canvas, sky.white, EventSky.BODY * lastAlpha, plan.last, left + (plan.guild ? 11 : 0), lastY, 10, LEFT);
        }
        EventSky.text(canvas, sky.accent, 0.85f * Motion.smooth(Motion.span(landed, 620, 900)) * smallOut, plan.name, mid, NAME_Y[size],
                10, CENTER);
    }

    private static void ring(UiCanvas canvas, EventSky.Ink ink, float cx, float cy, float radius, float since, float length,
            float reach, float a) {
        if (since < 0 || since >= length || a <= 0) return;
        float t = since / length;
        float fade = 1 - t;
        canvas.strokeCircle(cx, cy, radius * (0.9f + (reach - 0.9f) * Motion.snap(t)), 0.5f + 1.5f * fade,
                ink.at(fade * (float) Math.sqrt(fade) * a));
    }

    private static void glimmer(UiCanvas canvas, EventSky sky, float x, float y, float size, float at, long every,
            long offset, float a) {
        float since = (at + offset) % every;
        if (since >= 700 || a <= 0) return;
        float seen = (float) Math.sin(Math.PI * since / 700);
        EventLight.sparkle(canvas, sky.white, x, y, size * (0.6f + 0.4f * seen), 0.6f * seen * a);
    }

    private static void streaks(UiCanvas canvas, Plan plan, float veilY, float wide, float tall, float landed, float a) {
        if (a <= 0) return;
        int count = plan.guild ? 12 : 6;
        long every = plan.guild ? 300 : 440;
        float length = Math.min(wide * 0.3f, plan.guild ? 170 : 110);
        for (int i = 0; i < count; i++) {
            float age = landed - 500 - i * every;
            if (age < 0 || age >= 700) continue;
            float t = age / 700f;
            float fromX = plan.cx + wide * (spread(i, 0.618_034f) * 0.9f - 0.62f);
            float fromY = 8 + veilY * 0.8f * spread(i, 0.381_966f);
            float toX = fromX + length;
            float toY = fromY + length * 0.38f;
            float inside = Math.min(EventSky.strength(fromX, fromY, plan.cx, veilY, wide, tall),
                    EventSky.strength(toX, toY, plan.cx, veilY, wide, tall));
            if (inside < 0.35f) continue;
            EventLight.streak(canvas, plan.sky.star, plan.sky.white, fromX, fromY, toX, toY, t,
                    a * Math.min(1f, (inside - 0.35f) / 0.4f) * (float) Math.sin(Math.PI * t));
        }
    }

    private static float spread(int index, float step) {
        float value = (index + 1) * step;
        return value - (float) Math.floor(value);
    }
}
