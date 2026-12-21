package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;

final class EventCeremonyArt {

    static final long TOTAL_MS = UnlockAnimation.CEREMONY_MS;
    static final long LAND_MS = 620;
    static final long SETTLE_MS = TOTAL_MS - 1_700;
    static final long CLOSE_MS = 600;
    static final int FULL_FROM = 240;
    static final int GRAND_FROM = 300;
    static final int[] DEPTH = {150, 200, 240};
    static final float DEEPER = 1.14f;
    private static final int[] MEDAL_Y = {52, 68, 84};
    private static final int[] REWARD_Y = {100, 132, 166};
    private static final int[] LAST_Y = {122, 156, 196};
    private static final int COUNT_STEPS = 24;
    private static final int SCATTERED = 60;

    private EventCeremonyArt() {}

    static boolean guild(UnlockPopup popup) {
        return popup.event().you() == null;
    }

    static int size(UnlockPopup popup, float screenHeight) {
        if (guild(popup) && screenHeight >= GRAND_FROM) return 2;
        return screenHeight >= FULL_FROM ? 1 : 0;
    }

    static float depth(UnlockPopup popup, float screenHeight) {
        return Math.min(DEPTH[size(popup, screenHeight)], screenHeight - 30);
    }

    static float half(UnlockPopup popup, float screenWidth) {
        if (guild(popup)) return screenWidth * 0.62f;
        return Math.max(EventCardArt.half(screenWidth) * EventCardArt.WIDER,
                Math.min(300, Math.min(screenWidth * 0.44f, screenWidth / 2 - 8)));
    }

    static float bottomAt(UnlockPopup popup, float screenWidth, float screenHeight, float x) {
        return depth(popup, screenHeight) * DEEPER * EventLight.dip((x - screenWidth / 2) / half(popup, screenWidth));
    }

    private static final class Plan {
        UnlockPopup popup;
        float screenWidth;
        float screenHeight;
        EventSky sky;
        boolean guild;
        float cx;
        float half;
        float depth;
        int medalPixel;
        float medalY;
        float rewardY;
        float lastY;
        String name;
        String reward;
        float rewardSize;
        String last;
        float lastWidth;
        final String[] counts = new String[COUNT_STEPS + 1];
        final float[] countWidths = new float[COUNT_STEPS + 1];
        UiImage ring;
        UiImage emblem;
        UiImage flash;
        UiImage leaf;
        final float[] text = new float[16];
        int texts;

        void plan(UnlockPopup shown, float width, float height) {
            popup = shown;
            screenWidth = width;
            screenHeight = height;
            EventCard event = shown.event();
            sky = EventSky.of(event.look());
            guild = guild(shown);
            int size = size(shown, height);
            cx = width / 2;
            half = half(shown, width);
            depth = depth(shown, height) * DEEPER;
            medalPixel = size + 2;
            medalY = MEDAL_Y[size];
            rewardY = REWARD_Y[size];
            lastY = LAST_Y[size];
            name = PixelArt.fit(event.name(), EventCardArt.half(width), 10);
            ring = PixelArt.asset("unlock_medal_ring_" + (shown.tier() == null ? "gold" : shown.tier()));
            emblem = PixelArt.asset(shown.icon());
            flash = PixelArt.asset("unlock_medal_ring_flash");
            leaf = PixelArt.asset("leaf_glyph");

            boolean named = shown.detail() != null && !shown.detail().isBlank();
            reward = named ? shown.detail() : shown.title() == null ? "" : shown.title();
            float room = 2 * Math.min(width / 2, half * EventLight.reach((rewardY + 24) / depth)) - 24;
            rewardSize = size == 2 && PixelArt.measure(reward, 30) <= room ? 30 : PixelArt.measure(reward, 20) <= room ? 20 : 10;
            reward = PixelArt.fit(reward, room, rewardSize);
            last = shown.leaf() > 0 || !named ? null : shown.title();
            lastWidth = last == null ? 0 : PixelArt.measure(last, 10);
            for (int step = 0; step <= COUNT_STEPS; step++) {
                counts[step] = "+" + UnlockPopup.formatCount(Math.round(shown.leaf() * step / (double) COUNT_STEPS));
                countWidths[step] = PixelArt.measure(counts[step], 20);
            }
            float title = PixelArt.measure(name, 10) / 2 + 6;
            float clear = 16 * medalPixel + 16;
            float wording = PixelArt.measure(reward, rewardSize) / 2 + 8;
            float closing = Math.max(lastWidth + 11, countWidths[COUNT_STEPS] + 23) / 2 + 8;
            texts = EventSky.keepClear(text, 0, -title, EventCardArt.NAME_Y - 7, title, EventCardArt.NAME_Y + 7);
            texts = EventSky.keepClear(text, texts, -clear, medalY - clear, clear, medalY + clear);
            texts = EventSky.keepClear(text, texts, -wording, rewardY - rewardSize, wording, rewardY + rewardSize * 0.8f);
            texts = EventSky.keepClear(text, texts, -closing, lastY - 12, closing, lastY + 12);
        }
    }

    private static final Plan PLAN = new Plan();

    private static Plan plan(UnlockPopup popup, float screenWidth, float screenHeight) {
        if (PLAN.popup != popup || PLAN.screenWidth != screenWidth || PLAN.screenHeight != screenHeight) {
            PLAN.plan(popup, screenWidth, screenHeight);
        }
        return PLAN;
    }

    static void draw(UiCanvas canvas, UnlockPopup popup, long elapsed, float screenWidth, float screenHeight,
            float handedDepth) {
        if (elapsed < 0 || elapsed >= TOTAL_MS) return;
        Plan plan = plan(popup, screenWidth, screenHeight);
        EventSky sky = plan.sky;
        boolean handed = handedDepth > 0;
        long landed = elapsed - LAND_MS;

        float closing = UnlockAnimation.smooth(elapsed, TOTAL_MS - CLOSE_MS, TOTAL_MS - 80);
        float shown = UnlockAnimation.fadeOut(elapsed, TOTAL_MS, 90);
        float push = EventCardArt.push(elapsed);
        float widen = UnlockAnimation.progress(elapsed, 0, 260);
        float fromHalf = EventCardArt.half(screenWidth) * EventCardArt.WIDER;
        float fromDepth = handedDepth * EventCardArt.DEEPER;
        float half = handed ? fromHalf + (plan.half - fromHalf) * Math.min(1f, push) : plan.half;
        float depth = handed ? fromDepth + (plan.depth - fromDepth) * push : plan.depth;
        float wide = (handed ? 1f : 0.4f + 0.6f * widen) * (1 - 0.45f * closing);
        float reach = (handed ? 1f : push) * (1 - closing * closing);
        float stir = 1 + 1.8f * (1 - UnlockAnimation.smooth(elapsed, 250, 1_200)) + 1.6f * closing;
        float dawn = UnlockAnimation.smooth(elapsed, 260, LAND_MS + 500)
                * (1 - UnlockAnimation.smooth(elapsed, SETTLE_MS, TOTAL_MS - CLOSE_MS));
        float light = 1.6f - 1.1f * UnlockAnimation.smooth(elapsed, 300, 1_400) + 0.45f * dawn + 1.0f * closing;
        float out = UnlockAnimation.smooth(elapsed, 300, 1_200)
                * (1 - UnlockAnimation.smooth(elapsed, TOTAL_MS - 900, TOTAL_MS - 450));
        float seam = (handed ? 0 : UnlockAnimation.smooth(elapsed, 0, 100) * (1 - UnlockAnimation.smooth(elapsed, 280, 760)))
                + UnlockAnimation.smooth(elapsed, TOTAL_MS - 320, TOTAL_MS - 110);
        float stage = shown * (1 - UnlockAnimation.smooth(elapsed, SETTLE_MS + 300, TOTAL_MS - CLOSE_MS - 100));
        float mid = plan.cx;

        if (plan.guild) canvas.fillRect(0, 0, screenWidth, screenHeight, sky.deep.at(0.45f * dawn * shown));
        sky.breach(canvas, mid, half, depth, wide, reach, stir, elapsed, shown, light, out, dawn, depth * 0.88f, plan.text,
                plan.texts);
        sky.seam(canvas, mid, half * wide * 0.9f, seam * shown);
        scatter(canvas, plan, elapsed, shown);
        streaks(canvas, plan, half, depth, elapsed, stage);
        EventSky.text(canvas, sky.accent, stage, plan.name, mid, EventCardArt.NAME_Y, 10, CENTER);

        float radius = 16f * plan.medalPixel;
        float medalY = Math.min(plan.medalY, depth - radius - 8);
        if (elapsed >= 200 && landed < 0) {
            float flight = (elapsed - 200) / (float) (LAND_MS - 200);
            float fromX = handed ? mid + EventCardArt.BEAD * EventCardArt.half(screenWidth) : mid - half * 0.6f;
            float fromY = handed ? handedDepth * EventLight.dip(EventCardArt.BEAD) : 8;
            EventLight.comet(canvas, sky.star, sky.white, fromX, fromY, (fromX + mid) / 2, Math.min(fromY, medalY) - 16, mid,
                    medalY, flight * flight, shown);
        }
        if (landed < 0 || stage <= 0) return;

        int pixel = medalPixel(landed, plan.medalPixel);
        float breath = 0.5f + 0.5f * (float) Math.sin(elapsed / 700.0);
        float lit = dawn * stage;
        EventLight.glow(canvas, sky.accent, mid, medalY, radius * 2.6f + 6 * breath, 0.8f * lit);
        EventLight.glow(canvas, sky.accent2, mid, medalY, radius * 1.7f, 0.55f * lit);
        EventLight.rays(canvas, sky.accent2, mid, medalY, radius + 14, radius * 1.85f, elapsed, lit);
        ring(canvas, sky, mid, medalY, radius, landed, 0, stage);
        ring(canvas, sky, mid, medalY, radius, landed, 170, stage);
        canvas.strokeCircle(mid, medalY, radius + 5 + 1.5f * breath, 1, sky.accent2.at(0.55f * lit));
        canvas.strokeCircle(mid, medalY, radius + 11 + 2.5f * breath, 0.5f, sky.accent2.at(0.25f * lit));
        EventLight.medal(canvas, plan.ring, plan.emblem, mid, medalY, pixel, stage);
        if (landed < 90) EventLight.sprite(canvas, plan.flash, mid, medalY, pixel, 0.9f * stage);
        if (landed < 260) EventLight.glow(canvas, sky.white, mid, medalY, radius * 1.6f, (1 - landed / 260f) * stage);
        twinkle(canvas, sky, mid - radius - 12, medalY - radius * 0.55f, radius * 0.3f, elapsed, 0f, lit);
        twinkle(canvas, sky, mid + radius + 8, medalY - radius * 0.8f, radius * 0.22f, elapsed, 0.3f, lit);
        twinkle(canvas, sky, mid + radius + 13, medalY + radius * 0.35f, radius * 0.3f, elapsed, 0.6f, lit);
        twinkle(canvas, sky, mid - radius - 9, medalY + radius * 0.55f, radius * 0.2f, elapsed, 0.8f, lit);

        float named = stage * UnlockAnimation.smooth(landed, 180, 520);
        if (named <= 0 || depth < plan.rewardY + 14) return;
        float rise = (1 - UnlockAnimation.progress(landed, 180, 520)) * 6;
        EventSky.text(canvas, sky.white, named, plan.reward, mid, plan.rewardY + rise, plan.rewardSize, CENTER);

        float lastAlpha = stage * UnlockAnimation.smooth(landed, 600, 850);
        if (lastAlpha <= 0 || depth < plan.lastY + 14) return;
        if (popup.leaf() > 0) {
            int step = Math.round(UnlockAnimation.progress(landed, 650, 1_650) * COUNT_STEPS);
            float amount = plan.countWidths[step];
            float left = mid - (amount + 5 + 18) / 2;
            EventSky.text(canvas, sky.white, lastAlpha, plan.counts[step], left, plan.lastY, 20, LEFT);
            if (plan.leaf != null) {
                canvas.drawImage(plan.leaf, canvas.metrics().snap(left + amount + 5), canvas.metrics().snap(plan.lastY - 9.5f),
                        18, 18, lastAlpha);
            }
        } else if (plan.last != null) {
            float left = mid - (plan.lastWidth + (plan.guild ? 11 : 0)) / 2;
            if (plan.guild) EventSky.mark(canvas, Mark.BANNER, left + 3.5f, plan.lastY, 1, sky.accent2.at(0.8f * lastAlpha));
            EventSky.text(canvas, sky.white, MUTED * lastAlpha, plan.last, left + (plan.guild ? 11 : 0), plan.lastY, 10, LEFT);
        }
    }

    static int medalPixel(long landed, int target) {
        if (landed < 60) return 1;
        if (landed < 120) return Math.max(1, target - 1);
        if (landed < 230) return target + 1;
        return target;
    }

    private static void ring(UiCanvas canvas, EventSky sky, float cx, float cy, float radius, long landed, long delay,
            float a) {
        long since = landed - delay;
        if (since < 0 || since >= 750) return;
        float t = UnlockAnimation.progress(since, 0, 750);
        float fade = 1 - since / 750f;
        canvas.strokeCircle(cx, cy, radius * (0.9f + 2.1f * t), 0.5f + 2.5f * fade, (delay == 0 ? sky.accent2 : sky.white)
                .at(fade * a));
    }

    private static void twinkle(UiCanvas canvas, EventSky sky, float x, float y, float size, long elapsed, float phase,
            float a) {
        float wave = 0.5f + 0.5f * (float) Math.sin((elapsed / 900.0 + phase) * Math.TAU);
        EventLight.sparkle(canvas, sky.white, x, y, size * (0.7f + 0.3f * wave), (0.35f + 0.65f * wave) * a);
    }

    private static void scatter(UiCanvas canvas, Plan plan, long elapsed, float a) {
        if (elapsed < 320 || elapsed >= 320 + 340 + 1_100) return;
        int count = plan.guild ? SCATTERED : SCATTERED * 2 / 3;
        for (int i = 0; i < count; i++) {
            long since = elapsed - 320 - (long) (spread(i, 0.7548f) * 340);
            if (since < 0 || since >= 1_100) continue;
            float t = since / 1_100f;
            float out = UnlockAnimation.progress(since, 0, 1_100);
            float fade = (1 - t) * (1 - t) * a;
            float s = spread(i, 0.61803f) * 1.8f - 0.9f;
            float reach = (8 + 52 * spread(i, 0.38197f)) * out;
            float x = plan.cx + s * plan.half + s * reach * 1.3f;
            float y = plan.depth * EventLight.dip(s) + reach * (0.5f + 0.5f * (1 - Math.abs(s))) + 14 * t * t;
            if (i % 5 == 0) {
                EventLight.glow(canvas, plan.sky.accent, x, y, 16 + 14 * out, 9 + 7 * out, 0.4f * fade);
            } else if (i % 5 == 1) {
                EventLight.sparkle(canvas, plan.sky.star, x, y, 6.5f, fade);
            } else {
                EventLight.glow(canvas, plan.sky.star, x, y, 2f + (i % 3) * 0.7f, fade);
            }
        }
    }

    private static void streaks(UiCanvas canvas, Plan plan, float half, float depth, long elapsed, float a) {
        if (a <= 0 || depth < 80) return;
        int count = plan.guild ? 16 : 8;
        long every = plan.guild ? 250 : 380;
        float length = Math.min(half * 0.5f, plan.guild ? 220 : 150);
        for (int i = 0; i < count; i++) {
            long age = elapsed - 550 - i * every;
            if (age < 0 || age >= 700) continue;
            float t = age / 700f;
            float from = spread(i, 0.61803f) * 1.2f - 0.85f;
            float fromX = plan.cx + from * half;
            float fromY = 6 + depth * 0.3f * spread(i, 0.38197f);
            float toX = fromX + length;
            float toY = Math.min(fromY + length * 0.4f, depth * EventLight.dip((toX - plan.cx) / half) - 22);
            if (toY <= fromY) continue;
            EventLight.streak(canvas, plan.sky.star, plan.sky.white, fromX, fromY, toX, toY, t, a * (float) Math.sin(Math.PI * t));
        }
    }

    private static float spread(int index, float step) {
        float value = (index + 1) * step;
        return value - (float) Math.floor(value);
    }
}
