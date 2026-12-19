package com.seqwawa.seq.utils.rendering.mesh;

import static org.lwjgl.stb.STBTruetype.*;

import com.mojang.blaze3d.platform.NativeImage;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import com.seqwawa.seq.utils.rendering.UiTextMetrics;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.system.MemoryUtil;

final class UiFonts implements AutoCloseable {
    private static final int SIDE = 1024;
    static final float WHITE_UV = 1f / SIDE;
    private static final int MAX_RETAINED_PAGES = 4;
    private static final int MAX_SIZES = 16;
    private static final int RUNS_PER_SIZE = 128;
    private static final int MAX_GLYPHS = 8192;
    private static final UiTextMetrics EMPTY = new UiTextMetrics(0, 0, 0, 0);

    private final Map<String, Face> faces = new HashMap<>();
    private final ArrayList<Page> pages = new ArrayList<>();
    private float density = UiRenderMetrics.BASE_PIXEL_RATIO * UiRenderMetrics.RENDER_QUALITY_MULTIPLIER;
    private float pixelRatio = UiRenderMetrics.BASE_PIXEL_RATIO;
    private int glyphCount;

    boolean register(String name, ByteBuffer data) {
        if (name == null || name.isBlank() || data == null || data.remaining() < 12) return false;
        var face = new Face(data);
        if (!stbtt_InitFont(face.info, face.bytes)) {
            face.close();
            return false;
        }
        int[] ascent = {0}, descent = {0}, gap = {0};
        stbtt_GetFontVMetrics(face.info, ascent, descent, gap);
        face.ascent = (float) (ascent[0] + gap[0]) / (ascent[0] + gap[0] - descent[0]);
        var old = faces.put(name, face);
        if (old != null) old.close();
        clearLayouts();
        return true;
    }

    void beginFrame(UiRenderMetrics metrics) {
        pixelRatio = metrics.pixelRatio();
        if (pages.size() > MAX_RETAINED_PAGES || glyphCount >= MAX_GLYPHS || density != metrics.renderPixelRatio()) {
            clearAtlas();
        }
        density = metrics.renderPixelRatio();
    }

    private void clearLayouts() {
        for (var face : faces.values()) {
            face.runs.clear();
            face.glyphs.clear();
        }
        glyphCount = 0;
    }

    private void clearAtlas() {
        clearLayouts();
        pages.forEach(Page::close);
        pages.clear();
    }

    UiImage white() {
        if (pages.isEmpty()) pages.add(new Page());
        return pages.getFirst().texture;
    }

    void flush() {
        for (var page : pages) page.flush();
    }

    @Override public void close() {
        clearAtlas();
        faces.values().forEach(Face::close);
        faces.clear();
    }

    private record Run(Glyph[] glyphs, int[] offsets, int advance, UiTextMetrics bounds) {}

    UiTextMetrics measure(String text, String font, float size) {
        var run = layout(text, font, size, density);
        return run == null ? EMPTY : run.bounds;
    }

    private Run layout(String text, String font, float size, float scale) {
        if (text == null || font == null || !(size > 0) || !(scale > 0)) return null;
        boolean bold = UiRenderer.BOLD.equals(font);
        var face = faces.get(bold ? UiRenderer.FONT : font);
        if (face == null) return null;
        var runs = face.runs(bold ? -size : size, scale);
        var cached = runs.getAndMoveToFirst(text);
        if (cached != null) return cached;
        int tenths = (int) (size * scale * 10);
        float height = tenths / 10f;
        float spacing = bold ? size * .065f * scale : 0;
        int count = text.codePointCount(0, text.length());
        var glyphs = new Glyph[count];
        int[] offsets = new int[count];
        int pen = 0, left = 0, right = 0;
        for (int i = 0, at = 0; i < count; i++) {
            int cp = text.codePointAt(at);
            at += Character.charCount(cp);
            long id = ((long) tenths << 21) | cp;
            Glyph g = face.glyphs.get(id);
            if (g == null) {
                g = new Glyph(face, faces.get(UiRenderer.FALLBACK), cp, height);
                if (glyphCount < MAX_GLYPHS) {
                    face.glyphs.put(id, g);
                    glyphCount++;
                }
            }
            if (i > 0) {
                Glyph previous = glyphs[i - 1];
                int kern = previous.face == g.face ? stbtt_GetGlyphKernAdvance(g.face.info, previous.index, g.index) : 0;
                pen += (int) (kern * g.scale + spacing + .5f);
            }
            glyphs[i] = g;
            offsets[i] = pen + g.left;
            left = Math.min(left, offsets[i]);
            right = Math.max(right, offsets[i] + g.width);
            pen += g.advance;
        }
        float top = -face.ascent * height;
        var run = new Run(glyphs, offsets, pen, new UiTextMetrics(left / scale, top / scale, right / scale, (top + height) / scale));
        if (text.length() <= 256) {
            runs.putAndMoveToFirst(text, run);
            if (runs.size() > RUNS_PER_SIZE) runs.removeLast();
        }
        return run;
    }

    void draw(MeshCanvas canvas, String text, float x, float y, UiCanvas.TextStyle style) {
        float scale = density * Math.min(4f, Math.round(canvas.rasterScale() / pixelRatio * 100) / 100f);
        var run = layout(text, style.font(), style.size(), scale);
        if (run == null) return;
        float origin = x * scale - switch (style.horizontalAlign()) {
            case LEFT -> 0;
            case CENTER -> run.advance * .5f;
            case RIGHT -> run.advance;
        };
        float baseline = y - switch (style.verticalAlign()) {
            case TOP -> run.bounds.minY();
            case MIDDLE -> (run.bounds.minY() + run.bounds.maxY()) * .5f;
            case BOTTOM -> run.bounds.maxY();
            case BASELINE -> 0;
        };
        int start = (int) Math.floor(origin);
        int second = UiRenderer.BOLD.equals(style.font()) ? (int) Math.floor(origin + style.size() * .065f * scale) : start;
        int base = (int) Math.floor(baseline * scale);
        int argb = style.color().getRGB();
        for (int i = 0; i < run.glyphs.length; i++) {
            var g = run.glyphs[i];
            if (g.width <= 2 || g.height <= 2) continue;
            if (g.texture == null && !pack(g)) continue;
            float left = (start + run.offsets[i]) / scale, top = (base + g.top) / scale;
            float width = g.width / scale, height = g.height / scale;
            float u1 = g.u + g.width * WHITE_UV, v1 = g.v + g.height * WHITE_UV;
            canvas.glyph(g.texture, left, top, width, height, g.u, g.v, u1, v1, argb);
            if (second != start) canvas.glyph(g.texture, left + (second - start) / scale, top, width, height, g.u, g.v, u1, v1, argb);
        }
    }

    private boolean pack(Glyph g) {
        if (g.width > SIDE || g.height > SIDE) return false;
        if (!pages.isEmpty() && pages.getLast().add(g)) return true;
        pages.add(new Page());
        return pages.getLast().add(g);
    }

    private static final class Face implements AutoCloseable {
        final STBTTFontinfo info = STBTTFontinfo.calloc();
        final Long2ObjectOpenHashMap<Glyph> glyphs = new Long2ObjectOpenHashMap<>();
        final Long2ObjectLinkedOpenHashMap<Object2ObjectLinkedOpenHashMap<String, Run>> runs = new Long2ObjectLinkedOpenHashMap<>();
        final ByteBuffer bytes;
        float ascent;

        Object2ObjectLinkedOpenHashMap<String, Run> runs(float size, float scale) {
            long key = ((long) Float.floatToIntBits(size) << 32) | Float.floatToIntBits(scale);
            var cached = runs.getAndMoveToFirst(key);
            if (cached == null) {
                cached = new Object2ObjectLinkedOpenHashMap<>();
                runs.putAndMoveToFirst(key, cached);
                if (runs.size() > MAX_SIZES) runs.removeLast();
            }
            return cached;
        }

        Face(ByteBuffer data) {
            bytes = MemoryUtil.memAlloc(data.remaining()).put(data.duplicate()).flip();
        }

        @Override public void close() {
            info.free();
            MemoryUtil.memFree(bytes);
        }
    }

    private static final class Glyph {
        final Face face;
        final int index, left, top, width, height, advance;
        final float scale;
        MeshImage texture;
        float u, v;

        Glyph(Face primary, Face fallback, int codePoint, float size) {
            int glyph = stbtt_FindGlyphIndex(primary.info, codePoint);
            int alternate = glyph == 0 && fallback != null ? stbtt_FindGlyphIndex(fallback.info, codePoint) : 0;
            face = alternate == 0 ? primary : fallback;
            index = alternate == 0 ? glyph : alternate;
            scale = stbtt_ScaleForMappingEmToPixels(face.info, size);
            int[] x0 = {0}, y0 = {0}, x1 = {0}, y1 = {0}, step = {0};
            stbtt_GetGlyphHMetrics(face.info, index, step, null);
            stbtt_GetGlyphBitmapBox(face.info, index, scale, scale, x0, y0, x1, y1);
            left = x0[0] - 1;
            top = y0[0] - 1;
            width = x1[0] - x0[0] + 2;
            height = y1[0] - y0[0] + 2;
            advance = Math.round(step[0] * scale);
        }
    }

    private static final class Page implements AutoCloseable {
        final NativeImage pixels = new NativeImage(SIDE, SIDE, true);
        final MeshImage texture;
        int x = 3, y, rowHeight = 3;
        int left = SIDE, top = SIDE, right, bottom;

        Page() {
            pixels.fillRect(0, 0, 2, 2, -1);
            try {
                texture = new MeshImage(pixels, false);
            } catch (Throwable failure) {
                pixels.close();
                throw failure;
            }
        }

        boolean add(Glyph g) {
            if (x + g.width > SIDE) {
                x = 0;
                y += rowHeight;
                rowHeight = 0;
            }
            if (y + g.height > SIDE) return false;
            int w = g.width - 2, h = g.height - 2;
            ByteBuffer mask = MemoryUtil.memAlloc(w * h);
            try {
                stbtt_MakeGlyphBitmap(g.face.info, mask, w, h, w, g.scale, g.scale, g.index);
                pixels.fillRect(x, y, g.width, g.height, 0x00ffffff);
                for (int j = 0; j < h; j++) {
                    for (int i = 0; i < w; i++) {
                        pixels.setPixelABGR(x + i + 1, y + j + 1, mask.get(j * w + i) << 24 | 0xffffff);
                    }
                }
            } finally {
                MemoryUtil.memFree(mask);
            }
            g.texture = texture;
            g.u = x * WHITE_UV;
            g.v = y * WHITE_UV;
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x + g.width);
            bottom = Math.max(bottom, y + g.height);
            x += g.width;
            rowHeight = Math.max(rowHeight, g.height);
            return true;
        }

        void flush() {
            if (right == 0) return;
            texture.upload(pixels, left, top, right - left, bottom - top);
            left = top = SIDE;
            right = bottom = 0;
        }

        @Override public void close() {
            texture.close();
            pixels.close();
        }
    }
}
