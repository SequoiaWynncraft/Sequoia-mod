package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;

final class EventCeremonyArt {

    static final long TOTAL_MS = UnlockAnimation.CEREMONY_MS;
    static final long LAND_MS = 520;
    static final long SETTLE_MS = TOTAL_MS - 1_700;
    static final long LEAVE_MS = TOTAL_MS - 460;
    static final int FULL_FROM = 240;
    static final int GRAND_FROM = 300;
    static final int[] DEPTH = {150, 200, 240};
    private static final int[] MEDAL = {58, 84, 112};
    private static final int[] MEDAL_Y = {52, 68, 84};
    private static final int[] REWARD_Y = {100, 132, 166};
    private static final int[] LAST_Y = {122, 156, 196};
    private static final int COUNT_STEPS = 24;
    private static final int SCATTERED = 56;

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
        if (guild(popup)) return screenWidth * 0.56f;
        return Math.max(EventCardArt.half(screenWidth), Math.min(300, Math.min(screenWidth * 0.42f, screenWidth / 2 - 8)));
    }

    static float bottomAt(UnlockPopup popup, float screenWidth, float screenHeight, float x) {
        return depth(popup, screenHeight) * EventLight.dip((x - screenWidth / 2) / half(popup, screenWidth));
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
        float medalSize;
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
        final EventCardArt.Medal medal = new EventCardArt.Medal();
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
            depth = depth(shown, height);
            medalSize = MEDAL[size];
            medalY = MEDAL_Y[size];
            rewardY = REWARD_Y[size];
            lastY = LAST_Y[size];
            name = PixelArt.fit(event.name(), EventCardArt.half(width), 10);
            medal.cast(shown.tier() == null ? "gold" : shown.tier(), shown.icon());
            leaf = PixelArt.asset("leaf_glyph");

            boolean named = shown.detail() != null && !shown.detail().isBlank();
            reward = named ? shown.detail() : shown.title() == null ? "" : shown.title();
            float room = 2 * Math.min(width / 2, half * EventLight.reach((rewardY + 12) / depth)) - 24;
            rewardSize = size == 2 && PixelArt.measure(reward, 30) <= room ? 30 : PixelArt.measure(reward, 20) <= room ? 20 : 10;
            reward = PixelArt.fit(reward, room, rewardSize);
            last = shown.leaf() > 0 || !named ? null : shown.title();
            lastWidth = last == null ? 0 : PixelArt.measure(last, 10);
            for (int step = 0; step <= COUNT_STEPS; step++) {
                counts[step] = "+" + UnlockPopup.formatCount(Math.round(shown.leaf() * step / (double) COUNT_STEPS));
                countWidths[step] = PixelArt.measure(counts[step], 20);
            }
            float title = PixelArt.measure(name, 10) / 2 + 6;
            float clear = medalSize / 2 + 16;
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

        float away = UnlockAnimation.smooth(elapsed, LEAVE_MS, TOTAL_MS);
        float drop = EventCardArt.drop(elapsed);
        float fromHalf = handed ? EventCardArt.half(screenWidth) : plan.half * 0.9f;
        float half = fromHalf + (plan.half - fromHalf) * Math.min(1f, drop);
        float depth = (handedDepth + (plan.depth - handedDepth) * drop) * (1 - away * away);
        float shown = UnlockAnimation.fadeOut(elapsed, TOTAL_MS, 140);
        float dawn = UnlockAnimation.smooth(elapsed, 260, LAND_MS + 500) * (1 - UnlockAnimation.smooth(elapsed, SETTLE_MS, LEAVE_MS));
        float stage = shown * (1 - UnlockAnimation.smooth(elapsed, SETTLE_MS + 300, LEAVE_MS - 100));
        float mid = plan.cx;

        if (plan.guild) canvas.fillRect(0, 0, screenWidth, screenHeight, sky.deep.at(0.45f * dawn * shown));
        sky.dome(canvas, mid, 0, half, depth, elapsed, shown, dawn, plan.text, plan.texts);
        sky.rim(canvas, mid, 0, half, depth, -1, 1, sky.accent2, dawn * shown, 1.5f);
        scatter(canvas, plan, elapsed, shown);
        streaks(canvas, plan, half, depth, elapsed, stage);
        EventSky.text(canvas, sky.accent, stage, plan.name, mid, EventCardArt.NAME_Y, 10, CENTER);

        float medalY = Math.min(plan.medalY, depth - plan.medalSize / 2 - 8);
        if (elapsed >= 120 && landed < 0) {
            float flight = (elapsed - 120) / (float) (LAND_MS - 120);
            float fromX = handed ? mid + EventCardArt.BEAD * EventCardArt.half(screenWidth) : mid - half * 0.6f;
            float fromY = handed ? handedDepth * EventLight.dip(EventCardArt.BEAD) : 8;
            EventLight.comet(canvas, sky.star, sky.white, fromX, fromY, (fromX + mid) / 2, Math.min(fromY, medalY) - 16, mid,
                    medalY, flight * flight, shown);
        }
        if (landed < 0 || stage <= 0) return;

        float pop = pop(landed);
        float size = plan.medalSize * pop;
        float radius = plan.medalSize / 2;
        float breath = 0.5f + 0.5f * (float) Math.sin(elapsed / 700.0);
        float light = dawn * stage;
        EventLight.glow(canvas, sky.accent, mid, medalY, radius * 2.6f + 6 * breath, 0.8f * light);
        EventLight.glow(canvas, sky.accent2, mid, medalY, radius * 1.7f, 0.55f * light);
        EventLight.rays(canvas, sky.accent2, mid, medalY, radius + 14, radius * 1.85f, elapsed, light);
        ring(canvas, sky, mid, medalY, radius, landed, 0, stage);
        ring(canvas, sky, mid, medalY, radius, landed, 170, stage);
        canvas.strokeCircle(mid, medalY, radius + 5 + 1.5f * breath, 1, sky.accent2.at(0.55f * light));
        canvas.strokeCircle(mid, medalY, radius + 11 + 2.5f * breath, 0.5f, sky.accent2.at(0.25f * light));
        plan.medal.draw(canvas, sky, mid, medalY, size, stage);
        if (landed < 220) EventLight.glow(canvas, sky.white, mid, medalY, radius * 1.5f, (1 - landed / 220f) * stage);
        twinkle(canvas, sky, mid - radius - 12, medalY - radius * 0.55f, radius * 0.3f, elapsed, 0f, light);
        twinkle(canvas, sky, mid + radius + 8, medalY - radius * 0.8f, radius * 0.22f, elapsed, 0.3f, light);
        twinkle(canvas, sky, mid + radius + 13, medalY + radius * 0.35f, radius * 0.3f, elapsed, 0.6f, light);
        twinkle(canvas, sky, mid - radius - 9, medalY + radius * 0.55f, radius * 0.2f, elapsed, 0.8f, light);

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

    static float pop(long landed) {
        if (landed <= 0) return 0;
        if (landed >= 420) return 1;
        float t = landed / 420f - 1;
        return 1 + 2.9f * t * t * t + 1.9f * t * t;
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
        long since = elapsed - EventCardArt.FALL_MS;
        if (since < 0 || since >= 1_000) return;
        float t = since / 1_000f;
        float out = UnlockAnimation.progress(since, 0, 1_000);
        float fade = (1 - t) * (1 - t) * a;
        int count = plan.guild ? SCATTERED : SCATTERED * 2 / 3;
        for (int i = 0; i < count; i++) {
            float s = spread(i, 0.61803f) * 1.8f - 0.9f;
            float reach = (18 + 40 * spread(i, 0.38197f)) * out;
            float x = plan.cx + s * plan.half + s * reach * 1.3f;
            float y = plan.depth * EventLight.dip(s) + reach * (0.55f + 0.45f * (1 - Math.abs(s))) + 14 * t * t;
            if (i % 4 == 0) {
                EventLight.sparkle(canvas, plan.sky.star, x, y, 5.5f, fade);
            } else {
                EventLight.glow(canvas, plan.sky.star, x, y, 1.8f + (i % 3) * 0.6f, fade);
            }
        }
    }

    private static void streaks(UiCanvas canvas, Plan plan, float half, float depth, long elapsed, float a) {
        if (a <= 0 || depth < 80) return;
        int count = plan.guild ? 16 : 8;
        long every = plan.guild ? 250 : 380;
        float length = Math.min(half * 0.5f, plan.guild ? 220 : 150);
        for (int i = 0; i < count; i++) {
            long age = elapsed - 450 - i * every;
            if (age < 0 || age >= 700) continue;
            float t = age / 700f;
            float from = spread(i, 0.61803f) * 1.2f - 0.85f;
            float fromX = plan.cx + from * half;
            float fromY = 6 + depth * 0.3f * spread(i, 0.38197f);
            float toX = fromX + length;
            float toY = Math.min(fromY + length * 0.4f, depth * EventLight.dip((toX - plan.cx) / half) - 12);
            if (toY <= fromY) continue;
            EventLight.streak(canvas, plan.sky.star, plan.sky.white, fromX, fromY, toX, toY, t, a * (float) Math.sin(Math.PI * t));
        }
    }

    private static float spread(int index, float step) {
        float value = (index + 1) * step;
        return value - (float) Math.floor(value);
    }
}
