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
    static final int REMEMBERED = 24;

    private static final int FONT_SIZES = 6;
    private static final float SLANT_X = (float) Math.sin(Math.toRadians(8));
    private static final float SLANT_Y = (float) Math.cos(Math.toRadians(8));
    private static final int BLENDS = 64;

    private static final double STAR_TILT = Math.toRadians(-4);
    private static final float[][] LATTICES = {
        {116.5f, 70.5f, 12f, 20.5f},
        {168.5f, 48.5f, 65.5f, 43.5f},
        {74.5f, 56.5f, 30.5f, 6.5f},
        {95.5f, 36.5f, 3.5f, 25.5f},
    };
    public static final float[] NO_TEXT = new float[0];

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
    public final Ink rich;
    private final Ink warm;
    private final Ink cool;
    private final Color deepColour;
    private final Color skyColour;
    private final Ink[] blends = new Ink[BLENDS + 1];

    private final float[] starX;
    private final float[] starY;
    private final float[] starGlow;
    private final float[] starPeriod;
    private final float[] starPhase;
    private final float[] starGlint;
    private final byte[] starKind;
    private final byte[] starTone;

    private EventSky(Look look) {
        deepColour = look.deep();
        skyColour = look.sky();
        deep = new Ink(deepColour);
        sky = new Ink(skyColour);
        accent = new Ink(look.accent());
        accent2 = new Ink(look.accentSecondary());
        star = new Ink(look.star());
        float[] hue = Color.RGBtoHSB(skyColour.getRed(), skyColour.getGreen(), skyColour.getBlue(), null);
        rich = new Ink(Color.getHSBColor(hue[0], Math.min(1f, hue[1] * 1.1f), Math.min(1f, Math.max(hue[2] * 1.9f, hue[2] + 0.14f))));
        warm = new Ink(PixelArt.mix(look.star(), look.accentSecondary(), 0.55f));
        cool = new Ink(PixelArt.mix(look.star(), Color.getHSBColor(hue[0], 0.35f, 1f), 0.6f));

        long seed = look.hashCode() * 0x9E3779B97F4A7C15L;
        float shiftX = unit(seed, 1) * 120;
        float shiftY = unit(seed, 2) * 60;
        float cos = (float) Math.cos(STAR_TILT);
        float sin = (float) Math.sin(STAR_TILT);
        float[] xs = new float[512];
        float[] ys = new float[512];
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
                    ys[count++] = sy;
                }
            }
        }
        starX = Arrays.copyOf(xs, count);
        starY = Arrays.copyOf(ys, count);
        starGlow = new float[count];
        starPeriod = new float[count];
        starPhase = new float[count];
        starGlint = new float[count];
        starKind = new byte[count];
        starTone = new byte[count];
        for (int i = 0; i < count; i++) {
            long key = seed + i * 15_485_863L;
            float rank = unit(key, 9);
            byte kind = (byte) (rank < 0.6f ? 0 : rank < 0.87f ? 1 : 2);
            float tone = unit(key, 12);
            starTone[i] = (byte) (tone < 0.2f ? 1 : tone < 0.4f ? 2 : 0);
            float bright = unit(key, 5);
            starKind[i] = kind;
            starGlow[i] = kind == 0 ? 0.2f + 0.32f * bright : kind == 1 ? 0.5f + 0.35f * bright : 0.85f + 0.15f * bright;
            starPeriod[i] = unit(key, 6) < (kind == 0 ? 0.08f : 0.24f) ? 2_400 + unit(key, 7) * 3_800 : 0;
            starPhase[i] = unit(key, 8);
            starGlint[i] = kind == 2 && unit(key, 10) < 0.55f ? 5_200 + unit(key, 11) * 5_500 : 0;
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

    public Ink blend(float t) {
        int step = Math.max(0, Math.min(BLENDS, Math.round(t * BLENDS)));
        Ink made = blends[step];
        if (made == null) blends[step] = made = new Ink(PixelArt.mix(deepColour, skyColour, step / (float) BLENDS));
        return made;
    }

    public void night(UiCanvas canvas, float cx, float cy, float radiusX, float radiusY, float pivotY, float ms, float a,
            float out, float depth, float dawn, float risen, float lift, float[] text, int texts) {
        if (a <= 0 || radiusX <= 0 || radiusY <= 0) return;
        float drift = ms / 1_000f;
        EventLight.night(canvas, cx, cy, radiusX * 1.3f, radiusY * 1.3f, 0, deep.at(0.36f * a), sky.at(0.36f * a));
        EventLight.night(canvas, cx, cy, radiusX, radiusY, 0, deep.at(0.97f * a), sky.at(0.97f * a));
        float seen = depth * a;
        if (seen > 0) {
            EventLight.billow(canvas, cx + drift * 0.9f, cy, radiusX * 0.78f, radiusY * 0.78f, 0, rich.at(0.5f * seen));
            EventLight.billow(canvas, cx + drift * 0.4f, cy, radiusX * 0.6f, radiusY * 0.66f, 180, deep.at(0.45f * seen));
            EventLight.nebula(canvas, cx + drift * 1.6f, pivotY, radiusX * 0.8f, radiusY * 0.8f, 0, rich.at(0.42f * seen));
            EventLight.nebula(canvas, cx + drift * 1.0f, pivotY, radiusX * 0.5f, radiusY * 0.56f, 180, rich.at(0.3f * seen));
            EventLight.glow(canvas, accent, cx, pivotY, radiusX * 0.3f, radiusY * 0.34f, 0.16f * seen);
        }
        if (dawn > 0) {
            EventLight.night(canvas, cx, cy, radiusX * 0.9f, radiusY * 0.9f, 0, accent.at(0), accent.at(0.2f * dawn * a));
            float glare = 1 + 0.5f * (float) Math.sin(Math.PI * Math.min(1f, risen));
            EventLight.glow(canvas, accent2, cx, pivotY + radiusY * (0.56f - 0.14f * risen), radiusX * 0.42f, radiusY * 0.26f,
                    0.16f * glare * dawn * a);
        }
        nightStars(canvas, cx, cy, radiusX, radiusY, pivotY, ms, a, out, dawn + lift, text, texts);
    }

    public static float strength(float x, float y, float cx, float cy, float radiusX, float radiusY) {
        return EventLight.sky(x - cx, y - cy, radiusX, radiusY, 1, 0);
    }

    private void nightStars(UiCanvas canvas, float cx, float cy, float radiusX, float radiusY, float pivotY, float ms, float a,
            float out, float lift, float[] text, int texts) {
        if (out <= 0) return;
        UiRenderMetrics metrics = canvas.metrics();
        float small = Math.max(metrics.uiPixel(), metrics.snap(0.5f));
        float left = cx - radiusX;
        float tall = cy + radiusY;
        for (float tileX = 0; tileX < 2 * radiusX; tileX += FIELD_WIDTH) {
            for (int i = 0; i < starX.length; i++) {
                float sx = tileX + starX[i];
                float sy = starY[i];
                if (sx > 2 * radiusX || sy < 3 || sy > tall) continue;
                float fromMiddle = left + sx - cx;
                float night = EventLight.sky(fromMiddle, sy - cy, radiusX, radiusY, 1, 0);
                if (night < 0.5f || behindText(fromMiddle, sy, text, texts)) continue;
                float across = fromMiddle / radiusX;
                float down = (sy - pivotY) / radiusY;
                float far = (float) Math.sqrt(across * across + down * down) + 0.14f * (starPhase[i] - 0.5f);
                float shown = Math.max(0f, Math.min(1f, (out * 1.25f - far) * 7));
                float seen = shown * Math.min(1f, (night - 0.5f) / 0.42f);
                if (seen <= 0.03f) continue;
                float lit = shown < 1 ? 2.4f * (float) Math.sin(Math.PI * shown) : 0f;
                drawStar(canvas, metrics, i, left + sx, sy, small, ms, a * seen, lift + lit);
            }
        }
    }

    public void glint(UiCanvas canvas, float fromX, float toX, float y, float since, float length, float a) {
        if (since < 0 || since >= length || toX <= fromX) return;
        float t = since / length;
        float seen = (float) Math.sin(Math.PI * t) * a;
        float x = fromX + (toX - fromX) * t * t * (3 - 2 * t);
        EventLight.glow(canvas, white, x, y, 9, 1.4f, 0.9f * seen);
        EventLight.glow(canvas, accent2, x, y, 4, 0.5f * seen);
    }

    public void beam(UiCanvas canvas, float cx, float y, float half, Ink ink, float a) {
        if (a <= 0 || half <= 0) return;
        UiRenderMetrics metrics = canvas.metrics();
        float thick = Math.max(metrics.uiPixel(), metrics.snap(0.5f));
        float top = metrics.snap(y - thick / 2);
        canvas.fillHorizontalGradient(cx - half, top, half, thick, ink.at(0), ink.at(a));
        canvas.fillHorizontalGradient(cx, top, half, thick, ink.at(a), ink.at(0));
    }

    public void lit(UiCanvas canvas, float fromX, float toX, float y, float a) {
        if (a <= 0 || toX <= fromX) return;
        UiRenderMetrics metrics = canvas.metrics();
        float thick = Math.max(metrics.uiPixel(), metrics.snap(1f));
        float top = metrics.snap(y - thick / 2);
        float lit = toX - fromX;
        float rise = Math.min(lit, 52f);
        EventLight.glow(canvas, accent, fromX + lit / 2, y, lit / 2 + 4, 3.2f, 0.32f * a);
        canvas.fillHorizontalGradient(fromX, top, rise, thick, accent.at(0), accent.at(0.85f * a));
        canvas.fillHorizontalGradient(fromX + rise, top, lit - rise, thick, accent.at(0.85f * a), accent2.at(a));
        EventLight.glow(canvas, accent2, toX, y, 6, 0.8f * a);
        EventLight.glow(canvas, white, toX, y, 2.2f, a);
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
                    if (sx < 4 || sy < 4 || sx > w - 5 || sy > h - 5 || behindText(sx - w / 2, sy, text, texts)) continue;
                    drawStar(canvas, metrics, i, x + sx, y + sy, small, ms, a, lift);
                }
            }
        }
    }

    private void drawStar(UiCanvas canvas, UiRenderMetrics metrics, int i, float x, float y, float small, double ms, float a,
            float lift) {
        float shine = starGlow[i] * (1 + 0.5f * lift);
        if (starPeriod[i] > 0) {
            float slow = (float) Math.sin((ms / starPeriod[i] + starPhase[i]) * Math.TAU);
            float uneven = (float) Math.sin((ms / (starPeriod[i] * 1.618f) + starPhase[i] * 3) * Math.TAU);
            shine *= 0.3f + 0.7f * (0.5f + 0.25f * (slow + uneven));
        }
        shine = Math.min(1f, shine) * a;
        Ink ink = starTone[i] == 1 ? warm : starTone[i] == 2 ? cool : star;
        float px = metrics.snap(x);
        float py = metrics.snap(y);
        if (starKind[i] == 0) {
            canvas.fillRect(px, py, small, small, ink.at(shine));
            return;
        }
        float cx = px + small / 2;
        float cy = py + small / 2;
        if (starKind[i] == 1) {
            EventLight.glow(canvas, ink, cx, cy, 1.6f, 0.3f * shine);
            canvas.fillRect(px, py, small, small, ink.at(shine));
            return;
        }
        EventLight.glow(canvas, ink, cx, cy, 3.8f, 0.5f * shine);
        EventLight.glow(canvas, white, cx, cy, 1.4f, shine);
        if (starGlint[i] <= 0) return;
        float since = (float) ((ms + starPhase[i] * starGlint[i]) % starGlint[i]);
        if (since >= 520) return;
        float flash = (float) Math.sin(Math.PI * since / 520);
        EventLight.sparkle(canvas, white, cx, cy, 3f + 2.5f * flash, flash * a);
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

    public void panel(UiCanvas canvas, float x, float y, float w, float h, float round, long ms, float a, float[] text,
            int texts) {
        if (a <= 0 || w <= 2 * round || h <= 2 * round) return;
        fill(canvas, x, y, w, h, round, a);
        stars(canvas, x, y, w, h, ms, a, 0, text, texts);
        outline(canvas, x, y, w, h, round, white.at(0.16f * a));
    }

    private void fill(UiCanvas canvas, float x, float y, float w, float h, float round, float a) {
        UiImage corner = EventLight.corner();
        if (corner == null) return;
        float cell = EventLight.CORNER_CELL / (float) EventLight.CORNER_SIDE;
        float span = w * SLANT_X + h * SLANT_Y;
        float fill = OPAQUE * a;
        for (int row = 0; row < 3; row++) {
            float top = row == 0 ? y : row == 1 ? y + round : y + h - round;
            float tall = row == 1 ? h - 2 * round : round;
            float v0 = row == 0 ? 0 : row == 1 ? cell : 1 - cell;
            float v1 = row == 0 ? cell : row == 1 ? 1 - cell : 1;
            for (int column = 0; column < 3; column++) {
                float left = column == 0 ? x : column == 1 ? x + round : x + w - round;
                float wide = column == 1 ? w - 2 * round : round;
                float u0 = column == 0 ? 0 : column == 1 ? cell : 1 - cell;
                float u1 = column == 0 ? cell : column == 1 ? 1 - cell : 1;
                float before = (left - x) * SLANT_X;
                float after = (left + wide - x) * SLANT_X;
                float above = (top - y) * SLANT_Y;
                float under = (top + tall - y) * SLANT_Y;
                canvas.drawMask(corner, left, top, wide, tall, u0, v0, u1, v1, blend((before + above) / span).at(fill),
                        blend((after + above) / span).at(fill), blend((after + under) / span).at(fill),
                        blend((before + under) / span).at(fill));
            }
        }
    }

    public static void tile(UiCanvas canvas, float x, float y, float w, float h, float round, Color colour) {
        UiImage corner = EventLight.corner();
        if (corner == null || w <= 2 * round || h <= 2 * round) return;
        float cell = EventLight.CORNER_CELL / (float) EventLight.CORNER_SIDE;
        for (int row = 0; row < 3; row++) {
            float top = row == 0 ? y : row == 1 ? y + round : y + h - round;
            float tall = row == 1 ? h - 2 * round : round;
            float v0 = row == 0 ? 0 : row == 1 ? cell : 1 - cell;
            float v1 = row == 0 ? cell : row == 1 ? 1 - cell : 1;
            canvas.drawMask(corner, x, top, round, tall, 0, v0, cell, v1, colour, colour, colour, colour);
            canvas.drawMask(corner, x + round, top, w - 2 * round, tall, cell, v0, 1 - cell, v1, colour, colour, colour, colour);
            canvas.drawMask(corner, x + w - round, top, round, tall, 1 - cell, v0, 1, v1, colour, colour, colour, colour);
        }
    }

    public static void outline(UiCanvas canvas, float x, float y, float w, float h, float round, Color colour) {
        float turn = round * 20f / EventLight.CORNER_CELL;
        float inset = round * 2f / EventLight.CORNER_CELL;
        float left = x + inset;
        float top = y + inset;
        float right = x + w - inset;
        float bottom = y + h - inset;
        float quarter = (float) (Math.PI / 2);
        canvas.beginPath();
        canvas.arc(right - turn, top + turn, turn, -quarter, 0, UiCanvas.ArcDirection.CLOCKWISE);
        canvas.arc(right - turn, bottom - turn, turn, 0, quarter, UiCanvas.ArcDirection.CLOCKWISE);
        canvas.arc(left + turn, bottom - turn, turn, quarter, 2 * quarter, UiCanvas.ArcDirection.CLOCKWISE);
        canvas.arc(left + turn, top + turn, turn, 2 * quarter, 3 * quarter, UiCanvas.ArcDirection.CLOCKWISE);
        canvas.closePath();
        canvas.strokePath(canvas.metrics().uiPixel(), colour);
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
        EventLight.glow(canvas, accent, x + filled / 2, y, filled / 2 + 6, 5, 0.3f * a);
        canvas.fillHorizontalGradient(x, top, filled, thick, accent.at(0.7f * a), accent2.at(a));
        float head = x + filled;
        EventLight.glow(canvas, accent2, head, y, 7, 0.9f * a);
        EventLight.glow(canvas, white, head, y, 2.5f, a);
        return head;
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
