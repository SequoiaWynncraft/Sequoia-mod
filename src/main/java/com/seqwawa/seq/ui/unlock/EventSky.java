package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.BACKGROUND_POPUP;
import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_SUCCESS;
import static com.seqwawa.seq.ui.theme.UiColor.TEXT_PRIMARY;

import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.ui.unlock.EventCard.Look;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import com.seqwawa.seq.utils.rendering.UiCanvas.TextStyle;
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public final class EventSky {

    public static final float BODY = 0.8f;
    public static final float MUTED = 0.58f;

    static final int SHADES = 255;
    static final float OPAQUE = 0.95f;
    static final float FIELD_WIDTH = 720;
    static final float FIELD_HEIGHT = 420;
    static final float STAR_ALPHA = 0.62f;
    static final int REMEMBERED = 24;

    private static final int FONT_SIZES = 6;
    private static final double SLANT = Math.toRadians(-8);
    private static final float SLANT_COS = (float) Math.cos(SLANT);
    private static final float SLANT_SIN = (float) Math.sin(SLANT);
    private static final double STAR_TILT = Math.toRadians(-4);
    private static final float[][] LATTICES = {
        {116.5f, 70.5f, 12f, 20.5f},
        {168.5f, 48.5f, 65.5f, 43.5f},
        {74.5f, 56.5f, 30.5f, 6.5f},
        {95.5f, 36.5f, 3.5f, 25.5f},
    };
    private static final int GLOW_RINGS = 10;
    private static final int TAIL = 10;
    private static final float[] NO_TEXT = new float[0];
    private static final int RAYS = 20;

    private static final Map<Look, EventSky> BY_LOOK = new HashMap<>();
    private static final Map<GuildEvents.Theme, EventSky> BY_THEME = new HashMap<>();
    private static EventSky plain;

    public static final class Ink {
        private final int rgb;
        private final Color[] shades = new Color[SHADES + 1];
        private final TextStyle[][] styles = new TextStyle[FONT_SIZES * 3][];

        Ink(Color colour) {
            rgb = colour.getRGB() & 0xFFFFFF;
        }

        private static int step(float a) {
            return a >= 1 ? SHADES : a > 0 ? Math.round(a * SHADES) : 0;
        }

        public Color at(float a) {
            int step = step(a);
            Color shade = shades[step];
            if (shade == null) shades[step] = shade = new Color(rgb | step << 24, true);
            return shade;
        }

        TextStyle style(float size, HorizontalAlign align, float a) {
            int font = Math.max(1, Math.min(FONT_SIZES, Math.round(size / 10)));
            int row = (font - 1) * 3 + align.ordinal();
            TextStyle[] faded = styles[row];
            if (faded == null) styles[row] = faded = new TextStyle[SHADES + 1];
            int step = step(a);
            TextStyle style = faded[step];
            if (style == null) {
                faded[step] = style = new TextStyle(UiRenderer.FONT, font * 10, at(a), align, VerticalAlign.MIDDLE);
            }
            return style;
        }
    }

    public enum Mark {
        STAR("...#...", "...#...", "..###..", "#######", "..###..", "...#...", "...#..."),
        HOLLOW("...#...", "...#...", "..#.#..", "##...##", "..#.#..", "...#...", "...#..."),
        SPARK("..#..", "..#..", "#####", "..#..", "..#.."),
        BANNER("#######", "#######", "#######", "#######", "#######", "###.###", "##...##", "#.....#"),
        CREST(".#####.", "#######", "#######", "#######", ".#####.", "..###..", "...#...");

        final int width;
        final int height;
        private final int[] runs;

        Mark(String... rows) {
            width = rows[0].length();
            height = rows.length;
            int[] found = new int[rows.length * width * 3];
            int count = 0;
            for (int row = 0; row < rows.length; row++) {
                int start = rows[row].indexOf('#');
                while (start >= 0) {
                    int end = rows[row].indexOf('.', start);
                    if (end < 0) end = width;
                    found[count++] = row;
                    found[count++] = start;
                    found[count++] = end - start;
                    start = rows[row].indexOf('#', end);
                }
            }
            runs = Arrays.copyOf(found, count);
        }
    }

    public final Ink deep;
    public final Ink sky;
    public final Ink accent;
    public final Ink accent2;
    public final Ink star;
    public final Ink white = new Ink(Color.WHITE);
    public final Ink black = new Ink(Color.BLACK);

    private final float[] starX;
    private final float[] starY;
    private final float[] starGlow;
    private final float[] starPeriod;
    private final float[] starPhase;
    private final boolean[] starBig;

    private EventSky(Look look) {
        deep = new Ink(look.deep());
        sky = new Ink(look.sky());
        accent = new Ink(look.accent());
        accent2 = new Ink(look.accentSecondary());
        star = new Ink(look.star());

        long seed = look.hashCode() * 0x9E3779B97F4A7C15L;
        float shiftX = unit(seed, 1) * 120;
        float shiftY = unit(seed, 2) * 60;
        float cos = (float) Math.cos(STAR_TILT);
        float sin = (float) Math.sin(STAR_TILT);
        float[] xs = new float[512];
        float[] ys = new float[512];
        boolean[] big = new boolean[512];
        int count = 0;
        for (int lattice = 0; lattice < LATTICES.length; lattice++) {
            float stepX = LATTICES[lattice][0];
            float stepY = LATTICES[lattice][1];
            int index = 0;
            for (float gy = LATTICES[lattice][3] + shiftY - FIELD_HEIGHT; gy < FIELD_HEIGHT * 2; gy += stepY) {
                for (float gx = LATTICES[lattice][2] + shiftX - FIELD_WIDTH; gx < FIELD_WIDTH * 2; gx += stepX) {
                    long key = seed + lattice * 7_919L + index++ * 104_729L;
                    float jx = gx + (unit(key, 3) - 0.5f) * stepX * 0.6f;
                    float jy = gy + (unit(key, 4) - 0.5f) * stepY * 0.6f;
                    float sx = jx * cos - jy * sin;
                    float sy = jx * sin + jy * cos;
                    if (sx < 0 || sx >= FIELD_WIDTH || sy < 0 || sy >= FIELD_HEIGHT || count == xs.length) continue;
                    xs[count] = sx;
                    ys[count] = sy;
                    big[count++] = lattice < 2;
                }
            }
        }
        starX = Arrays.copyOf(xs, count);
        starY = Arrays.copyOf(ys, count);
        starBig = Arrays.copyOf(big, count);
        starGlow = new float[count];
        starPeriod = new float[count];
        starPhase = new float[count];
        for (int i = 0; i < count; i++) {
            long key = seed + i * 15_485_863L;
            starGlow[i] = (starBig[i] ? 0.75f : 0.5f) + unit(key, 5) * (starBig[i] ? 0.25f : 0.5f);
            starPeriod[i] = unit(key, 6) < 0.22f ? 2_600 + unit(key, 7) * 3_400 : 0;
            starPhase[i] = unit(key, 8);
        }
    }

    private static float unit(long seed, int salt) {
        long mixed = (seed ^ salt * 0xD6E8FEB86659FD93L) * 0xFF51AFD7ED558CCDL;
        mixed ^= mixed >>> 33;
        mixed *= 0xC4CEB9FE1A85EC53L;
        mixed ^= mixed >>> 33;
        return (mixed >>> 40) / (float) (1 << 24);
    }

    public static EventSky of(Look look) {
        EventSky known = BY_LOOK.get(look);
        if (known != null) return known;
        if (BY_LOOK.size() >= REMEMBERED) BY_LOOK.clear();
        EventSky made = new EventSky(look);
        BY_LOOK.put(look, made);
        return made;
    }

    public static EventSky of(GuildEvents.Theme theme) {
        if (theme == null) return plain();
        EventSky known = BY_THEME.get(theme);
        if (known != null) return known;
        if (BY_THEME.size() >= REMEMBERED) BY_THEME.clear();
        EventSky made = of(Look.of(theme));
        BY_THEME.put(theme, made);
        return made;
    }

    public static EventSky plain() {
        if (plain == null) plain = of(Look.PLAIN);
        return plain;
    }

    public static EventSky ofTheMod() {
        Color ground = color(BACKGROUND_POPUP);
        Color leaf = color(CONTROL_SUCCESS);
        return of(new Look(PixelArt.mix(ground, Color.WHITE, 0.06f), PixelArt.mix(ground, Color.BLACK, 0.35f), leaf,
                PixelArt.mix(leaf, Color.WHITE, 0.5f), color(TEXT_PRIMARY)));
    }

    public void panel(UiCanvas canvas, float x, float y, float w, float h, long ms, float a, float dawn) {
        panel(canvas, x, y, w, h, ms, a, dawn, NO_TEXT, 0);
    }

    public void panel(UiCanvas canvas, float x, float y, float w, float h, long ms, float a, float dawn, float[] text,
            int texts) {
        if (a <= 0 || w <= 0 || h <= 0) return;
        for (int spread = 5; spread >= 1; spread--) {
            canvas.fillRect(x - spread, y - spread + 2, w + 2 * spread, h + 2 * spread, black.at(0.045f * a));
        }
        slanted(canvas, x, y, w, h, deep.at(OPAQUE * a), sky.at(OPAQUE * a));
        if (dawn > 0) {
            canvas.fillVerticalGradient(x, y, w, h, sky.at(0.4f * dawn * a), accent.at(0.2f * dawn * a));
            float low = h * 0.45f;
            canvas.fillVerticalGradient(x, y + h - low, w, low, accent2.at(0), accent2.at(0.2f * dawn * a));
            float horizon = Math.min(9, h * 0.08f);
            canvas.fillVerticalGradient(x, y + h - horizon, w, horizon, accent2.at(0), accent2.at(0.45f * dawn * a));
        }
        stars(canvas, x, y, w, h, ms, a, dawn, text, texts);
        float edge = canvas.metrics().uiPixel();
        canvas.fillRect(x, y, w, edge, white.at(0.2f * a));
        canvas.fillRect(x, y + h - edge, w, edge, white.at(0.07f * a));
        canvas.fillRect(x, y + edge, edge, h - 2 * edge, white.at(0.11f * a));
        canvas.fillRect(x + w - edge, y + edge, edge, h - 2 * edge, white.at(0.11f * a));
    }

    private static void slanted(UiCanvas canvas, float x, float y, float w, float h, Color top, Color bottom) {
        float halfW = w / 2;
        float halfH = h / 2;
        float reach = Math.abs(SLANT_SIN) * halfW + SLANT_COS * halfH;
        canvas.save();
        canvas.translate(x + halfW, y + halfH);
        canvas.rotateDegrees((float) Math.toDegrees(SLANT));
        canvas.beginPath();
        canvas.moveTo(-SLANT_COS * halfW - SLANT_SIN * halfH, SLANT_SIN * halfW - SLANT_COS * halfH);
        canvas.lineTo(SLANT_COS * halfW - SLANT_SIN * halfH, -SLANT_SIN * halfW - SLANT_COS * halfH);
        canvas.lineTo(SLANT_COS * halfW + SLANT_SIN * halfH, -SLANT_SIN * halfW + SLANT_COS * halfH);
        canvas.lineTo(-SLANT_COS * halfW + SLANT_SIN * halfH, SLANT_SIN * halfW + SLANT_COS * halfH);
        canvas.closePath();
        canvas.fillCurrentPathWithVerticalGradient(-reach, 2 * reach, top, bottom);
        canvas.restore();
    }

    public void stars(UiCanvas canvas, float x, float y, float w, float h, long ms, float a, float lift, float[] text,
            int texts) {
        UiRenderMetrics metrics = canvas.metrics();
        float small = Math.max(metrics.uiPixel(), metrics.snap(0.5f));
        for (float tileY = 0; tileY < h; tileY += FIELD_HEIGHT) {
            for (float tileX = 0; tileX < w; tileX += FIELD_WIDTH) {
                for (int i = 0; i < starX.length; i++) {
                    float sx = tileX + starX[i];
                    float sy = tileY + starY[i];
                    if (sx < 3 || sy < 3 || sx > w - 4 || sy > h - 4 || behindText(sx - w / 2, sy, text, texts)) continue;
                    float glow = STAR_ALPHA * starGlow[i] * (1 + lift);
                    float wave = 0;
                    if (starPeriod[i] > 0) {
                        wave = 0.5f + 0.5f * (float) Math.sin((ms / starPeriod[i] + starPhase[i]) * Math.TAU);
                        glow *= 0.25f + 0.75f * wave;
                    }
                    float size = starBig[i] ? small * 2 : small;
                    float px = metrics.snap(x + sx);
                    float py = metrics.snap(y + sy);
                    canvas.fillRect(px, py, size, size, star.at(glow * a));
                    if (wave > 0.55f && starBig[i]) {
                        Color arm = star.at(glow * a * (wave - 0.55f));
                        canvas.fillRect(px - size, py, size, size, arm);
                        canvas.fillRect(px + size, py, size, size, arm);
                        canvas.fillRect(px, py - size, size, size, arm);
                        canvas.fillRect(px, py + size, size, size, arm);
                    }
                }
            }
        }
    }

    private static boolean behindText(float fromMiddle, float fromTop, float[] text, int texts) {
        for (int i = 0; i < texts * 4; i += 4) {
            if (fromMiddle >= text[i] && fromTop >= text[i + 1] && fromMiddle <= text[i + 2] && fromTop <= text[i + 3]) return true;
        }
        return false;
    }

    public static int keepClear(float[] text, int texts, float left, float top, float right, float bottom) {
        text[texts * 4] = left;
        text[texts * 4 + 1] = top;
        text[texts * 4 + 2] = right;
        text[texts * 4 + 3] = bottom;
        return texts + 1;
    }

    public static void glow(UiCanvas canvas, Ink ink, float cx, float cy, float radius, float a) {
        if (a <= 0 || radius <= 0) return;
        Color shade = ink.at(Math.min(1f, a) * 0.07f);
        for (int ring = 0; ring < GLOW_RINGS; ring++) {
            canvas.fillCircle(cx, cy, radius * (GLOW_RINGS - ring) / GLOW_RINGS, shade);
        }
    }

    public static void mark(UiCanvas canvas, Mark mark, float cx, float cy, float pixel, Color colour) {
        UiRenderMetrics metrics = canvas.metrics();
        float x = metrics.snap(cx - mark.width * pixel / 2);
        float y = metrics.snap(cy - mark.height * pixel / 2);
        for (int i = 0; i < mark.runs.length; i += 3) {
            canvas.fillRect(x + mark.runs[i + 1] * pixel, y + mark.runs[i] * pixel, mark.runs[i + 2] * pixel, pixel, colour);
        }
    }

    public float line(UiCanvas canvas, float x, float y, float w, float ratio, float a) {
        UiRenderMetrics metrics = canvas.metrics();
        float thick = Math.max(metrics.uiPixel(), metrics.snap(1f));
        float top = metrics.snap(y - thick / 2);
        float filled = metrics.snap(w * Math.max(0f, Math.min(1f, ratio)));
        canvas.fillRect(x + filled, top, w - filled, thick, white.at(0.17f * a));
        if (filled <= 0) return x;
        canvas.fillRect(x, top - thick, filled, 3 * thick, accent.at(0.16f * a));
        canvas.fillHorizontalGradient(x, top, filled, thick, accent.at(0.7f * a), accent2.at(a));
        float head = x + filled;
        glow(canvas, accent2, head, y, 5, 0.7f * a);
        canvas.fillRect(head - thick, top - thick / 2, 2 * thick, 2 * thick, white.at(a));
        return head;
    }

    public void comet(UiCanvas canvas, float fromX, float fromY, float bendX, float bendY, float toX, float toY, float t,
            float a) {
        if (a <= 0 || t <= 0) return;
        float headX = bend(fromX, bendX, toX, Math.min(1f, t));
        float headY = bend(fromY, bendY, toY, Math.min(1f, t));
        float lastX = headX;
        float lastY = headY;
        for (int i = 1; i <= TAIL; i++) {
            float at = Math.max(0f, Math.min(1f, t - i * 0.035f));
            float nextX = bend(fromX, bendX, toX, at);
            float nextY = bend(fromY, bendY, toY, at);
            float fade = 1 - (i - 1) / (float) TAIL;
            canvas.strokeLine(lastX, lastY, nextX, nextY, 0.5f + 1.5f * fade, star.at(a * fade * fade));
            lastX = nextX;
            lastY = nextY;
        }
        glow(canvas, star, headX, headY, 8, a);
        canvas.fillRect(headX - 1.5f, headY - 1.5f, 3, 3, white.at(a));
    }

    public void rays(UiCanvas canvas, float cx, float cy, float inner, float outer, long ms, float a) {
        if (a <= 0) return;
        double turn = ms / 14_000.0 * Math.TAU;
        for (int ray = 0; ray < RAYS; ray++) {
            double angle = turn + ray * Math.TAU / RAYS;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            float reach = ray % 2 == 0 ? outer : inner + (outer - inner) * 0.55f;
            canvas.strokeLine(cx + cos * inner, cy + sin * inner, cx + cos * reach, cy + sin * reach, 0.75f,
                    accent2.at((ray % 2 == 0 ? 0.42f : 0.26f) * a));
        }
    }

    private static float bend(float from, float bend, float to, float t) {
        float back = 1 - t;
        return back * back * from + 2 * back * t * bend + t * t * to;
    }

    public void streak(UiCanvas canvas, float fromX, float fromY, float toX, float toY, float t, float a) {
        comet(canvas, fromX, fromY, (fromX + toX) / 2, (fromY + toY) / 2, toX, toY, t, a);
    }

    public static void medal(UiCanvas canvas, UiImage ring, UiImage emblem, float cx, float cy, float pixel, float a) {
        if (a <= 0 || pixel <= 0) return;
        float corner = 16 * pixel;
        if (ring != null) canvas.drawImage(ring, cx - corner, cy - corner, 32 * pixel, 32 * pixel, Math.min(1f, a));
        if (emblem == null) return;
        float inset = Math.round((32 - emblem.width()) / 2f) * pixel;
        canvas.drawImage(emblem, cx - corner + inset, cy - corner + inset, emblem.width() * pixel, emblem.height() * pixel,
                Math.min(1f, a));
    }

    public static void text(UiCanvas canvas, Ink ink, float a, String value, float x, float y, float size,
            HorizontalAlign align) {
        if (value == null || value.isEmpty() || a <= 0) return;
        float pixel = PixelArt.fontPixel(size);
        if (align == HorizontalAlign.RIGHT) x += pixel;
        if (align == HorizontalAlign.CENTER) x += pixel / 2;
        canvas.drawText(value, x, y, ink.style(size, align, a));
    }
}
