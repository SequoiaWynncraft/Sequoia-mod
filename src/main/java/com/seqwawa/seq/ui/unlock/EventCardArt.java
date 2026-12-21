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
    static final long FLIGHT_MS = 520;
    static final long BURST_MS = 700;
    static final long LEAVE_MS = 380;
    static final float ROLL_MS = 120;
    static final float HIT_MS = 170;
    static final float OPEN_MS = HIT_MS + 260;
    static final float LINE_MS = 250;
    static final float HERO_MS = 310;
    static final float SMALL_MS = 430;
    static final float HAND_MS = 620;
    static final float HAND_GROWN = 0.9f;

    static final float ICON_Y = 22;
    static final float HERO_Y = 52;
    static final float LINE_Y = 72;
    static final float LINE_HALF = 104;
    static final float SECOND_Y = 90;
    static final float DEPTH = 98;
    static final float HALF = 130;
    static final float VEIL_Y = 62;
    static final float VEIL_TALL = 150;
    static final float SEEP_Y = 4;
    private static final float FLIGHT_Y = 12;
    private static final int SPARKS = 6;
    private static final int TAIL = 10;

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

    static float veilWide(float screenWidth) {
        return Math.max(200, Math.min(300, screenWidth * 0.44f));
    }

    static float opened(float at) {
        float seep = Motion.gather(Motion.span(at, 0, HIT_MS));
        float burst = Motion.snap(Motion.span(at, HIT_MS, OPEN_MS));
        float relax = Motion.smooth(Motion.span(at, HIT_MS + 120, HIT_MS + 560));
        return 0.2f + 0.16f * seep + 0.7f * burst - 0.06f * relax;
    }

    static float lowered(float at) {
        float seep = Motion.gather(Motion.span(at, 0, HIT_MS));
        float burst = Motion.snap(Motion.span(at, HIT_MS, OPEN_MS));
        float relax = Motion.smooth(Motion.span(at, HIT_MS + 120, HIT_MS + 560));
        return 0.3f + 0.12f * seep + 0.64f * burst - 0.06f * relax;
    }

    static float seeped(float at, float hit) {
        return Motion.settle(Motion.span(at, 0, 90)) * (0.86f + 0.14f * Motion.span(at, hit - 40, hit + 60));
    }

    static float poured(float at, float hit) {
        return 1 - Motion.settle(Motion.span(at, 0, hit * 0.8f));
    }

    static float glide(float flown) {
        if (flown <= 0) return 0f;
        if (flown >= 1) return 1f;
        float hang = 0.2f;
        if (flown < hang) return 0.03f * flown / hang;
        return 0.03f + 0.97f * (float) Math.pow((flown - hang) / (1 - hang), 2.3);
    }

    private static final class Plan {
        EventCard card;
        float screenWidth;
        EventSky sky;
        Bar main;
        Bar second;
        long mainTick;
        boolean gained;
        boolean carries;
        float fromX;
        float toX;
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
            gained = false;
            carries = false;
            if (main == null) return;
            gained = main.to() > main.from();
            fromX = cx - LINE_HALF + 2 * LINE_HALF * main.ratio(main.from());
            toX = cx - LINE_HALF + 2 * LINE_HALF * main.ratio(main.to());
            carries = gained && ring != null && main.ratio(main.to()) >= 1;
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

    static void draw(UiCanvas canvas, EventCard card, float at, float screenWidth, float handY) {
        long total = duration(card);
        if (at < 0 || at >= total) return;
        Plan plan = plan(card, screenWidth);
        EventSky sky = plan.sky;
        float mid = plan.cx;
        boolean hands = handY > 0;
        float leaving = hands ? -1 : at - (total - LEAVE_MS);
        float handing = hands ? at - (total - HAND_MS) : -1;

        float shut = Motion.rush(Motion.span(leaving, 150, LEAVE_MS));
        float drawnIn = hands ? 1 - (1 - HAND_GROWN) * Motion.smooth(Motion.span(handing, 300, HAND_MS)) : 1 - 0.75f * shut;
        float wide = veilWide(screenWidth) * opened(at + 20) * drawnIn;
        float tall = VEIL_TALL * lowered(at - 20) * drawnIn;
        float sunk = Motion.snap(Motion.span(at - 20, HIT_MS, OPEN_MS)) * (1 - shut);
        float veil = seeped(at, HIT_MS) * (1 - Motion.gather(Motion.span(leaving, 260, LEAVE_MS)));
        float out = Motion.settle(Motion.span(at, HIT_MS - 20, HIT_MS + 700)) * (1 - Motion.smooth(Motion.span(leaving, 0, 260)));
        float pulse = Motion.strike(at - HIT_MS, 30, 150);
        float depth = (Motion.smooth(Motion.span(at, HIT_MS, HIT_MS + 450)) + 0.5f * pulse) * (1 - Motion.span(leaving, 100, 260));
        sky.night(canvas, mid, Motion.mix(SEEP_Y, VEIL_Y, sunk) - 24 * poured(at, HIT_MS), wide, tall, ICON_Y, at, veil, out,
                depth, 0, 1, 1.4f * pulse,
                plan.text, plan.texts);

        float landed = at - HIT_MS;
        if (landed < 0) {
            EventLight.gather(canvas, sky, mid, ICON_Y, 24, 5, Motion.span(at, 50, HIT_MS), veil);
            EventLight.pinpoint(canvas, sky, mid, ICON_Y, Motion.rush(Motion.span(at, 30, HIT_MS)), 1f);
            return;
        }
        EventLight.burst(canvas, sky, mid, ICON_Y, 26, SPARKS, landed, 1f);
        flight(canvas, plan, at, screenWidth);

        float pop = Motion.spring(Motion.span(landed, 0, 360), 1.2f, 5.5f);
        float swell = Motion.arc(hands ? Motion.span(handing, 60, 150) : Motion.span(leaving, 110, 190));
        float gone = Motion.rush(hands ? Motion.span(handing, 120, 270) : Motion.span(leaving, 170, 290));
        float pixel = 2 * (0.35f + 0.65f * pop) * (1 + 0.1f * swell) * (1 - gone);
        float iconY = ICON_Y - 4 * (1 - pop);
        float shown = Motion.span(landed, 0, 40);
        EventLight.glow(canvas, sky.accent, mid, iconY, 24, 0.5f * Math.min(1f, pop) * (1 - gone));
        if (plan.icon != null && plan.icon.width() <= 32) {
            EventLight.sprite(canvas, plan.icon, mid, iconY, pixel, shown);
        } else if (pixel > 0) {
            EventSky.mark(canvas, Mark.STAR, mid, iconY, pixel * 1.5f, sky.accent.at(shown));
        }
        float hot = 1 - Motion.span(landed, 0, 200);
        EventLight.glow(canvas, sky.white, mid, iconY, 22, hot * hot);
        if (!hands) EventLight.pinpoint(canvas, sky, mid, ICON_Y, 0.8f * Motion.arc(Motion.span(leaving, 200, 300)), 1f);
        if (hands && !plan.carries) {
            carry(canvas, sky, mid, ICON_Y, mid, (ICON_Y + handY) / 2, mid, handY, handing,
                    Motion.smooth(Motion.span(handing, 150, 320)));
        }

        if (plan.main != null) body(canvas, plan, at, leaving, handing, handY);
        second(canvas, plan, mid, at, hands ? Motion.span(handing, 0, 120) : Motion.span(leaving, 0, 110));
    }

    private static void flight(UiCanvas canvas, Plan plan, float at, float screenWidth) {
        if (plan.main == null || !plan.gained) return;
        float flown = (at - (plan.mainTick - FLIGHT_MS)) / FLIGHT_MS;
        if (flown <= 0 || flown >= 1) return;
        EventSky sky = plan.sky;
        float startX = Math.min(plan.cx - LINE_HALF + 12, plan.fromX - 64);
        float seen = Motion.span(flown, 0, 0.14f);
        float headX = 0;
        float headY = 0;
        float lastX = 0;
        float lastY = 0;
        for (int i = 0; i <= TAIL; i++) {
            float along = glide(flown - i * 0.02f);
            float x = Motion.mix(startX, plan.fromX, along);
            float y = Motion.mix(FLIGHT_Y, LINE_Y, Motion.settle(Math.min(1f, along / 0.5f)));
            if (i == 0) {
                headX = x;
                headY = y;
                float night = EventSky.strength(x, y, plan.cx, VEIL_Y, veilWide(screenWidth), VEIL_TALL);
                seen *= Motion.span(night, 0.3f, 0.7f);
            } else if (Math.abs(x - lastX) + Math.abs(y - lastY) > 0.05f) {
                float fade = 1 - (i - 1) / (float) TAIL;
                canvas.strokeLine(lastX, lastY, x, y, 0.5f + 1.5f * fade, sky.star.at(seen * fade * fade));
            }
            lastX = x;
            lastY = y;
        }
        EventLight.glow(canvas, sky.star, headX, headY, 8, seen);
        EventLight.glow(canvas, sky.white, headX, headY, 3.2f, seen);
        EventLight.sparkle(canvas, sky.white, headX, headY, 4 + 6 * Motion.arc(Motion.span(flown, 0, 0.3f)), 0.8f * seen);
    }

    private static void carry(UiCanvas canvas, EventSky sky, float fromX, float fromY, float bendX, float bendY, float toX,
            float toY, float handing, float charge) {
        if (charge <= 0) return;
        float wind = 5 * Motion.arc(Motion.span(handing, 290, 390));
        float far = Math.max(1f, (float) Math.hypot(toX - fromX, toY - fromY));
        float startX = fromX - (toX - fromX) / far * wind;
        float startY = fromY - (toY - fromY) / far * wind;
        float headX = startX;
        float headY = startY;
        float lastX = startX;
        float lastY = startY;
        for (int i = 0; i <= TAIL; i++) {
            float along = (float) Math.pow(Motion.span(handing - i * 12, 330, HAND_MS), 1.7);
            float back = 1 - along;
            float x = back * back * startX + 2 * back * along * bendX + along * along * toX;
            float y = back * back * startY + 2 * back * along * bendY + along * along * toY;
            if (i == 0) {
                headX = x;
                headY = y;
            } else if (Math.abs(x - lastX) + Math.abs(y - lastY) > 0.05f) {
                float fade = 1 - (i - 1) / (float) TAIL;
                canvas.strokeLine(lastX, lastY, x, y, 0.6f + 2.4f * fade, sky.star.at(0.9f * fade * fade * charge));
            }
            lastX = x;
            lastY = y;
        }
        float grown = Motion.span(handing, 330, HAND_MS);
        EventLight.glow(canvas, sky.accent2, headX, headY, 14 + 14 * grown, 0.8f * charge);
        EventLight.glow(canvas, sky.white, headX, headY, 5 + 6 * grown, charge);
        EventLight.pinpoint(canvas, sky, headX, headY, charge, 1f);
    }

    private static void body(UiCanvas canvas, Plan plan, float at, float leaving, float handing, float handY) {
        EventSky sky = plan.sky;
        Bar bar = plan.main;
        float mid = plan.cx;
        float since = at - plan.mainTick;
        boolean ticked = since >= 0;
        boolean lands = ticked && plan.gained;
        boolean hands = handY > 0;
        boolean carries = hands && plan.carries;
        float left = mid - LINE_HALF;
        float right = mid + LINE_HALF;
        float endX = right + 10;

        float drawn = Motion.snap(Motion.span(at, LINE_MS, LINE_MS + 300));
        float back = hands ? Motion.smooth(Motion.span(handing, 0, 240)) : Motion.rush(Motion.span(leaving, 40, 210));
        float half = LINE_HALF * drawn * (carries ? 1 : 1 - back);
        float lineLeft = carries ? Motion.mix(left, right, back) : mid - half;
        float lineRight = carries ? right : mid + half;
        float line = Motion.span(at, LINE_MS, LINE_MS + 60);
        sky.beam(canvas, (lineLeft + lineRight) / 2, LINE_Y, (lineRight - lineLeft) / 2, sky.white, 0.3f * line);
        float tips = line * (1 - Motion.span(at, LINE_MS + 200, LINE_MS + 380));
        if (tips > 0) {
            EventLight.glow(canvas, sky.white, lineLeft, LINE_Y, 5, 1.4f, 0.9f * tips);
            EventLight.glow(canvas, sky.white, lineRight, LINE_Y, 5, 1.4f, 0.9f * tips);
        }

        boolean filling = at >= LINE_MS + 160;
        float headX = lands ? Motion.mix(plan.fromX, plan.toX, Motion.overshoot(Motion.span(since, 0, 240), 2.2f))
                : Motion.mix(left, plan.fromX, Motion.smooth(Motion.span(at, LINE_MS + 160, LINE_MS + 560)));
        headX = Math.min(headX, right);
        boolean full = filling && headX >= right - 0.01f;
        if (filling) sky.lit(canvas, Math.max(left, lineLeft), Math.min(headX, lineRight), LINE_Y, line);
        for (int i = 0; i < plan.markCount; i++) {
            float x = left + 2 * LINE_HALF * plan.marks[i];
            float seen = line * Math.min(1f, Math.min(x - lineLeft, lineRight - x) / 6f);
            if (seen <= 0) continue;
            boolean reached = filling && headX >= x;
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, x, LINE_Y, 1,
                    reached ? sky.accent2.at(seen) : sky.white.at(MUTED * seen));
        }

        float reward = Motion.span(at, LINE_MS + 190, LINE_MS + 250)
                * (1 - (carries ? Motion.span(handing, 300, 350) : hands ? Motion.span(handing, 0, 160) : Motion.span(leaving, 40, 160)));
        if (plan.ring != null) {
            float won = lands && plan.carries ? since : -1;
            float heat = carries ? Motion.smooth(Motion.span(handing, 100, 300)) : 0;
            float grown = (0.5f + 0.5f * Motion.spring(Motion.span(at, LINE_MS + 190, LINE_MS + 470), 1.1f, 5f)
                    + 0.35f * Motion.arc(Motion.span(won, 0, 280)) + 0.15f * heat) * (1 - 0.6f * Motion.span(handing, 290, 350));
            float shake = 0.7f * heat * (float) Math.sin(at * 0.11f);
            if (full) EventLight.glow(canvas, sky.accent2, endX, LINE_Y, 28 + 10 * heat, 0.7f * reward);
            EventLight.medal(canvas, plan.ring, plan.emblem, endX + shake, LINE_Y, grown, full ? reward : 0.85f * reward);
            float white = Math.max(0.9f * heat, won >= 0 ? 1 - Motion.span(won, 0, 260) : 0);
            if (plan.flash != null) EventLight.sprite(canvas, plan.flash, endX + shake, LINE_Y, grown, white * reward);
            if (won >= 0 && won < 520) {
                float ring = won / 520f;
                float fade = 1 - ring;
                canvas.strokeCircle(endX, LINE_Y, 16 + 22 * Motion.snap(ring), 0.5f + 1.2f * fade,
                        sky.accent2.at(fade * (float) Math.sqrt(fade) * reward));
            }
        } else if (bar.end() > bar.start() || full) {
            EventSky.mark(canvas, full ? Mark.STAR : Mark.HOLLOW, right, LINE_Y, 1,
                    full ? sky.accent2.at(reward) : sky.white.at(MUTED * reward));
        }
        if (carries) {
            carry(canvas, sky, endX, LINE_Y, (endX + mid) / 2 + 12, Math.min(LINE_Y, handY) - 34, mid, handY, handing,
                    Motion.smooth(Motion.span(handing, 100, 320)));
        }

        if (lands && since < BURST_MS) spark(canvas, sky, headX, since, line);
        if (headX - left > 30 && !hands) sky.glint(canvas, left, headX, LINE_Y, since - 900, 600, line * (1 - back));

        float away = hands ? Motion.span(handing, 60, 200) : Motion.span(leaving, 70, 190);
        float hero = Motion.span(at, HERO_MS, HERO_MS + 110) * (1 - away);
        float heroY = HERO_Y - 6 * (1 - Motion.gather(Motion.span(at, HERO_MS, HERO_MS + 110)))
                + 2 * Motion.arc(Motion.span(at, HERO_MS + 110, HERO_MS + 230)) - 4 * Motion.gather(away);
        float thump = Motion.strike(at - (HERO_MS + 110), 20, 110);
        if (thump > 0) EventLight.glow(canvas, sky.white, mid, LINE_Y, plan.heroFromWidth / 2 + 14, 1.6f, 0.55f * thump * line);

        float heroWidth = ticked ? plan.heroToWidth : plan.heroFromWidth;
        float flash = lands ? 1 - Motion.span(since, 0, 700) : 0;
        if (flash > 0) EventLight.glow(canvas, sky.accent, mid, HERO_Y, heroWidth / 2 + 28, 22, 0.45f * flash * hero);
        if (lands && since < ROLL_MS) {
            float old = Motion.gather(Motion.span(since, 0, 70));
            float next = Motion.settle(Motion.span(since, 50, ROLL_MS));
            EventSky.text(canvas, sky.white, hero * (1 - old), plan.heroFrom, mid, heroY - 8 * old, 30, CENTER);
            EventSky.text(canvas, sky.white, hero * next, plan.heroTo, mid, heroY + 8 * (1 - next), 30, CENTER);
            EventSky.text(canvas, sky.accent2, hero * next, plan.heroTo, mid, heroY + 8 * (1 - next), 30, CENTER);
        } else {
            String count = ticked ? plan.heroTo : plan.heroFrom;
            float hop = lands ? 3 * Motion.arc(Motion.span(since, ROLL_MS, ROLL_MS + 200)) : 0;
            EventSky.text(canvas, sky.white, hero, count, mid, heroY - hop, 30, CENTER);
            if (flash > 0) EventSky.text(canvas, sky.accent2, flash * hero, count, mid, heroY - hop, 30, CENTER);
        }
        float beside = Motion.span(at, HERO_MS + 90, HERO_MS + 260) * (1 - away);
        EventSky.text(canvas, sky.white, MUTED * beside, plan.goal, mid + heroWidth / 2 + 5, HERO_Y + 7 - 4 * Motion.gather(away), 10,
                LEFT);
        if (plan.card.you() == null) {
            EventSky.mark(canvas, Mark.BANNER, mid - heroWidth / 2 - 13, heroY, 2, sky.accent2.at(0.8f * hero));
        }
    }

    private static void second(UiCanvas canvas, Plan plan, float mid, float at, float gone) {
        EventSky sky = plan.sky;
        float a = Motion.smooth(Motion.span(at, SMALL_MS, SMALL_MS + 220)) * (1 - gone);
        if (a <= 0) return;
        float cy = SECOND_Y + 4 * (1 - Motion.settle(Motion.span(at, SMALL_MS, SMALL_MS + 260))) + 3 * gone;
        float x = mid - plan.rowWidth / 2;
        EventSky.text(canvas, sky.accent, 0.9f * a, plan.name, x, cy, 10, LEFT);
        if (plan.second == null) return;
        float since = at - FIRST_TICK_MS;
        boolean ticked = since >= 0;
        boolean lands = ticked && plan.second.to() > plan.second.from();
        float flash = lands ? 1 - Motion.span(since, 0, 600) : 0;
        float hop = lands ? 2 * Motion.arc(Motion.span(since, 0, 180)) : 0;
        x += plan.nameWidth + 12;
        EventSky.mark(canvas, Mark.BANNER, x + 3.5f, cy, 1, sky.accent2.at(0.8f * a));
        if (lands && since < 280) {
            float lit = Motion.arc(since / 280f);
            EventLight.sparkle(canvas, sky.white, x + 3.5f, cy, 4 + 4 * lit, 0.8f * lit * a);
        }
        String count = ticked ? plan.secondTo : plan.secondFrom;
        EventSky.text(canvas, sky.white, EventSky.BODY * a, count, x + 11, cy - hop, 10, LEFT);
        if (flash > 0) EventSky.text(canvas, sky.accent2, flash * a, count, x + 11, cy - hop, 10, LEFT);
        EventSky.text(canvas, sky.white, MUTED * a, plan.secondGoal, x + 11 + plan.secondWidth + 4, cy, 10, LEFT);
    }

    private static void spark(UiCanvas canvas, EventSky sky, float head, float since, float a) {
        float t = since / BURST_MS;
        float fade = 1 - t;
        EventLight.glow(canvas, sky.accent2, head, LINE_Y, 8 + 14 * Motion.settle(t), 0.8f * fade * a);
        float run = Motion.snap(Motion.span(since, 0, 220));
        EventLight.glow(canvas, sky.white, head - 24 * run, LINE_Y, 10 + 22 * run, 1.5f, 0.6f * (1 - Motion.span(since, 0, 320)) * a);
        float flash = 1 - Motion.span(since, 0, 260);
        EventLight.glow(canvas, sky.white, head, LINE_Y, 10, flash * flash * a);
        EventLight.sparkle(canvas, sky.white, head, LINE_Y, 11 + 17 * Motion.snap(Motion.span(since, 0, 160)), flash * flash * a);
        for (int i = 0; i < SPARKS; i++) {
            float seed = (i * 0.618_034f + 0.23f) % 1f;
            float flown = Motion.span(since, 0, 400 + 200 * seed);
            if (flown >= 1) continue;
            double angle = -Math.PI * (0.12 + 0.76 * (i + seed * 0.6) / SPARKS);
            float reach = (11 + 10 * seed) * Motion.settle(flown);
            float left = 1 - flown;
            EventLight.glow(canvas, i % 2 == 0 ? sky.white : sky.star, head + (float) Math.cos(angle) * reach * 1.4f,
                    LINE_Y + (float) Math.sin(angle) * reach + 10 * flown * flown, 1.6f, left * left * a);
        }
    }
}
