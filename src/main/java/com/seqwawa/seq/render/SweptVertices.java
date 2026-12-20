package com.seqwawa.seq.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4fc;

/**
 * Stands between a swept glyph and the buffer it draws into, so each vertex can take the
 * ramp colour at its own x whoever writes the quad. Sodium replaces the glyph's own quad
 * writer for buffers it knows; it does not know this one, so it leaves the glyph to
 * Minecraft's vertex-by-vertex path, which passes through here.
 * <p>
 * One instance is reused for every swept glyph. Glyphs are only drawn on the render thread.
 *
 * @see <a href="https://github.com/CaffeineMC/sodium/blob/dev/common/src/main/java/net/caffeinemc/mods/sodium/mixin/features/render/gui/font/BakedGlyphMixin.java">Sodium's glyph writer</a>
 */
public final class SweptVertices extends VertexRelay {

    private static final SweptVertices SHARED = new SweptVertices();

    private SweptVertices() {}

    public static VertexConsumer over(VertexConsumer target) {
        SHARED.target = target;
        return SHARED;
    }

    public static void release() {
        SHARED.target = null;
    }

    @Override
    public VertexConsumer addVertex(Matrix4fc pose, float x, float y, float z) {
        GlyphSweep.at(x);
        target.addVertex(pose, x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int color) {
        target.setColor(GlyphSweep.paint(color));
        return this;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        target.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        target.setColor(red, green, blue, alpha);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        target.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        target.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        target.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        target.setNormal(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        target.setLineWidth(width);
        return this;
    }
}
