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
    static final long LEAVE_MS = 420;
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
    private static final int[] FLARE = {52, 80, 120};
    private static final int[] SPARKS = {12, 18, 26};
    private static final long[] FLARE_MS = {520, 640, 780};
    private static final long[] LAND_MS = {300, 380, 460};
    private static final int COUNT_STEPS = 24;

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
            float wording = PixelArt.measure(reward, rewardSize) / 2 + 8;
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

    static void draw(UiCanvas canvas, UnlockPopup popup, long elapsed, float screenWidth, float screenHeight,
            float handedDepth) {
        if (elapsed < 0 || elapsed >= TOTAL_MS) return;
        Plan plan = plan(popup, screenWidth, screenHeight);
        EventSky sky = plan.sky;
        int size = plan.size;
        boolean handed = handedDepth > 0;
        long land = LAND_MS[size];
        long landed = elapsed - land;
        float mid = plan.cx;

        float leave = UnlockAnimation.smooth(elapsed, TOTAL_MS - LEAVE_MS, TOTAL_MS);
        float open = UnlockAnimation.progress(elapsed, 0, FLARE_MS[size] + 160);
        float veil = (handed ? 1f : UnlockAnimation.smooth(elapsed, 0, 140)) * (1 - leave);
        float fromWide = handed ? EventCardArt.veilWide(screenWidth) : plan.veilWide * 0.45f;
        float fromTall = handed ? EventCardArt.VEIL_TALL : VEIL_TALL[size] * 0.45f;
        float fromY = handed ? EventCardArt.VEIL_Y : MEDAL_Y[size];
        float fromPivot = handed ? EventCardArt.ICON_Y : MEDAL_Y[size];
        float pivot = fromPivot + (MEDAL_Y[size] - fromPivot) * open;
        float spin = (1 - open) * 360;
        float stir = UnlockAnimation.smooth(elapsed, 0, 160) * (1 - UnlockAnimation.smooth(elapsed, 300, FLARE_MS[size] + 700));
        long drift = elapsed + (handed ? EventCardArt.LEAD_MS : 0);
        float wide = fromWide + (plan.veilWide - fromWide) * open;
        float tall = fromTall + (VEIL_TALL[size] - fromTall) * open;
        float veilY = fromY + (VEIL_Y[size] - fromY) * open;
        float dawn = UnlockAnimation.smooth(elapsed, 200, land + 500) * (1 - UnlockAnimation.smooth(elapsed, SETTLE_MS, TOTAL_MS - LEAVE_MS));
        float out = (handed ? 1f : UnlockAnimation.smooth(elapsed, 220, 1_100))
                * (1 - UnlockAnimation.smooth(elapsed, TOTAL_MS - LEAVE_MS - 160, TOTAL_MS - LEAVE_MS + 120));
        float stage = 1 - UnlockAnimation.smooth(elapsed, TOTAL_MS - LEAVE_MS - 80, TOTAL_MS - LEAVE_MS + 180);

        if (plan.guild) {
            EventLight.night(canvas, mid, 0, screenWidth * 1.3f, screenHeight * 1.5f, 0, sky.deep.at(0.5f * dawn * (1 - leave)),
                    sky.deep.at(0.5f * dawn * (1 - leave)));
        }
        sky.night(canvas, mid, veilY, wide, tall, pivot, spin, stir, drift, veil, out, dawn, plan.text, plan.texts);
        float medalY = MEDAL_Y[size];
        float flare = FLARE[size];
        float swirl = UnlockAnimation.smooth(elapsed, 60, 240) * (1 - UnlockAnimation.smooth(elapsed, 280, FLARE_MS[size] + 260));
        EventLight.nebula(canvas, mid, medalY, flare * (1.2f + 2.4f * open), flare * (0.8f + 1.6f * open), -2 * spin,
                sky.accent2.at(0.36f * swirl));
        EventLight.nebula(canvas, mid, medalY, flare * (0.8f + 1.5f * open), flare * (0.55f + 1.0f * open), 3 * spin + 70,
                sky.white.at(0.2f * swirl));
        EventLight.flare(canvas, sky, mid, medalY, flare, SPARKS[size], elapsed - 120, FLARE_MS[size], 1f);
        streaks(canvas, plan, veilY, wide, tall, drift, elapsed, stage);
        if (landed < 0 || stage <= 0) return;

        float radius = 16f * (size + 2);
        int pixel = medalPixel(landed, size + 2);
        float breath = 0.5f + 0.5f * (float) Math.sin(elapsed / 700.0);
        float lit = dawn * stage;
        EventLight.glow(canvas, sky.accent, mid, medalY, radius * 1.9f + 5 * breath, 0.55f * lit);
        EventLight.glow(canvas, sky.accent2, mid, medalY, radius * 1.4f, 0.35f * lit);
        EventLight.rays(canvas, sky.accent2, mid, medalY, radius + 14, radius * 1.85f, elapsed, lit);
        ring(canvas, sky, mid, medalY, radius, landed, 0, stage);
        ring(canvas, sky, mid, medalY, radius, landed, 170, stage);
        canvas.strokeCircle(mid, medalY, radius + 5 + 1.5f * breath, 0.75f, sky.accent2.at(0.5f * lit));
        canvas.strokeCircle(mid, medalY, radius + 11 + 2.5f * breath, 0.5f, sky.accent2.at(0.22f * lit));
        EventLight.medal(canvas, plan.ring, plan.emblem, mid, medalY, pixel, stage);
        if (landed < 90) EventLight.sprite(canvas, plan.flash, mid, medalY, pixel, 0.9f * stage);
        if (landed < 260) EventLight.glow(canvas, sky.white, mid, medalY, radius * 1.6f, (1 - landed / 260f) * stage);
        glimmer(canvas, sky, mid + radius + 8, medalY - radius * 0.8f, radius * 0.2f, elapsed, 2_600, 0, lit);
        glimmer(canvas, sky, mid - radius - 9, medalY + radius * 0.5f, radius * 0.16f, elapsed, 3_400, 1_500, lit);

        float named = stage * UnlockAnimation.smooth(landed, 180, 520);
        float rise = (1 - UnlockAnimation.progress(landed, 180, 520)) * 6;
        EventSky.text(canvas, sky.white, named, plan.reward, mid, REWARD_Y[size] + rise, plan.rewardSize, CENTER);

        float drawn = UnlockAnimation.progress(landed, 260, 640)
                * (1 - UnlockAnimation.smooth(elapsed, TOTAL_MS - LEAVE_MS - 80, TOTAL_MS - LEAVE_MS + 140));
        sky.beam(canvas, mid, LINE_Y[size], LINE_HALF[size] * drawn, sky.accent2, 0.9f * stage);
        EventLight.glow(canvas, sky.accent, mid, LINE_Y[size], LINE_HALF[size] * drawn * 0.7f, 3, 0.3f * stage);
        sky.glint(canvas, mid - LINE_HALF[size] * 0.8f, mid + LINE_HALF[size] * 0.8f, LINE_Y[size], landed - 1_500, 800, stage);

        float lastAlpha = stage * UnlockAnimation.smooth(landed, 600, 850);
        float lastY = LAST_Y[size];
        if (popup.leaf() > 0) {
            int step = Math.round(UnlockAnimation.progress(landed, 650, 1_650) * COUNT_STEPS);
            float amount = plan.countWidths[step];
            float left = mid - (amount + 5 + 18) / 2;
            EventSky.text(canvas, sky.white, lastAlpha, plan.counts[step], left, lastY, 20, LEFT);
            if (plan.leaf != null && lastAlpha > 0) {
                canvas.drawImage(plan.leaf, canvas.metrics().snap(left + amount + 5), canvas.metrics().snap(lastY - 9.5f), 18, 18,
                        lastAlpha);
            }
        } else if (plan.last != null) {
            float left = mid - (plan.lastWidth + (plan.guild ? 11 : 0)) / 2;
            if (plan.guild) EventSky.mark(canvas, Mark.BANNER, left + 3.5f, lastY, 1, sky.accent2.at(0.8f * lastAlpha));
            EventSky.text(canvas, sky.white, EventSky.BODY * lastAlpha, plan.last, left + (plan.guild ? 11 : 0), lastY, 10, LEFT);
        }
        EventSky.text(canvas, sky.accent, 0.85f * stage * UnlockAnimation.smooth(landed, 700, 950), plan.name, mid, NAME_Y[size], 10,
                CENTER);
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
        canvas.strokeCircle(cx, cy, radius * (0.9f + 2.1f * t), 0.5f + 1.5f * fade, (delay == 0 ? sky.accent2 : sky.white)
                .at(fade * a));
    }

    private static void glimmer(UiCanvas canvas, EventSky sky, float x, float y, float size, long elapsed, long every,
            long offset, float a) {
        long since = (elapsed + offset) % every;
        if (since >= 700 || a <= 0) return;
        float seen = (float) Math.sin(Math.PI * since / 700);
        EventLight.sparkle(canvas, sky.white, x, y, size * (0.6f + 0.4f * seen), 0.6f * seen * a);
    }

    private static void streaks(UiCanvas canvas, Plan plan, float veilY, float wide, float tall, long ms, long elapsed,
            float a) {
        if (a <= 0) return;
        int count = plan.guild ? 12 : 6;
        long every = plan.guild ? 300 : 440;
        float length = Math.min(wide * 0.3f, plan.guild ? 170 : 110);
        for (int i = 0; i < count; i++) {
            long age = elapsed - 700 - i * every;
            if (age < 0 || age >= 700) continue;
            float t = age / 700f;
            float fromX = plan.cx + wide * (spread(i, 0.618_034f) * 0.9f - 0.62f);
            float fromY = 8 + veilY * 0.8f * spread(i, 0.381_966f);
            float toX = fromX + length;
            float toY = fromY + length * 0.38f;
            float inside = Math.min(EventSky.strength(fromX, fromY, plan.cx, veilY, wide, tall, ms),
                    EventSky.strength(toX, toY, plan.cx, veilY, wide, tall, ms));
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
