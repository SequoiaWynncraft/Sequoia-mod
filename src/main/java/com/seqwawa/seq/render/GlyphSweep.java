package com.seqwawa.seq.render;

import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.WynncraftTextShaderColor;
import java.util.List;

/**
 * Paints a rank ramp across a run of glyphs by colouring each corner of each glyph's quad
 * with the ramp at that corner's own x, so the gradient runs through the letters instead of
 * stepping between them. A shadow takes the same ramp at a quarter of its brightness, as
 * Minecraft shades any text shadow.
 * <p>
 * The glyph being drawn is held here between its {@code render} call and the vertices that
 * call emits. Glyphs are only drawn on the render thread.
 */
public final class GlyphSweep {

    public interface Glyph {
        void seq$sweep(ColorRamp ramp, float left, float scale, float phase);
    }

    private static final int ALPHA_MASK = 0xFF000000;
    private static final int QUARTER_MASK = 0x3F3F3F;

    private static ColorRamp ramp;
    private static float left;
    private static float scale;
    private static float phase;
    private static int color;
    private static int shadowColor;
    private static float shadowOffset;
    private static float x;

    private GlyphSweep() {}

    public static void span(List<?> glyphs, int from, ColorRamp ramp, float left, float right, float phase) {
        float scale = right > left ? 1f / (right - left) : 0f;
        for (int index = from; index < glyphs.size(); index++) {
            if (glyphs.get(index) instanceof Glyph glyph) {
                glyph.seq$sweep(ramp, left, scale, phase);
            }
        }
    }

    public static void begin(ColorRamp ramp, float left, float scale, float phase, int color, float shadowOffset) {
        GlyphSweep.ramp = ramp;
        if (ramp == null) {
            return;
        }
        GlyphSweep.left = left;
        GlyphSweep.scale = scale;
        GlyphSweep.phase = phase;
        GlyphSweep.color = color;
        GlyphSweep.shadowColor = color & ALPHA_MASK | quarter(color);
        GlyphSweep.shadowOffset = shadowOffset;
    }

    public static float at(float x) {
        GlyphSweep.x = x;
        return x;
    }

    public static int paint(int vertexColor) {
        if (ramp == null) {
            return vertexColor;
        }
        if (vertexColor == color) {
            return vertexColor & ALPHA_MASK | rgbAt(ramp, left, scale, phase, x);
        }
        if (vertexColor == shadowColor) {
            return vertexColor & ALPHA_MASK | quarter(rgbAt(ramp, left, scale, phase, x - shadowOffset));
        }
        return vertexColor;
    }

    static int rgbAt(ColorRamp ramp, float left, float scale, float phase, float x) {
        double position = (x - left) * scale;
        return WynncraftTextShaderColor.safeRgb(
                Float.isNaN(phase) ? ramp.sample(position) : ramp.scroll(position, phase));
    }

    static int quarter(int rgb) {
        return rgb >> 2 & QUARTER_MASK;
    }
}
