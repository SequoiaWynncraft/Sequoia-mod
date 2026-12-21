package com.seqwawa.seq.ui.unlock;

import com.seqwawa.seq.model.SeqRaid;
import com.seqwawa.seq.ui.unlock.EventSky.Ink;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

public final class EventLight {

    public static final float DOME_ROUND = 0.62f;

    static final int GLOW_SIDE = 128;
    static final int DOME_WIDTH = 512;
    static final int DOME_HEIGHT = 256;
    static final int DOME_SIDE = 10;
    static final int DOME_FOOT = 30;
    static final int CAPSULE_WIDTH = 256;
    static final int CAPSULE_HEIGHT = 64;
    static final int CORNER_SIDE = 64;
    static final int CORNER_CELL = 24;
    private static final int RAYS = 20;
    private static final int TAIL = 10;
    private static final int SMALLEST_ART = 48;

    private static boolean made;
    private static UiImage glow;
    private static UiImage dome;
    private static UiImage rim;
    private static UiImage capsule;
    private static UiImage corner;
    private static final Map<String, Art> ART = new HashMap<>();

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

    static float domeDistance(float x, float y) {
        float half = DOME_WIDTH / 2f - DOME_SIDE;
        float deep = DOME_HEIGHT - DOME_FOOT;
        float s = (x - DOME_WIDTH / 2f) / half;
        if (Math.abs(s) >= 0.999f) {
            float beyond = (Math.abs(s) - 1) * half;
            return (float) Math.sqrt(beyond * beyond + y * y);
        }
        double slope = deep * DOME_ROUND * Math.pow(1 - s * s, DOME_ROUND - 1) * -2 * s / half;
        return (y - deep * dip(s)) / (float) Math.sqrt(1 + slope * slope);
    }

    private static float capsuleDistance(float x, float y) {
        float middle = CAPSULE_HEIGHT / 2f;
        float along = Math.max(middle, Math.min(CAPSULE_WIDTH - middle, x));
        return (float) Math.hypot(x - along, y - middle) - (middle - 5);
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
        dome = mask(DOME_WIDTH, DOME_HEIGHT, (x, y) -> 1 - smooth(-2.4f, 2.4f, domeDistance(x, y)));
        rim = mask(DOME_WIDTH, DOME_HEIGHT, (x, y) -> {
            float away = domeDistance(x, y) / 5.5f;
            return (float) Math.exp(-away * away) * smooth(0, 3, DOME_HEIGHT - y);
        });
        capsule = mask(CAPSULE_WIDTH, CAPSULE_HEIGHT, (x, y) -> 1 - smooth(-1.6f, 1.6f, capsuleDistance(x, y)));
        corner = mask(CORNER_SIDE, CORNER_SIDE, (x, y) -> 1 - smooth(-1f, 1f, cornerDistance(x, y)));
    }

    private static UiImage mask(int width, int height, Shade shade) {
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    float value = Math.max(0f, Math.min(1f, shade.at(x + 0.5f, y + 0.5f)));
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

    public static void dome(UiCanvas canvas, float cx, float top, float half, float depth, Color topLeft,
            Color topRight, Color bottomRight, Color bottomLeft) {
        make();
        if (dome == null || half <= 0 || depth <= 0) return;
        float wide = half * DOME_WIDTH / (DOME_WIDTH / 2f - DOME_SIDE);
        canvas.drawMask(dome, cx - wide / 2, top, wide, depth * DOME_HEIGHT / (DOME_HEIGHT - DOME_FOOT), topLeft, topRight,
                bottomRight, bottomLeft);
    }

    public static void rimGlow(UiCanvas canvas, float cx, float top, float half, float depth, float from, float to,
            Color tint) {
        make();
        if (rim == null || half <= 0 || depth <= 0 || to <= from) return;
        float reach = DOME_WIDTH / 2f - DOME_SIDE;
        float pad = 14 / reach;
        float left = Math.max(-1 - DOME_SIDE / reach, from - pad);
        float right = Math.min(1 + DOME_SIDE / reach, to + pad);
        canvas.drawMask(rim, cx + left * half, top, (right - left) * half, depth * DOME_HEIGHT / (DOME_HEIGHT - DOME_FOOT),
                0.5f + left * reach / DOME_WIDTH, 0, 0.5f + right * reach / DOME_WIDTH, 1, tint, tint, tint, tint);
    }

    public static void capsule(UiCanvas canvas, float x, float y, float width, float height, Color left,
            Color right) {
        make();
        if (capsule == null) return;
        float cap = height / 2;
        float u = 0.5f * CAPSULE_HEIGHT / CAPSULE_WIDTH;
        canvas.drawMask(capsule, x, y, cap, height, 0, 0, u, 1, left, left, left, left);
        canvas.drawMask(capsule, x + cap, y, width - 2 * cap, height, u, 0, 1 - u, 1, left, right, right, left);
        canvas.drawMask(capsule, x + width - cap, y, cap, height, 1 - u, 0, 1, 1, right, right, right, right);
    }

    static UiImage corner() {
        make();
        return corner;
    }

    public static final class Art {
        private final UiImage[] levels;

        private Art(UiImage[] levels) {
            this.levels = levels;
        }

        UiImage at(float pixels) {
            UiImage best = levels[0];
            for (int i = 1; i < levels.length; i++) {
                if (levels[i] != null && levels[i].width() >= pixels) best = levels[i];
            }
            return best;
        }
    }

    public static Art art(String icon) {
        if (icon == null) return null;
        String raid = icon.startsWith("unlock_icon_") ? icon.substring("unlock_icon_".length())
                : icon.startsWith("unlock_emblem_") ? icon.substring("unlock_emblem_".length()) : null;
        if (raid == null) return null;
        if (ART.containsKey(raid)) return ART.get(raid);
        Art loaded = null;
        for (SeqRaid known : SeqRaid.values()) {
            if (known.assetKey().equals(raid)) loaded = load(raid);
        }
        ART.put(raid, loaded);
        return loaded;
    }

    private static Art load(String key) {
        if (!UiRenderer.isAvailable()) return null;
        ByteBuffer file = null;
        ByteBuffer pixels = null;
        try {
            Path path = FabricLoader.getInstance().getModContainer("seq").orElseThrow().findPath("assets/seq/" + key + ".png")
                    .orElse(null);
            if (path == null) return null;
            byte[] bytes = Files.readAllBytes(path);
            file = MemoryUtil.memAlloc(bytes.length);
            file.put(bytes).flip();
            int[] width = {0};
            int[] height = {0};
            pixels = STBImage.stbi_load_from_memory(file, width, height, new int[1], 4);
            if (pixels == null || width[0] != height[0]) return null;
            int levels = 1;
            for (int side = width[0]; side / 2 >= SMALLEST_ART && side % 2 == 0; side /= 2) levels++;
            UiImage[] made = new UiImage[levels];
            int side = width[0];
            byte[] rgba = new byte[side * side * 4];
            pixels.get(0, rgba);
            for (int level = 0; level < levels; level++) {
                ByteBuffer upload = MemoryUtil.memAlloc(side * side * 4);
                try {
                    upload.put(rgba, 0, side * side * 4).flip();
                    made[level] = UiRenderer.createImage(side, side, upload, false);
                } finally {
                    MemoryUtil.memFree(upload);
                }
                if (level + 1 < levels) {
                    rgba = halve(rgba, side);
                    side /= 2;
                }
            }
            return made[0] == null ? null : new Art(made);
        } catch (IOException | RuntimeException unreadable) {
            return null;
        } finally {
            if (pixels != null) STBImage.stbi_image_free(pixels);
            if (file != null) MemoryUtil.memFree(file);
        }
    }

    static byte[] halve(byte[] rgba, int side) {
        int half = side / 2;
        byte[] out = new byte[half * half * 4];
        for (int y = 0; y < half; y++) {
            for (int x = 0; x < half; x++) {
                int red = 0;
                int green = 0;
                int blue = 0;
                int alpha = 0;
                for (int corner = 0; corner < 4; corner++) {
                    int at = ((y * 2 + corner / 2) * side + x * 2 + corner % 2) * 4;
                    int a = rgba[at + 3] & 255;
                    red += (rgba[at] & 255) * a;
                    green += (rgba[at + 1] & 255) * a;
                    blue += (rgba[at + 2] & 255) * a;
                    alpha += a;
                }
                int to = (y * half + x) * 4;
                out[to] = (byte) (alpha == 0 ? 0 : red / alpha);
                out[to + 1] = (byte) (alpha == 0 ? 0 : green / alpha);
                out[to + 2] = (byte) (alpha == 0 ? 0 : blue / alpha);
                out[to + 3] = (byte) (alpha / 4);
            }
        }
        return out;
    }

    public static void icon(UiCanvas canvas, Art art, UiImage sprite, float cx, float cy, float size, float a) {
        if (a <= 0 || size <= 0) return;
        if (art != null) {
            canvas.drawImage(art.at(size * canvas.metrics().pixelRatio()), cx - size / 2, cy - size / 2, size, size,
                    Math.min(1f, a));
        } else if (sprite != null && sprite.width() <= 32) {
            float pixel = Math.max(1, (float) Math.floor(size / sprite.width()));
            float side = sprite.width() * pixel;
            canvas.drawImage(sprite, canvas.metrics().snap(cx - side / 2), canvas.metrics().snap(cy - side / 2), side, side,
                    Math.min(1f, a));
        }
    }

    public static void disc(UiCanvas canvas, float cx, float cy, float radius, Color colour) {
        canvas.fillCircle(cx, cy, radius, colour);
        canvas.strokeCircle(cx, cy, radius, canvas.metrics().uiPixel() * 1.5f, colour);
    }

    public static void medal(UiCanvas canvas, Ink metal, Ink dark, Ink shine, Ink shadow, Art art, UiImage sprite, float cx,
            float cy, float size, float a) {
        if (a <= 0 || size <= 0) return;
        float radius = size / 2;
        glow(canvas, shadow, cx, cy + size * 0.05f, radius * 1.45f, 0.55f * a);
        disc(canvas, cx, cy, radius, dark.at(a));
        disc(canvas, cx, cy, radius * 0.93f, metal.at(a));
        canvas.beginPath();
        canvas.arc(cx, cy, radius * 0.865f, -2.75f, -1.15f, UiCanvas.ArcDirection.CLOCKWISE);
        canvas.strokePath(radius * 0.05f, shine.at(0.85f * a));
        canvas.beginPath();
        canvas.arc(cx, cy, radius * 0.865f, 0.4f, 1.9f, UiCanvas.ArcDirection.CLOCKWISE);
        canvas.strokePath(radius * 0.05f, dark.at(0.45f * a));
        disc(canvas, cx, cy, radius * 0.8f, dark.at(a));
        icon(canvas, art, sprite, cx, cy, radius * 1.52f, a);
    }
}
