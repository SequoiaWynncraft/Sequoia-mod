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
    static final int SKY_SIDE = 256;
    static final int CORNER_SIDE = 64;
    static final int CORNER_CELL = 24;
    static final float CORE = 0.3f;
    private static final int RAYS = 20;
    private static final int TAIL = 10;

    private static final float[] BODY = new float[SKY_SIDE * SKY_SIDE];
    private static boolean made;
    private static UiImage glow;
    private static UiImage body;
    private static UiImage wisps;
    private static UiImage billow;
    private static UiImage corner;

    static {
        for (int y = 0; y < SKY_SIDE; y++) {
            for (int x = 0; x < SKY_SIDE; x++) BODY[y * SKY_SIDE + x] = bodyAt(x + 0.5f, y + 0.5f);
        }
    }

    private EventLight() {}

    private interface Shade {
        float at(float x, float y);
    }

    private static float smooth(float from, float to, float value) {
        float t = Math.max(0f, Math.min(1f, (value - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    public static float fade(float far) {
        return 1 - smooth(CORE, 0.98f, far);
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

    static float bodyAt(float x, float y) {
        float across = x / SKY_SIDE * 2 - 1;
        float down = y / SKY_SIDE * 2 - 1;
        float far = (float) Math.sqrt(across * across + down * down);
        if (far >= 0.97f) return 0;
        float pushed = far * (1 + 0.13f * cloud(across * 1.5f + 4.4f, down * 1.5f + 8.8f))
                + 0.045f * cloud(across * 4.2f + 1.2f, down * 4.2f + 6.6f) * smooth(0.2f, 0.6f, far);
        float night = fade(pushed);
        float billow = 0.5f + 0.5f * cloud(across * 3.1f + 3.1f, down * 3.1f + 7.3f);
        return night * (1 - 0.32f * (1 - night) * billow) * (1 - smooth(0.78f, 0.97f, far));
    }

    static float wispAt(float x, float y) {
        float across = x / SKY_SIDE * 2 - 1;
        float down = y / SKY_SIDE * 2 - 1;
        float far = (float) Math.sqrt(across * across + down * down);
        if (far >= 0.88f) return 0;
        float warpX = across + 0.25f * cloud(down * 2.2f + 1.1f, across * 1.2f + 3.3f);
        float warpY = down + 0.18f * cloud(across * 1.6f + 7.7f, down * 2.4f + 9.9f);
        float bands = 0.5f + 0.5f * cloud(warpX * 1.4f + 0.7f, warpY * 5.2f + 4.2f);
        float ridge = (float) Math.pow(bands, 2.4);
        float puff = 0.5f + 0.5f * cloud(warpX * 3.0f + 2.2f, warpY * 3.6f + 5.5f);
        float thread = (float) Math.pow(1 - Math.abs(cloud(warpX * 2.6f + 8.1f, warpY * 8.5f + 2.6f)), 7);
        float room = smooth(0.03f, 0.2f, far) * (1 - smooth(0.3f, 0.86f, far));
        return (ridge * (0.3f + 0.7f * puff) + 0.5f * thread * (0.4f + 0.6f * bands)) * room;
    }

    static float billowAt(float x, float y) {
        float across = x / SKY_SIDE * 2 - 1;
        float down = y / SKY_SIDE * 2 - 1;
        float far = (float) Math.sqrt(across * across + down * down);
        if (far >= 0.9f) return 0;
        float warpX = across + 0.3f * cloud(down * 1.7f + 2.3f, across * 1.7f + 6.1f);
        float warpY = down + 0.3f * cloud(across * 1.7f + 8.4f, down * 1.7f + 0.9f);
        float big = 0.5f + 0.5f * cloud(warpX * 1.9f + 1.3f, warpY * 2.6f + 4.7f);
        float fine = 0.5f + 0.5f * cloud(warpX * 4.3f + 7.9f, warpY * 5.4f + 2.2f);
        return smooth(0.42f, 0.78f, big) * (0.55f + 0.45f * fine) * (1 - smooth(0.25f, 0.88f, far));
    }

    private static float grain(float x, float y) {
        return lattice((int) x * 7 + 3, (int) y * 13 + 5) * 0.8f / 255;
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
        body = mask(SKY_SIDE, SKY_SIDE, (x, y) -> {
            float night = BODY[(int) y * SKY_SIDE + (int) x];
            return night + grain(x, y) * (night > 0 && night < 1 ? 1 : 0);
        });
        wisps = mask(SKY_SIDE, SKY_SIDE, EventLight::wispAt);
        billow = mask(SKY_SIDE, SKY_SIDE, EventLight::billowAt);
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

    public static void night(UiCanvas canvas, float cx, float cy, float radiusX, float radiusY, float degrees, Color top,
            Color bottom) {
        make();
        turned(canvas, body, cx, cy, radiusX, radiusY, degrees, top, bottom);
    }

    public static void nebula(UiCanvas canvas, float cx, float cy, float radiusX, float radiusY, float degrees, Color tint) {
        make();
        turned(canvas, wisps, cx, cy, radiusX, radiusY, degrees, tint, tint);
    }

    public static void billow(UiCanvas canvas, float cx, float cy, float radiusX, float radiusY, float degrees, Color tint) {
        make();
        turned(canvas, billow, cx, cy, radiusX, radiusY, degrees, tint, tint);
    }

    private static void turned(UiCanvas canvas, UiImage mask, float cx, float cy, float radiusX, float radiusY, float degrees,
            Color top, Color bottom) {
        if (mask == null || radiusX <= 0 || radiusY <= 0) return;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(1, radiusY / radiusX);
        canvas.rotateDegrees(degrees);
        canvas.drawMask(mask, -radiusX, -radiusX, 2 * radiusX, 2 * radiusX, top, top, bottom, bottom);
        canvas.restore();
    }

    public static float sky(float fromCentreX, float fromCentreY, float radiusX, float radiusY, float cos, float sin) {
        float tall = fromCentreY * radiusX / radiusY;
        float x = fromCentreX * cos + tall * sin;
        float y = tall * cos - fromCentreX * sin;
        int column = (int) ((x / radiusX + 1) / 2 * SKY_SIDE);
        int row = (int) ((y / radiusX + 1) / 2 * SKY_SIDE);
        if (column < 0 || row < 0 || column >= SKY_SIDE || row >= SKY_SIDE) return 0;
        return BODY[row * SKY_SIDE + column];
    }

    public static void sparkle(UiCanvas canvas, Ink ink, float cx, float cy, float size, float a) {
        if (a <= 0 || size <= 0) return;
        glow(canvas, ink, cx, cy, size * 0.55f, 0.8f * a);
        glow(canvas, ink, cx, cy, size, size * 0.13f, a);
        glow(canvas, ink, cx, cy, size * 0.13f, size, a);
    }

    public static void pinpoint(UiCanvas canvas, EventSky sky, float cx, float cy, float charge, float a) {
        if (charge <= 0 || a <= 0) return;
        glow(canvas, sky.accent2, cx, cy, 5 + 11 * charge, 0.55f * charge * a);
        glow(canvas, sky.white, cx, cy, 5 + 26 * charge, 0.8f + 0.5f * charge, 0.9f * charge * a);
        glow(canvas, sky.white, cx, cy, 0.7f + 0.4f * charge, 3 + 9 * charge, 0.6f * charge * a);
        glow(canvas, sky.white, cx, cy, 1.2f + 2.6f * charge, Math.min(1f, 1.4f * charge) * a);
    }

    public static void gather(UiCanvas canvas, EventSky sky, float cx, float cy, float reach, int motes, float t, float a) {
        if (t <= 0 || t >= 1 || a <= 0) return;
        for (int i = 0; i < motes; i++) {
            float seed = (i * 0.618_034f + 0.31f) % 1f;
            float late = 0.5f * ((i * 0.381_966f + 0.17f) % 1f);
            float near = Motion.span(t, late, 1f);
            if (near <= 0 || near >= 1) continue;
            float angle = (i + 0.5f + 0.4f * seed) * (float) Math.TAU / motes;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle) * 0.62f;
            float far = reach * (0.55f + 0.75f * seed);
            float at = far * (1 - Motion.rush(near));
            float before = far * (1 - Motion.rush(Math.max(0f, near - 0.1f - 0.12f * seed)));
            float seen = Math.min(1f, near * 4) * a;
            canvas.strokeLine(cx + cos * at, cy + sin * at, cx + cos * before, cy + sin * before, 0.75f,
                    sky.star.at(0.5f * seen));
            glow(canvas, i % 2 == 0 ? sky.white : sky.accent2, cx + cos * at, cy + sin * at, 1.5f, seen);
        }
    }

    public static void burst(UiCanvas canvas, EventSky sky, float cx, float cy, float size, int sparks, float since, float a) {
        if (since < 0 || since >= 700 || a <= 0) return;
        float bloom = Motion.snap(Motion.span(since, 0, 320));
        float soft = 1 - Motion.span(since, 0, 440);
        glow(canvas, sky.accent, cx, cy, size * (1.0f + 1.1f * bloom), 0.3f * soft * a);
        glow(canvas, sky.accent2, cx, cy, size * (0.6f + 0.9f * bloom), 0.55f * (1 - Motion.span(since, 0, 340)) * a);
        float ring = Motion.span(since, 0, 480);
        float left = 1 - ring;
        canvas.strokeCircle(cx, cy, size * (0.3f + 1.3f * Motion.snap(ring)), 0.5f + 1.4f * left,
                sky.accent2.at(0.8f * left * (float) Math.sqrt(left) * a));
        for (int i = 0; i < sparks; i++) {
            float seed = (i * 0.618_034f + 0.11f) % 1f;
            float flown = Motion.span(since, 0, 340 + 260 * seed);
            if (flown >= 1) continue;
            float angle = (i + 0.37f + 0.5f * seed) * (float) Math.TAU / sparks;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle) * 0.8f;
            float far = size * (0.35f + (0.7f + 0.9f * seed) * (1 - (1 - flown) * (1 - flown)));
            float fall = size * 0.45f * flown * flown;
            float seen = (1 - flown) * (1 - flown) * a;
            float x = cx + cos * far;
            float y = cy + sin * far + fall;
            if (flown < 0.35f) {
                float tail = size * 0.25f * (1 - flown / 0.35f);
                canvas.strokeLine(x, y, x - cos * tail, y - sin * tail, 0.75f, sky.white.at(0.6f * seen));
            }
            glow(canvas, i % 2 == 0 ? sky.white : sky.star, x, y, 1.2f + 0.8f * seed, seen);
        }
        float flash = 1 - Motion.span(since, 0, 170);
        float wide = Motion.snap(Motion.span(since, 0, 220));
        float thin = 1 - Motion.span(since, 30, 300);
        glow(canvas, sky.white, cx, cy, size * (0.7f + 1.5f * wide), Math.max(0.5f, size * 0.035f * thin), 0.9f * thin * a);
        glow(canvas, sky.white, cx, cy, Math.max(0.5f, size * 0.03f * thin), size * (0.4f + 0.5f * wide), 0.5f * thin * a);
        glow(canvas, sky.white, cx, cy, size * (0.3f + 0.75f * Motion.settle(Motion.span(since, 0, 170))), flash * flash * a);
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

    public static void rays(UiCanvas canvas, Ink ink, float cx, float cy, float inner, float outer, float ms, float a) {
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
