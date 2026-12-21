package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.ui.unlock.EventCardArt.P;
import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;

final class EventCeremonyArt {

    static final long TOTAL_MS = UnlockAnimation.CEREMONY_MS;
    static final long ARRIVE_MS = 300;
    static final long GROW_MS = 520;
    static final long LAND_MS = 420;
    static final long SETTLE_MS = TOTAL_MS - 1_700;
    static final long SHRINK_MS = TOTAL_MS - 900;
    static final long LEAVE_MS = TOTAL_MS - 350;
    static final int COMPACT_HEIGHT = 152;
    static final int PERSONAL_HEIGHT = 184;
    static final int GUILD_HEIGHT = 226;
    static final int PERSONAL_WIDTH = 416;
    static final int FULL_FROM = 216;
    static final int GRAND_FROM = 300;
    private static final int[] HEIGHT = {COMPACT_HEIGHT, PERSONAL_HEIGHT, GUILD_HEIGHT};
    private static final int[] MEDAL_Y = {58, 76, 92};
    private static final int[] REWARD_Y = {110, 144, 180};
    private static final int[] LAST_Y = {132, 166, 206};
    private static final int COUNT_STEPS = 24;
    private static final int SPARKLE_FRAMES = 3;

    private EventCeremonyArt() {}

    static boolean guild(UnlockPopup popup) {
        return popup.event().you() == null;
    }

    static int size(UnlockPopup popup, float screenHeight) {
        if (guild(popup) && screenHeight >= GRAND_FROM) return 2;
        return screenHeight >= FULL_FROM ? 1 : 0;
    }

    static float height(UnlockPopup popup, float screenHeight) {
        return Math.min(HEIGHT[size(popup, screenHeight)], guild(popup) ? screenHeight : screenHeight - 2 * EventCardArt.TOP);
    }

    static float width(UnlockPopup popup, float screenWidth) {
        if (guild(popup)) return screenWidth;
        return Math.max(EventCardArt.width(screenWidth), PixelArt.snap(Math.min(PERSONAL_WIDTH, screenWidth - 12 * P), P));
    }

    private static final class Plan {
        UnlockPopup popup;
        float screenWidth;
        float screenHeight;
        EventSky sky;
        boolean guild;
        boolean grand;
        float cardX;
        float cardW;
        float cardH;
        float stageX;
        float stageY;
        float stageW;
        float stageH;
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
        final UiImage[] sparkles = new UiImage[SPARKLE_FRAMES];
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
            grand = size == 2;
            cardW = EventCardArt.width(width);
            cardH = EventCardArt.ONE_LINE * P;
            cardX = PixelArt.snap((width - cardW) / 2, P);
            stageW = width(shown, width);
            stageH = height(shown, height);
            stageX = guild ? 0 : PixelArt.snap((width - stageW) / 2, P);
            stageY = guild ? 0 : EventCardArt.TOP;
            medalPixel = size + 2;
            medalY = MEDAL_Y[size];
            rewardY = REWARD_Y[size];
            lastY = LAST_Y[size];
            name = PixelArt.fit(event.name(), cardW - 24, 10);
            String tier = shown.tier() == null ? "gold" : shown.tier();
            ring = PixelArt.asset("unlock_medal_ring_" + tier);
            emblem = PixelArt.asset(shown.icon());
            flash = PixelArt.asset("unlock_medal_ring_flash");
            leaf = PixelArt.asset("leaf_glyph");
            for (int i = 0; i < SPARKLE_FRAMES; i++) sparkles[i] = PixelArt.asset("unlock_sparkle_" + i);

            boolean named = shown.detail() != null && !shown.detail().isBlank();
            reward = named ? shown.detail() : shown.title() == null ? "" : shown.title();
            float room = stageW - 32;
            rewardSize = grand && PixelArt.measure(reward, 30) <= room ? 30 : PixelArt.measure(reward, 20) <= room ? 20 : 10;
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
            float handedHeight) {
        if (elapsed < 0 || elapsed >= TOTAL_MS) return;
        Plan plan = plan(popup, screenWidth, screenHeight);
        EventSky sky = plan.sky;
        boolean handedOver = handedHeight > 0;
        float cardH = handedOver ? handedHeight : plan.cardH;
        long start = handedOver ? 0 : ARRIVE_MS;
        long since = elapsed - start;
        long landed = since - LAND_MS;

        float grown = UnlockAnimation.progress(elapsed, start, start + GROW_MS)
                * (1 - smooth(elapsed, SHRINK_MS, LEAVE_MS));
        float dawn = smooth(elapsed, start + 100, start + LAND_MS + 500) * (1 - smooth(elapsed, SETTLE_MS, SHRINK_MS));
        float shown = UnlockAnimation.fadeOut(elapsed, TOTAL_MS, TOTAL_MS - LEAVE_MS);
        float stage = shown * smooth(elapsed, start + 120, start + 420) * (1 - smooth(elapsed, SETTLE_MS + 300, SHRINK_MS));

        float slide = handedOver ? 0 : (1 - UnlockAnimation.progress(elapsed, 0, ARRIVE_MS)) * (cardH + 16);
        float x = canvas.metrics().snap(plan.cardX + (plan.stageX - plan.cardX) * grown);
        float y = canvas.metrics().snap(EventCardArt.TOP + (plan.stageY - EventCardArt.TOP) * grown - slide);
        float w = canvas.metrics().snap(plan.cardW + (plan.stageW - plan.cardW) * grown);
        float h = canvas.metrics().snap(cardH + (plan.stageH - cardH) * grown);
        float mid = x + w / 2;

        if (plan.guild) canvas.fillRect(0, 0, screenWidth, screenHeight, sky.deep.at(0.45f * dawn * shown));
        sky.panel(canvas, x, y, w, h, elapsed, shown, dawn, plan.text, plan.texts);
        streaks(canvas, plan, x, y, w, h, since, stage);
        EventSky.text(canvas, sky.accent, shown, plan.name, mid, y + EventCardArt.NAME_Y, 10, CENTER);

        float medalY = y + Math.min(plan.medalY, h - 14);
        if (since >= 0 && landed < 0) {
            float flight = since / (float) LAND_MS;
            float fromX = handedOver ? plan.cardX + plan.cardW - EventCardArt.END_INSET : x + w * 0.12f;
            float fromY = handedOver ? EventCardArt.TOP + EventCardArt.LINE_Y : y + 5;
            sky.comet(canvas, fromX, fromY, (fromX + mid) / 2, Math.min(fromY, medalY) - 14, mid, medalY, flight * flight,
                    shown);
        }
        if (landed < 0 || stage <= 0) return;

        int pixel = medalPixel(landed, plan.medalPixel);
        float radius = 16f * plan.medalPixel;
        float breath = 0.5f + 0.5f * (float) Math.sin(elapsed / 700.0);
        EventSky.glow(canvas, sky.accent, mid, medalY, radius * 2.1f + 6 * breath, 0.9f * dawn * stage);
        sky.rays(canvas, mid, medalY, radius + 16, radius * 1.75f, elapsed, dawn * stage);
        ring(canvas, sky, mid, medalY, radius, landed, 0, stage);
        ring(canvas, sky, mid, medalY, radius, landed, 170, stage);
        canvas.strokeCircle(mid, medalY, radius + 5 + 1.5f * breath, 1, sky.accent2.at(0.55f * dawn * stage));
        canvas.strokeCircle(mid, medalY, radius + 11 + 2.5f * breath, 0.5f, sky.accent2.at(0.25f * dawn * stage));
        EventSky.medal(canvas, plan.ring, plan.emblem, mid, medalY, pixel, stage);
        if (landed < 90 && plan.flash != null) {
            canvas.drawImage(plan.flash, mid - 16 * pixel, medalY - 16 * pixel, 32 * pixel, 32 * pixel, 0.9f * stage);
        }
        sparkle(canvas, plan, mid - radius - 12, medalY - radius * 0.55f, elapsed, 0, stage * dawn);
        sparkle(canvas, plan, mid + radius + 6, medalY - radius * 0.8f, elapsed, 1, stage * dawn);
        sparkle(canvas, plan, mid + radius + 10, medalY + radius * 0.35f, elapsed, 2, stage * dawn);
        sparkle(canvas, plan, mid - radius - 8, medalY + radius * 0.5f, elapsed, 1, stage * dawn);

        float named = stage * smooth(landed, 180, 520);
        if (named <= 0 || h < plan.rewardY + 10) return;
        float rise = (1 - UnlockAnimation.progress(landed, 180, 520)) * 5;
        EventSky.text(canvas, sky.white, named, plan.reward, mid, y + plan.rewardY + rise, plan.rewardSize, CENTER);

        float lastAlpha = stage * smooth(landed, 600, 850);
        if (lastAlpha <= 0 || h < plan.lastY + 8) return;
        float lastY = y + plan.lastY;
        if (popup.leaf() > 0) {
            int step = Math.round(UnlockAnimation.progress(landed, 650, 1_650) * COUNT_STEPS);
            float amount = plan.countWidths[step];
            float left = mid - (amount + 5 + 18) / 2;
            EventSky.text(canvas, sky.white, lastAlpha, plan.counts[step], left, lastY, 20, LEFT);
            if (plan.leaf != null) {
                canvas.drawImage(plan.leaf, canvas.metrics().snap(left + amount + 5), canvas.metrics().snap(lastY - 9.5f), 18, 18,
                        lastAlpha);
            }
        } else if (plan.last != null) {
            float left = mid - (plan.lastWidth + (plan.guild ? 11 : 0)) / 2;
            if (plan.guild) EventSky.mark(canvas, Mark.BANNER, left + 3.5f, lastY, 1, sky.accent2.at(0.8f * lastAlpha));
            EventSky.text(canvas, sky.white, MUTED * lastAlpha, plan.last, left + (plan.guild ? 11 : 0), lastY, 10, LEFT);
        }
    }

    private static float smooth(long elapsed, long from, long to) {
        if (elapsed <= from) return 0f;
        if (elapsed >= to) return 1f;
        float t = (elapsed - from) / (float) (to - from);
        return t * t * (3 - 2 * t);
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

    private static void sparkle(UiCanvas canvas, Plan plan, float x, float y, long elapsed, int phase, float a) {
        UiImage frame = plan.sparkles[(int) ((elapsed / 300 + phase) % SPARKLE_FRAMES)];
        if (frame == null || a <= 0) return;
        float side = 7f * (plan.medalPixel - 1);
        canvas.drawImage(frame, canvas.metrics().snap(x), canvas.metrics().snap(y), side, side, Math.min(1f, a));
    }

    private static void streaks(UiCanvas canvas, Plan plan, float x, float y, float w, float h, long since, float a) {
        if (a <= 0 || h < 60) return;
        int count = plan.guild ? 16 : 7;
        long every = plan.guild ? 250 : 400;
        float length = Math.min(w * 0.4f, plan.guild ? 220 : 150);
        float drop = Math.min(h - 16, length * 0.42f);
        for (int i = 0; i < count; i++) {
            long age = since - 150 - i * every;
            if (age < 0 || age >= 700) continue;
            float t = age / 700f;
            float fromX = x + 6 + (w - length - 12) * spread(i, 0.61803f);
            float fromY = y + 5 + (h - drop - 12) * spread(i, 0.38197f) * 0.6f;
            plan.sky.streak(canvas, fromX, fromY, fromX + length, fromY + drop, t, a * (float) Math.sin(Math.PI * t));
        }
    }

    private static float spread(int index, float step) {
        float value = (index + 1) * step;
        return value - (float) Math.floor(value);
    }
}
