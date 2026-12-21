package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.ui.unlock.PixelArt.*;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.CombatState;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.ui.theme.UiColor;
import com.seqwawa.seq.ui.unlock.UnlockAnimation.Frame;
import com.seqwawa.seq.ui.unlock.UnlockPopup.Kind;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

public final class UnlockOverlay {

    enum MedalStyle {
        RING("unlock_medal_ring_", 32, 29),
        BADGE("unlock_medal_", 32, 27),
        RIBBON("unlock_medal_ribbon_", 42, 30);

        final String prefix;
        final int height;
        final int titleBelow;

        MedalStyle(String prefix, int height, int titleBelow) {
            this.prefix = prefix;
            this.height = height;
            this.titleBelow = titleBelow;
        }
    }

    static final MedalStyle MEDAL_STYLE = MedalStyle.RING;

    static final float SMALL_PIXEL = 2;
    static final float BIG_PIXEL = 3;
    static final int MAX_TOASTS = 3;
    static final int MAX_WAITING = 8;
    static final float TOAST_WIDTH = 92 * SMALL_PIXEL;
    static final float TOAST_HEIGHT = 26 * SMALL_PIXEL;
    static final float CARD_MAX_WIDTH = 160 * SMALL_PIXEL;
    static final float CARD_MAX_HEIGHT = 50 * SMALL_PIXEL;
    private static final int LEAVES = 10;
    private static final int EMBERS = 28;
    private static final float[][] STARS = {
        {0.12f, 0.18f}, {0.84f, 0.14f}, {0.22f, 0.62f}, {0.78f, 0.58f}, {0.06f, 0.4f},
        {0.93f, 0.36f}, {0.32f, 0.08f}, {0.66f, 0.86f}, {0.4f, 0.9f}, {0.58f, 0.06f},
    };

    private final LongSupplier clock;
    private final Consumer<UnlockPopup> onStart;
    private final BooleanSupplier inCombat;
    private final Deque<UnlockPopup> waitingToasts = new ArrayDeque<>();
    private final Deque<UnlockPopup> waitingCentre = new ArrayDeque<>();
    private final List<Playing> toasts = new ArrayList<>();
    private final Consumer<EventCardArt.Cue> onCue;
    private Playing centre;
    private Playing cued;
    private long cuedMs;

    UnlockOverlay(LongSupplier clock, Consumer<UnlockPopup> onStart, BooleanSupplier inCombat) {
        this(clock, onStart, inCombat, cue -> {});
    }

    UnlockOverlay(LongSupplier clock, Consumer<UnlockPopup> onStart, BooleanSupplier inCombat,
            Consumer<EventCardArt.Cue> onCue) {
        this.clock = clock;
        this.onStart = onStart;
        this.inCombat = inCombat;
        this.onCue = onCue;
    }

    public static UnlockOverlay getInstance() {
        return SessionManager.getInstance().current().popups();
    }

    public static UnlockOverlay create() {
        return new UnlockOverlay(
                () -> UnlockPreview.isRunning() ? UnlockPreview.animationMs() : System.nanoTime() / 1_000_000L,
                UnlockOverlay::playSound, CombatState::inCombat, UnlockOverlay::playCue);
    }

    record Playing(UnlockPopup popup, long startedAtMs) {}

    public synchronized void enqueue(UnlockPopup popup) {
        if (popup == null) return;
        Deque<UnlockPopup> queue = popup.kind() == Kind.TOAST ? waitingToasts : waitingCentre;
        queue.addLast(popup);
        while (queue.size() > MAX_WAITING) queue.removeFirst();
    }

    public synchronized boolean isIdle() {
        return centre == null && toasts.isEmpty() && waitingCentre.isEmpty() && waitingToasts.isEmpty();
    }

    public synchronized void clear() {
        waitingToasts.clear();
        waitingCentre.clear();
        toasts.clear();
        centre = null;
    }

    synchronized List<Playing> advance(long now) {
        toasts.removeIf(playing -> now - playing.startedAtMs() >= UnlockAnimation.duration(Kind.TOAST));
        while (toasts.size() < MAX_TOASTS && !waitingToasts.isEmpty()) {
            Playing started = new Playing(waitingToasts.removeFirst(), now);
            toasts.add(started);
            onStart.accept(started.popup());
        }
        if (centre != null && now - centre.startedAtMs() >= UnlockAnimation.duration(centre.popup())) {
            centre = null;
        }
        boolean fighting = inCombat.getAsBoolean();
        if (fighting && centre != null && centre.popup().kind() == Kind.CEREMONY) {
            waitingCentre.addFirst(centre.popup());
            centre = null;
        }
        if (centre == null) {
            for (Iterator<UnlockPopup> waiting = waitingCentre.iterator(); waiting.hasNext(); ) {
                UnlockPopup next = waiting.next();
                if (fighting && next.kind() == Kind.CEREMONY) continue;
                waiting.remove();
                centre = new Playing(next, now);
                onStart.accept(next);
                break;
            }
        }
        List<Playing> visible = new ArrayList<>(toasts);
        if (centre != null) visible.add(centre);
        return visible;
    }

    public void render(UiCanvas canvas) {
        long now = clock.getAsLong();
        List<Playing> visible = advance(now);
        if (visible.isEmpty()) return;
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        for (Playing playing : visible) {
            if (playing.popup().kind() != Kind.CEREMONY) continue;
            long elapsed = now - playing.startedAtMs();
            Frame frame = UnlockAnimation.frame(Kind.CEREMONY, elapsed);
            if (frame.active()) drawCeremony(canvas, playing.popup(), frame, elapsed, width, height);
        }
        int toastIndex = 0;
        for (Playing playing : visible) {
            long elapsed = now - playing.startedAtMs();
            Frame frame = UnlockAnimation.frame(playing.popup().kind(), elapsed);
            if (playing.popup().kind() == Kind.CARD && playing.popup().event() != null) {
                EventCardArt.draw(canvas, playing.popup().event(), elapsed, width);
                cue(playing, elapsed);
                continue;
            }
            if (!frame.active()) continue;
            if (playing.popup().kind() == Kind.TOAST) {
                drawToast(canvas, playing.popup(), frame, width, cardBox(visible), toastIndex++);
            }
            if (playing.popup().kind() == Kind.CARD) drawCard(canvas, playing.popup(), frame, elapsed, width);
        }
    }

    private void cue(Playing playing, long elapsed) {
        long heard = cued == playing ? cuedMs : -1;
        cued = playing;
        cuedMs = elapsed;
        for (EventCardArt.Cue cue : EventCardArt.cues(playing.popup().event())) {
            if (heard < cue.atMs() && elapsed >= cue.atMs()) onCue.accept(cue);
        }
    }

    private static void drawToast(UiCanvas canvas, UnlockPopup popup, Frame frame, float screenWidth, CardBox card,
            int index) {
        float p = SMALL_PIXEL;
        float x = snap(screenWidth - 4 * p - TOAST_WIDTH + frame.slide() * (TOAST_WIDTH + 4 * p), p);
        float y = snap(toastTop(screenWidth, card) + index * (TOAST_HEIGHT + 3 * p), p);
        float a = frame.opacity();
        Color accent = color(CONTROL_SUCCESS);
        pixelPanel(canvas, x, y, TOAST_WIDTH, TOAST_HEIGHT, p, accent, a);
        iconTile(canvas, popup.icon(), x + 3 * p, y + 3 * p, 20 * p, p, accent, a);
        float textX = x + 26 * p;
        long counted = Math.round(popup.leaf() * frame.counter());
        leafAmount(canvas, "+" + UnlockPopup.formatCount(counted), textX, y + 10 * p, 20, a, p);
        float textRight = x + TOAST_WIDTH - 4 * p;
        fitted(canvas, popup.detail(), textX, y + 19 * p, textRight - textX, 10, color(TEXT_SECONDARY), a);
    }

    private static void medal(UiCanvas canvas, UnlockPopup popup, float x, float y, float scale, float a) {
        String tier = popup.tier() == null ? "gold" : popup.tier();
        sprite(canvas, MEDAL_STYLE.prefix + tier, x, y, 32, scale, a);
        if ("level".equals(tier)) {
            medalNumber(canvas, popup.level(), x, y, scale, a);
            return;
        }
        UiImage emblem = popup.icon() == null ? null : asset(popup.icon());
        if (emblem == null) return;
        int size = emblem.width();
        float offset = (32 - size) / 2f;
        sprite(canvas, popup.icon(), x + Math.round(offset) * scale, y + Math.round(offset) * scale, size, scale, a);
    }

    private static void drawCard(UiCanvas canvas, UnlockPopup popup, Frame frame, long elapsed, float screenWidth) {
        float p = SMALL_PIXEL;
        boolean milestone = popup.eyebrow() != null && popup.eyebrow().startsWith("Milestone");
        float w = Math.min(CARD_MAX_WIDTH, Math.max(110 * p, screenWidth - 16 * p));
        float h = milestone ? CARD_MAX_HEIGHT : 42 * p;
        float x = snap((screenWidth - w) / 2, p);
        float y = snap(6 * p - frame.slide() * (h + 12 * p), p);
        float a = frame.opacity();
        Color accent = color(tierToken(popup.tier()));
        pixelPanel(canvas, x, y, w, h, p, accent, a);

        float textX;
        float textRight = x + w - 5 * p;
        if (milestone) {
            float inset = (CARD_MAX_HEIGHT / p - MEDAL_STYLE.height) / 2;
            float medalX = x + inset * p;
            float medalY = snap(y + (h - MEDAL_STYLE.height * p) / 2, p);
            float medalCx = medalX + 16 * p;
            float medalCy = medalY + 16 * p;
            shine(canvas, x, y, w, h, p, elapsed, a);
            halo(canvas, popup.tier() == null ? "gold" : popup.tier(), medalX, medalY, p, a);
            medal(canvas, popup, medalX, medalY, p, a);
            starBurst(canvas, medalCx, medalCy, elapsed, p, a);
            twinkle(canvas, x + w - 12 * p, y + 8 * p, frame, 0, p, a);
            twinkle(canvas, x + w - 19 * p, y + 21 * p, frame, 1, p, a);
            textX = medalX + (32 + inset) * p;
            textRight -= 16 * p;
        } else {
            shine(canvas, x, y, w, h, p, elapsed, a);
            iconTile(canvas, popup.icon(), x + 5 * p, y + (h - 22 * p) / 2, 22 * p, p, accent, a);
            textX = x + 33 * p;
        }
        float textWidth = textRight - textX;
        outlinedText(canvas, fit(popup.eyebrow(), textWidth, 10), textX, y + 9 * p, 10, accent, a, HorizontalAlign.LEFT);
        outlinedText(canvas, fit(popup.title(), textWidth, 20), textX, y + 19 * p, 20, color(TEXT_PRIMARY), a,
                HorizontalAlign.LEFT);
        if (milestone && popup.detail() != null) {
            fitted(canvas, popup.detail(), textX, y + 28 * p, textWidth, 10, color(TEXT_SECONDARY), a);
        }
        drawReward(canvas, popup, textX, y + h - (milestone ? 11 : 10) * p, frame.counter(), a, p);
    }

    static void shine(UiCanvas canvas, float x, float y, float w, float h, float p, long elapsed, float a) {
        float t = UnlockAnimation.progress(elapsed, 320, 820);
        if (t <= 0 || t >= 1) return;
        int rows = Math.round(h / p) - 2;
        float band = 6 * p;
        float start = snap(x - band - rows * p / 2 + t * (w + band + rows * p), p);
        canvas.save();
        canvas.scissor(x + p, y + p, w - 2 * p, h - 2 * p);
        Color light = new Color(255, 255, 255, Math.round(46 * a));
        for (int row = 1; row <= rows; row++) {
            float rowX = start + Math.round((rows - row) / 2f) * p;
            canvas.fillRect(rowX, y + row * p, band, p, light);
        }
        canvas.restore();
    }

    private static void drawCeremony(
            UiCanvas canvas, UnlockPopup popup, Frame frame, long elapsed, float screenWidth, float screenHeight) {
        float p = screenHeight >= 300 ? BIG_PIXEL : SMALL_PIXEL;
        float a = frame.opacity();
        float dark = frame.backdrop();
        String tier = popup.tier() == null ? "gold" : popup.tier();
        EventCard event = popup.event();
        Color accent = event == null ? color(tierToken(popup.tier())) : event.look().accent();

        canvas.fillRect(0, 0, screenWidth, screenHeight, event == null
                ? new Color(6, 4, 10, Math.round(75 * dark))
                : withAlpha(event.look().deep(), 0.5f * dark));
        UiImage vignette = asset("unlock_vignette");
        if (vignette != null) canvas.drawImage(vignette, 0, 0, screenWidth, screenHeight, dark);

        for (int seed = 1; seed <= EMBERS; seed++) {
            float[] ember = UnlockAnimation.ember(seed, elapsed);
            if (ember == null) continue;
            float size = seed % 4 == 0 ? 2 * p : p;
            Color colour = switch (seed % 3) {
                case 0 -> accent;
                case 1 -> mix(accent, Color.WHITE, 0.6f);
                default -> new Color(255, 236, 170);
            };
            canvas.fillRect(snap(ember[0] * screenWidth, p), snap(ember[1] * screenHeight, p), size, size,
                    withAlpha(colour, 0.9f * a * dark));
        }
        for (int i = 0; i < STARS.length; i++) {
            if (elapsed < 250 + i * 90L) continue;
            int step = (int) ((elapsed / 150 + i) % 3);
            sprite(canvas, "unlock_sparkle_" + step, snap(STARS[i][0] * screenWidth, p), snap(STARS[i][1] * screenHeight, p),
                    7, p, 0.8f * a);
        }

        float cx = snap(screenWidth / 2, p);
        float cy = snap(ceremonyCentre(screenHeight, p), p);
        int[] shake = UnlockAnimation.shake(elapsed);
        float sx = shake[0] * p;
        float sy = shake[1] * p;

        float glow = 96 * p;
        float breath = (elapsed / 420) % 2 == 0 ? 1f : 0.82f;
        sprite(canvas, "unlock_glow_" + tier, cx - glow / 2 + sx, cy - glow / 2 + sy, 96, p, a * breath);
        float slow = 96 * (p - 1);
        sprite(canvas, "unlock_rays_" + UnlockAnimation.counterRaysFrame(elapsed), cx - slow / 2, cy - slow / 2, 96, p - 1,
                0.45f * a);
        float rays = 96 * p;
        sprite(canvas, "unlock_rays_" + frame.raysFrame(), cx - rays / 2, cy - rays / 2, 96, p, 0.8f * a);

        int ring = UnlockAnimation.ringFrame(elapsed);
        if (ring >= 0) sprite(canvas, "unlock_ring_" + ring, cx - 32 * p, cy - 32 * p, 64, p, a);

        if (elapsed > UnlockAnimation.LAND_MS) {
            float fade = elapsed > 3_000 ? Math.max(0, 1 - (elapsed - 3_000) / 1_500f) : 1f;
            String[] leaves = {"unlock_leaf_a", "unlock_leaf_b", "unlock_leaf_c"};
            for (int seed = 1; seed <= LEAVES; seed++) {
                int[] offset = UnlockAnimation.leafOffset(seed * 3, elapsed - UnlockAnimation.LAND_MS + 300);
                sprite(canvas, leaves[seed % leaves.length], cx + offset[0] * p - 3 * p, cy - 6 * p + offset[1] * p, 7, p,
                        a * fade);
            }
        }

        int scale = medalScaleFor(frame.medalScale(), p);
        if (scale > 0) {
            float mx = cx - 16 * scale + sx;
            float my = cy - 16 * scale + sy;
            medal(canvas, popup, mx, my, scale, a);
            if (UnlockAnimation.flashing(elapsed)) {
                sprite(canvas, MEDAL_STYLE.prefix + "flash", mx, my, 32, scale, 0.85f * a);
            }
        }
        if (elapsed > 400) {
            twinkle(canvas, cx - 30 * p, cy - 18 * p, frame, 0, p, a);
            twinkle(canvas, cx + 24 * p, cy - 24 * p, frame, 1, p, a);
            twinkle(canvas, cx + 27 * p, cy + 8 * p, frame, 2, p, a);
            twinkle(canvas, cx - 27 * p, cy + 12 * p, frame, 1, p, a);
        }

        if (event != null && popup.eyebrow() != null && elapsed > 300) {
            outlinedText(canvas, fit(popup.eyebrow(), screenWidth - 8 * p, 10 * (p - 1)), cx + sx, cy - 24 * p + sy,
                    10 * (p - 1), event.look().accentSecondary(), a, HorizontalAlign.CENTER);
        }
        String title = popup.title() == null ? "" : popup.title().toUpperCase(Locale.ROOT);
        float titleSize = 10 * p + 10;
        if (event != null && measure(title, titleSize) + 16 * p > screenWidth * 0.72f) titleSize -= 10;
        float titleY = cy + MEDAL_STYLE.titleBelow * p + sy;
        float bannerWidth = snap(measure(title, titleSize) + 16 * p, p) * UnlockAnimation.bannerOpen(elapsed);
        float bannerX = banner(canvas, cx + sx, titleY, snap(bannerWidth, p), BANNER_HEIGHT * p, p, accent, a);
        float titleX = bannerX + snap(bannerWidth, p) / 2;
        String typed = title.substring(0, UnlockAnimation.typedLetters(elapsed, title.length()));
        float titleLeft = titleX - outlinedInkWidth(title, titleSize) / 2;
        outlinedText(canvas, typed, titleLeft, titleY, titleSize, mix(accent, Color.WHITE, 0.35f), a, HorizontalAlign.LEFT);
        if (elapsed > 450 + UnlockAnimation.TYPE_MS_PER_LETTER * title.length() && popup.detail() != null) {
            outlinedText(canvas, event == null ? popup.detail() : fit(popup.detail(), screenWidth - 8 * p, 20), cx + sx,
                    titleY + 15 * p, 20, color(TEXT_PRIMARY), a, HorizontalAlign.CENTER);
        }
        if (popup.leaf() > 0 && elapsed > 1_100) {
            float chipHeight = 13 * p;
            float chipWidth = snap(rewardWidth(popup) + 10 * p, p);
            float chipX = snap(cx - chipWidth / 2, p);
            float chipY = snap(titleY + 22 * p, p);
            pixelPanel(canvas, chipX, chipY, chipWidth, chipHeight, p, color(CONTROL_SUCCESS), a);
            drawReward(canvas, popup, chipX + 5 * p, chipY + chipHeight / 2, frame.counter(), a, SMALL_PIXEL);
        }
    }

    private static float banner(UiCanvas canvas, float cx, float cy, float width, float height, float p, Color accent,
            float a) {
        if (width <= 0) return snap(cx, p);
        Color outline = withAlpha(mix(accent, Color.BLACK, 0.85f), a);
        Color band = withAlpha(mix(accent, Color.BLACK, 0.6f), a * 0.92f);
        Color tail = withAlpha(mix(accent, Color.BLACK, 0.75f), a * 0.92f);
        Color lit = withAlpha(mix(accent, Color.BLACK, 0.3f), a);
        float x = snap(cx - width / 2, p);
        float y = snap(cy - height / 2, p);
        int rows = Math.round(height / p);
        for (int side = 0; side < 2; side++) {
            float tx = side == 0 ? x - 5 * p : x + width - p;
            float ty = y + 3 * p;
            for (int row = 0; row < rows; row++) {
                for (int col = 0; col < 6; col++) {
                    int fromEnd = side == 0 ? col : 5 - col;
                    if (inNotch(row, rows, fromEnd)) continue;
                    boolean edge = row == 0 || row == rows - 1 || fromEnd == 0 || fromEnd == 5
                            || inNotch(row - 1, rows, fromEnd) || inNotch(row + 1, rows, fromEnd)
                            || inNotch(row, rows, fromEnd - 1);
                    canvas.fillRect(tx + col * p, ty + row * p, p, p, edge ? outline : tail);
                }
            }
        }
        canvas.fillRect(x, y, width, height, outline);
        canvas.fillRect(x + p, y + p, width - 2 * p, height - 2 * p, band);
        canvas.fillRect(x + p, y + p, width - 2 * p, p, lit);
        canvas.fillRect(x + p, y + height - 2 * p, width - 2 * p, p, withAlpha(Color.BLACK, 0.3f * a));
        return x;
    }

    static boolean inNotch(int row, int rows, int fromEnd) {
        int middle = rows / 2;
        int depth = row == middle - 1 || row == middle ? 2 : row == middle - 2 || row == middle + 1 ? 1 : 0;
        return fromEnd >= 0 && fromEnd < depth;
    }

    private static void drawReward(UiCanvas canvas, UnlockPopup popup, float x, float y, float counter, float a, float p) {
        if (popup.leaf() <= 0) return;
        float after = leafAmount(canvas, "+" + UnlockPopup.formatCount(Math.round(popup.leaf() * counter)), x, y, 20, a, p);
        if (popup.xp() > 0) {
            outlinedText(canvas, "+" + UnlockPopup.formatCount(Math.round(popup.xp() * counter)) + " XP",
                    after + 4 * p, y, 20, color(TEXT_SECONDARY), a, HorizontalAlign.LEFT);
        }
    }

    private static void starBurst(UiCanvas canvas, float cx, float cy, long elapsed, float p, float a) {
        float t = UnlockAnimation.progress(elapsed, 260, 1_000);
        if (t <= 0 || t >= 1) return;
        float distance = UnlockAnimation.steps(t, 8) * 26 * p;
        int step = t < 0.35f ? 2 : t < 0.7f ? 1 : 0;
        for (int i = 0; i < 6; i++) {
            double angle = Math.PI / 6 + i * Math.PI / 3;
            float sx = snap(cx + (float) Math.cos(angle) * distance - 3.5f * p, p);
            float sy = snap(cy + (float) Math.sin(angle) * distance * 0.7f - 3.5f * p, p);
            sprite(canvas, "unlock_sparkle_" + step, sx, sy, 7, p, a * (1 - t * t));
        }
    }

    private static float rewardWidth(UnlockPopup popup) {
        float p = SMALL_PIXEL;
        float width = measure("+" + UnlockPopup.formatCount(popup.leaf()), 20) + 2 * p + 16;
        if (popup.xp() > 0) width += 4 * p + measure("+" + UnlockPopup.formatCount(popup.xp()) + " XP", 20);
        return width;
    }

    private static void twinkle(UiCanvas canvas, float x, float y, Frame frame, int phase, float p, float a) {
        int step = (frame.bob() + phase) % 3;
        sprite(canvas, "unlock_sparkle_" + step, x, y, 7, p, a);
    }

    record CardBox(float width, float height) {
        static final CardBox USUAL = new CardBox(CARD_MAX_WIDTH, CARD_MAX_HEIGHT);
    }

    static float toastTop(float screenWidth) {
        return toastTop(screenWidth, CardBox.USUAL);
    }

    static float toastTop(float screenWidth, CardBox card) {
        boolean sideBySide = screenWidth >= Math.max(CARD_MAX_WIDTH, card.width()) + 2 * (TOAST_WIDTH + 16);
        return sideBySide ? 4 * SMALL_PIXEL : 6 * SMALL_PIXEL + Math.max(CARD_MAX_HEIGHT, card.height()) + 4 * SMALL_PIXEL;
    }

    static CardBox cardBox(List<Playing> visible) {
        for (Playing playing : visible) {
            EventCard card = playing.popup().event();
            if (playing.popup().kind() == Kind.CARD && card != null) {
                return new CardBox(EventCardArt.WIDTH * EventCardArt.P, EventCardArt.height(card) * EventCardArt.P);
            }
        }
        return CardBox.USUAL;
    }

    static final int BANNER_HEIGHT = 18;

    static int groupAbove() {
        return 16 + 1;
    }

    static int groupBelow() {
        return MEDAL_STYLE.titleBelow + 35;
    }

    static float ceremonyCentre(float screenHeight, float p) {
        return Math.max(groupAbove() * p + 4, screenHeight / 2 - (groupBelow() - groupAbove()) / 2f * p);
    }

    static int medalScaleFor(int scale, float p) {
        if (p >= BIG_PIXEL) return scale;
        return scale >= 4 ? 3 : Math.min(scale, 2);
    }

    public static UiColor tierToken(String tier) {
        if (tier == null) return ACCENT_PRIMARY;
        return switch (tier) {
            case "bronze" -> ACHIEVEMENT_BRONZE;
            case "silver" -> ACHIEVEMENT_SILVER;
            case "gold" -> ACHIEVEMENT_GOLD;
            case "platinum" -> ACHIEVEMENT_PLATINUM;
            case "diamond" -> ACHIEVEMENT_DIAMOND;
            case "obsidian" -> ACHIEVEMENT_OBSIDIAN;
            case "mythril" -> ACHIEVEMENT_MYTHRIL;
            case "level" -> CONTROL_SUCCESS;
            default -> ACCENT_PRIMARY;
        };
    }

    private static void playCue(EventCardArt.Cue cue) {
        if (SeqClient.mc == null || SeqClient.mc.getSoundManager() == null) return;
        SeqClient.mc.getSoundManager().play(cue.full()
                ? UiSound.create(SoundEvents.AMETHYST_BLOCK_CHIME, cue.pitch(), 1.0f)
                : UiSound.create(SoundEvents.EXPERIENCE_ORB_PICKUP, cue.pitch(), 0.4f));
    }

    private static void playSound(UnlockPopup popup) {
        if (SeqClient.mc == null || SeqClient.mc.getSoundManager() == null) return;
        if (popup.kind() == Kind.CARD && popup.event() != null) return;
        SimpleSoundInstance sound = switch (popup.kind()) {
            case TOAST -> UiSound.create(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.25f, 0.35f);
            case CARD -> UiSound.create(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 1.0f);
            case CEREMONY -> "level".equals(popup.tier())
                    ? UiSound.create(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.8f)
                    : SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.8f);
        };
        SeqClient.mc.getSoundManager().play(sound);
    }
}
