package com.seqwawa.seq.ui.unlock;

import com.seqwawa.seq.ui.unlock.EventSky.Ink;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

public final class EventLight {

    public static final float DOME_ROUND = 0.62f;

    static final int GLOW_SIDE = 128;
    static final int BREAK_WIDTH = 192;
    static final int BREAK_HEIGHT = 96;
    static final float SPILL_ACROSS = 1.2f;
    static final float SPILL_DOWN = 1.8f;
    private static final float EDGE_SOFT = 1.5f / BREAK_HEIGHT;
    private static final float EDGE_GLOW = 5f / BREAK_HEIGHT;
    static final int WISP_WIDTH = 256;
    static final int WISP_HEIGHT = 96;
    static final int CORNER_SIDE = 64;
    static final int CORNER_CELL = 24;
    private static final int RAYS = 20;
    private static final int TAIL = 10;

    private static boolean made;
    private static UiImage glow;
    private static UiImage breakBody;
    private static UiImage breakGlow;
    private static ByteBuffer bodyPixels;
    private static ByteBuffer glowPixels;
    private static final float[] INSIDE = new float[BREAK_WIDTH * BREAK_HEIGHT];
    private static final float[] EDGE = new float[BREAK_WIDTH];
    private static final float[] TAPER = new float[BREAK_WIDTH];
    private static final float[] DRIFT_A = new float[BREAK_WIDTH];
    private static final float[] DRIFT_B = new float[BREAK_WIDTH];
    private static final float[] RIPPLE_A = new float[BREAK_WIDTH];
    private static final float[] RIPPLE_B = new float[BREAK_WIDTH];
    private static final float[] TORN_A = new float[BREAK_WIDTH * BREAK_HEIGHT];
    private static final float[] TORN_B = new float[BREAK_WIDTH * BREAK_HEIGHT];
    private static UiImage wisp;
    private static UiImage corner;

    private EventLight() {}

    private interface Shade {
        float at(float x, float y);
    }

    public static float dip(float s) {
        float inside = 1 - s * s;
        return inside <= 0 ? 0 : (float) Math.pow(inside, DOME_ROUND);
    }

    public static float reach(float fromTop) {
        if (fromTop <= 0) return 1;
        if (fromTop >= 1) return 0;
        return (float) Math.sqrt(1 - Math.pow(fromTop, 1 / DOME_ROUND));
    }

    private static float smooth(float from, float to, float value) {
        float t = Math.max(0f, Math.min(1f, (value - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    private static float lattice(int x, int y) {
        int mixed = x * 374_761_393 + y * 668_265_263;
        mixed = (mixed ^ (mixed >>> 13)) * 1_274_126_177;
        return ((mixed ^ (mixed >>> 16)) & 0xffff) / 32_767.5f - 1;
    }

    private static float noise(float x, float y) {
        int cellX = (int) Math.floor(x);
        int cellY = (int) Math.floor(y);
        float tx = smooth(0, 1, x - cellX);
        float ty = smooth(0, 1, y - cellY);
        float top = lattice(cellX, cellY) + (lattice(cellX + 1, cellY) - lattice(cellX, cellY)) * tx;
        float bottom = lattice(cellX, cellY + 1) + (lattice(cellX + 1, cellY + 1) - lattice(cellX, cellY + 1)) * tx;
        return top + (bottom - top) * ty;
    }

    static float cloud(float x, float y) {
        return 0.62f * noise(x, y) + 0.38f * noise(x * 2.3f + 5.2f, y * 2.3f + 9.1f);
    }

    private static float grain(float x, float y) {
        return lattice((int) x * 7 + 3, (int) y * 13 + 5) * 0.8f / 255;
    }

    static float wispAt(float x, float y) {
        float along = x / WISP_WIDTH;
        float across = Math.abs(y / WISP_HEIGHT * 2 - 1);
        float drift = cloud(along * 3.2f + 1.3f, across * 1.7f + 4.1f);
        float body = (1 - smooth(0.42f, 1f, across * (1 + 0.22f * drift))) * smooth(0.02f, 0.36f, along * (1 + 0.15f * drift));
        return body * (1 - smooth(0.85f, 1f, across)) * smooth(0f, 0.06f, along) + grain(x, y);
    }

    private static float cornerDistance(float x, float y) {
        float middle = CORNER_SIDE / 2f;
        float round = CORNER_CELL - 4;
        float dx = Math.abs(x - middle) - (middle - 2 - round);
        float dy = Math.abs(y - middle) - (middle - 2 - round);
        return (float) Math.hypot(Math.max(dx, 0), Math.max(dy, 0)) + Math.min(Math.max(dx, dy), 0) - round;
    }

    private static void make() {
        if (made || !UiRenderer.isAvailable()) return;
        made = true;
        float clear = (float) Math.exp(-4.5);
        glow = mask(GLOW_SIDE, GLOW_SIDE, (x, y) -> {
            float dx = x / GLOW_SIDE * 2 - 1;
            float dy = y / GLOW_SIDE * 2 - 1;
            float far = dx * dx + dy * dy;
            return far >= 1 ? 0 : ((float) Math.exp(-4.5 * far) - clear) / (1 - clear);
        });
        for (int x = 0; x < BREAK_WIDTH; x++) {
            float across = x / (float) BREAK_WIDTH;
            DRIFT_A[x] = cloud(across * 4.6f + 1.7f, 0.3f);
            DRIFT_B[x] = cloud(across * 4.6f + 9.2f, 4.7f);
            RIPPLE_A[x] = cloud(across * 15f + 3.3f, 8.1f);
            RIPPLE_B[x] = cloud(across * 15f + 6.6f, 2.4f);
            for (int y = 0; y < BREAK_HEIGHT; y++) {
                float down = y / (float) BREAK_HEIGHT;
                TORN_A[y * BREAK_WIDTH + x] = cloud(across * 13f + 0.9f, down * 8f + 5.5f);
                TORN_B[y * BREAK_WIDTH + x] = cloud(across * 13f + 7.4f, down * 8f + 1.2f);
            }
        }
        bodyPixels = MemoryUtil.memAlloc(BREAK_WIDTH * BREAK_HEIGHT * 4);
        glowPixels = MemoryUtil.memAlloc(BREAK_WIDTH * BREAK_HEIGHT * 4);
        for (int i = 0; i < BREAK_WIDTH * BREAK_HEIGHT * 4; i++) {
            bodyPixels.put(i, (byte) (i % 4 == 3 ? 0 : 255));
            glowPixels.put(i, (byte) (i % 4 == 3 ? 0 : 255));
        }
        breakBody = UiRenderer.createImage(BREAK_WIDTH, BREAK_HEIGHT, bodyPixels, false);
        breakGlow = UiRenderer.createImage(BREAK_WIDTH, BREAK_HEIGHT, glowPixels, false);
        wisp = mask(WISP_WIDTH, WISP_HEIGHT, EventLight::wispAt);
        corner = mask(CORNER_SIDE, CORNER_SIDE, (x, y) -> 1 - smooth(-1f, 1f, cornerDistance(x, y)));
    }

    private static UiImage mask(int width, int height, Shade shade) {
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    boolean rim = x == 0 || y == height - 1 || x == width - 1;
                    float value = rim ? 0 : Math.max(0f, Math.min(1f, shade.at(x + 0.5f, y + 0.5f)));
                    rgba.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) Math.round(value * 255));
                }
            }
            rgba.flip();
            return UiRenderer.createImage(width, height, rgba, false);
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    public static void glow(UiCanvas canvas, Ink ink, float cx, float cy, float radius, float a) {
        glow(canvas, ink, cx, cy, radius, radius, a);
    }

    public static void glow(UiCanvas canvas, Ink ink, float cx, float cy, float radiusX, float radiusY, float a) {
        make();
        if (glow == null || a <= 0 || radiusX <= 0 || radiusY <= 0) return;
        canvas.drawMask(glow, cx - radiusX, cy - radiusY, 2 * radiusX, 2 * radiusY, ink.at(a));
    }

    public static void sparkle(UiCanvas canvas, Ink ink, float cx, float cy, float size, float a) {
        if (a <= 0 || size <= 0) return;
        glow(canvas, ink, cx, cy, size * 0.55f, 0.8f * a);
        glow(canvas, ink, cx, cy, size, size * 0.13f, a);
        glow(canvas, ink, cx, cy, size * 0.13f, size, a);
    }

    public static void comet(UiCanvas canvas, Ink ink, Ink core, float fromX, float fromY, float bendX, float bendY,
            float toX, float toY, float t, float a) {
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
            canvas.strokeLine(lastX, lastY, nextX, nextY, 0.5f + 1.5f * fade, ink.at(a * fade * fade));
            lastX = nextX;
            lastY = nextY;
        }
        glow(canvas, ink, headX, headY, 9, a);
        glow(canvas, core, headX, headY, 3.5f, a);
    }

    private static float bend(float from, float bend, float to, float t) {
        float back = 1 - t;
        return back * back * from + 2 * back * t * bend + t * t * to;
    }

    public static void streak(UiCanvas canvas, Ink ink, Ink core, float fromX, float fromY, float toX, float toY, float t,
            float a) {
        comet(canvas, ink, core, fromX, fromY, (fromX + toX) / 2, (fromY + toY) / 2, toX, toY, t, a);
    }

    public static void rays(UiCanvas canvas, Ink ink, float cx, float cy, float inner, float outer, long ms, float a) {
        if (a <= 0) return;
        double turn = ms / 14_000.0 * Math.TAU;
        for (int ray = 0; ray < RAYS; ray++) {
            double angle = turn + ray * Math.TAU / RAYS;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            float reach = ray % 2 == 0 ? outer : inner + (outer - inner) * 0.55f;
            canvas.strokeLine(cx + cos * inner, cy + sin * inner, cx + cos * reach, cy + sin * reach, 0.75f,
                    ink.at((ray % 2 == 0 ? 0.42f : 0.26f) * a));
        }
    }

    public static void tear(float wide, float reach, float stir, long ms) {
        make();
        if (breakBody == null) return;
        float span = wide / SPILL_ACROSS;
        float deep = reach / SPILL_DOWN;
        double drift = ms / 5_200.0 * Math.TAU;
        double torn = ms / 3_400.0 * Math.TAU;
        float driftCos = (float) Math.cos(drift);
        float driftSin = (float) Math.sin(drift);
        float tornCos = (float) Math.cos(torn);
        float tornSin = (float) Math.sin(torn);
        for (int x = 0; x < BREAK_WIDTH; x++) {
            float across = ((x + 0.5f) / BREAK_WIDTH * 2 - 1) / Math.max(span, 0.001f);
            float base = deep * dip(across);
            if (base <= 0) {
                EDGE[x] = -1;
                continue;
            }
            EDGE[x] = base * (1 + 0.13f * stir * (DRIFT_A[x] * driftCos + DRIFT_B[x] * driftSin))
                    + 0.022f * stir * (RIPPLE_A[x] * tornCos + RIPPLE_B[x] * tornSin) * Math.min(1f, base * 9);
            TAPER[x] = Math.min(1f, base * 9);
        }
        float ragged = 0.05f * stir;
        for (int y = 0; y < BREAK_HEIGHT; y++) {
            float down = (y + 0.5f) / BREAK_HEIGHT;
            int row = y * BREAK_WIDTH;
            for (int x = 0; x < BREAK_WIDTH; x++) {
                int at = row + x;
                float body = 0;
                float light = 0;
                if (EDGE[x] > 0) {
                    float past = down - EDGE[x] - ragged * TAPER[x] * (TORN_A[at] * tornCos + TORN_B[at] * tornSin);
                    float cover = Math.max(0f, Math.min(1f, 0.5f - past / EDGE_SOFT));
                    float keep = down > 0.88f ? Math.max(0f, (1 - down) / 0.12f) : 1f;
                    body = cover * cover * (3 - 2 * cover) * keep;
                    float far = past / EDGE_GLOW;
                    light = 1 / (1 + far * far);
                    light *= light * TAPER[x] * keep;
                }
                INSIDE[at] = body;
                bodyPixels.put(at * 4 + 3, (byte) Math.round(body * 255));
                glowPixels.put(at * 4 + 3, (byte) Math.round(light * 255));
            }
        }
        UiRenderer.updateImage(breakBody, bodyPixels);
        UiRenderer.updateImage(breakGlow, glowPixels);
    }

    public static float inside(float fromMiddle, float fromTop, float half, float depth) {
        int x = (int) ((fromMiddle / (half * SPILL_ACROSS) + 1) / 2 * BREAK_WIDTH);
        int y = (int) (fromTop / (depth * SPILL_DOWN) * BREAK_HEIGHT);
        if (x < 0 || y < 0 || x >= BREAK_WIDTH || y >= BREAK_HEIGHT) return 0;
        return INSIDE[y * BREAK_WIDTH + x];
    }

    public static void night(UiCanvas canvas, float cx, float half, float depth, Color topLeft, Color topRight,
            Color bottomRight, Color bottomLeft) {
        if (breakBody == null || half <= 0 || depth <= 0) return;
        canvas.drawMask(breakBody, cx - half * SPILL_ACROSS, 0, 2 * half * SPILL_ACROSS, depth * SPILL_DOWN, topLeft, topRight,
                bottomRight, bottomLeft);
    }

    public static void edge(UiCanvas canvas, float cx, float half, float depth, Color tint) {
        if (breakGlow == null || half <= 0 || depth <= 0) return;
        canvas.drawMask(breakGlow, cx - half * SPILL_ACROSS, 0, 2 * half * SPILL_ACROSS, depth * SPILL_DOWN, tint);
    }

    public static void wisp(UiCanvas canvas, float x, float y, float width, float height, Color left, Color right) {
        make();
        if (wisp == null) return;
        canvas.drawMask(wisp, x, y, width, height, left, right, right, left);
    }

    static UiImage corner() {
        make();
        return corner;
    }

    public static void sprite(UiCanvas canvas, UiImage art, float cx, float cy, float pixel, float a) {
        if (art == null || a <= 0 || pixel <= 0) return;
        float wide = art.width() * pixel;
        float tall = art.height() * pixel;
        canvas.drawImage(art, canvas.metrics().snap(cx - wide / 2), canvas.metrics().snap(cy - tall / 2), wide, tall,
                Math.min(1f, a));
    }

    public static void medal(UiCanvas canvas, UiImage ring, UiImage emblem, float cx, float cy, float pixel, float a) {
        if (a <= 0 || pixel <= 0) return;
        float left = canvas.metrics().snap(cx - 16 * pixel);
        float top = canvas.metrics().snap(cy - 16 * pixel);
        if (ring != null) canvas.drawImage(ring, left, top, 32 * pixel, 32 * pixel, Math.min(1f, a));
        if (emblem == null) return;
        float inset = Math.round((32 - emblem.width()) / 2f) * pixel;
        canvas.drawImage(emblem, left + inset, top + inset, emblem.width() * pixel, emblem.height() * pixel, Math.min(1f, a));
    }
}
