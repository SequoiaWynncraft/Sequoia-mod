package com.seqwawa.seq.ui.unlock;

import com.seqwawa.seq.ui.unlock.EventSky.Ink;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

public final class EventLight {

    static final int GLOW_SIDE = 128;
    static final int HAZE_SIDE = 256;
    static final int CORNER_SIDE = 64;
    static final int CORNER_CELL = 24;
    private static final int RAYS = 20;
    private static final int TAIL = 10;
    private static final float GOLDEN = 2.399_963f;

    private static boolean made;
    private static UiImage glow;
    private static UiImage haze;
    private static UiImage corner;

    private EventLight() {}

    private interface Shade {
        float at(float x, float y);
    }

    private static float smooth(float from, float to, float value) {
        float t = Math.max(0f, Math.min(1f, (value - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    public static float thin(float across, float down) {
        float far = across * across + down * down;
        return far >= 1 ? 0 : (1 - far) * (1 - far);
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
        return 0.55f * noise(x, y) + 0.3f * noise(x * 2.3f + 5.2f, y * 2.3f + 9.1f)
                + 0.15f * noise(x * 5.1f + 1.7f, y * 5.1f + 3.3f);
    }

    static float hazeAt(float x, float y) {
        float across = x / HAZE_SIDE * 2 - 1;
        float down = y / HAZE_SIDE * 2 - 1;
        float body = thin(across, down);
        if (body <= 0) return 0;
        double angle = Math.atan2(down, across);
        float far = (float) Math.sqrt(across * across + down * down);
        float warpX = across + 0.35f * cloud(down * 2.1f + 4.4f, across * 2.1f + 8.8f);
        float warpY = down + 0.35f * cloud(across * 2.1f + 1.2f, down * 2.1f + 6.6f);
        float billow = 0.5f + 0.5f * cloud(warpX * 2.6f + 3.1f, warpY * 2.6f + 7.3f);
        float arms = 0.5f + 0.5f * (float) Math.sin(angle * 2 + far * 7.5f + 2.2f * cloud(across * 1.7f, down * 1.7f));
        float carve = 1 - (1 - body) * (0.5f * billow + 0.28f * arms);
        float grain = lattice((int) x * 7 + 3, (int) y * 13 + 5) * 0.8f / 255;
        return (float) Math.pow(body, 0.85) * Math.max(0f, carve) + grain * body;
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
        haze = mask(HAZE_SIDE, HAZE_SIDE, EventLight::hazeAt);
        corner = mask(CORNER_SIDE, CORNER_SIDE, (x, y) -> 1 - smooth(-1f, 1f, cornerDistance(x, y)));
    }

    private static UiImage mask(int width, int height, Shade shade) {
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    boolean rim = x == 0 || y == 0 || y == height - 1 || x == width - 1;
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

    public static void haze(UiCanvas canvas, float cx, float cy, float radiusX, float radiusY, float degrees, Color top,
            Color bottom) {
        make();
        if (haze == null || radiusX <= 0 || radiusY <= 0) return;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(1, radiusY / radiusX);
        canvas.rotateDegrees(degrees);
        canvas.drawMask(haze, -radiusX, -radiusX, 2 * radiusX, 2 * radiusX, top, top, bottom, bottom);
        canvas.restore();
    }

    public static void sparkle(UiCanvas canvas, Ink ink, float cx, float cy, float size, float a) {
        if (a <= 0 || size <= 0) return;
        glow(canvas, ink, cx, cy, size * 0.55f, 0.8f * a);
        glow(canvas, ink, cx, cy, size, size * 0.13f, a);
        glow(canvas, ink, cx, cy, size * 0.13f, size, a);
    }

    public static void flare(UiCanvas canvas, EventSky sky, float cx, float cy, float size, int sparks, long since, long length,
            float a) {
        if (since < 0 || since >= length || a <= 0) return;
        float t = since / (float) length;
        float out = 1 - (1 - t) * (1 - t) * (1 - t);
        float flash = t < 0.14f ? t / 0.14f : Math.max(0f, 1 - (t - 0.14f) / 0.55f);
        glow(canvas, sky.accent2, cx, cy, size * (0.35f + 1.1f * out), 0.55f * flash * a);
        glow(canvas, sky.white, cx, cy, size * (0.1f + 0.45f * out), flash * a);
        glow(canvas, sky.white, cx, cy, size * (0.5f + 1.6f * out), size * 0.035f, flash * a);
        glow(canvas, sky.white, cx, cy, size * 0.03f, size * (0.3f + 0.9f * out), 0.8f * flash * a);
        float fade = (1 - t) * (1 - t);
        float turn = 4.2f * out;
        for (int arc = 0; arc < 3; arc++) {
            float start = turn + arc * (float) Math.TAU / 3;
            canvas.beginPath();
            canvas.arc(cx, cy, size * (0.25f + 0.85f * out), start, start + 1.7f * (1 - 0.5f * t), UiCanvas.ArcDirection.CLOCKWISE);
            canvas.strokePath(0.75f, sky.accent2.at(0.7f * fade * a));
            canvas.beginPath();
            canvas.arc(cx, cy, size * (0.15f + 0.6f * out), -start * 1.3f, -start * 1.3f + 1.1f, UiCanvas.ArcDirection.CLOCKWISE);
            canvas.strokePath(0.5f, sky.white.at(0.6f * fade * a));
        }
        for (int i = 0; i < sparks; i++) {
            float angle = i * GOLDEN;
            float seed = (i * 0.618_034f) % 1f;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle) * 0.8f;
            float near = size * (0.3f + 0.25f * seed + (1.0f + 1.1f * seed) * out);
            float far = near + size * (0.1f + 0.16f * seed) * (1 - 0.6f * t);
            canvas.strokeLine(cx + cos * near, cy + sin * near, cx + cos * far, cy + sin * far, 0.75f,
                    (i % 3 == 0 ? sky.accent2 : sky.white).at(fade * a));
        }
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
