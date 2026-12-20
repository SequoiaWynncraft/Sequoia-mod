package com.seqwawa.seq.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.seqwawa.seq.utils.ColorRamp;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

class SweptVerticesTest {

    private static final int TEXT = 0xFF123456;

    private static final class Buffer implements VertexConsumer {
        private final List<String> written = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            written.add("at " + x + " " + y + " " + z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            written.add("rgba");
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            written.add("color " + Integer.toHexString(color));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            written.add("uv " + u + " " + v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            written.add("uv1 " + u + " " + v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            written.add("uv2 " + u + " " + v);
            return this;
        }

        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            written.add("normal");
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            written.add("width");
            return this;
        }
    }

    @Test
    void repaintsEachVertexAtItsOwnXAndPassesTheRestOfTheVertexThrough() {
        Buffer buffer = new Buffer();
        GlyphSweep.begin(ColorRamp.of(List.of(0x000000, 0xC86432)), 10f, 1f / 40f, Float.NaN, TEXT, 1f);
        VertexConsumer vertices = SweptVertices.over(buffer);
        Matrix4f moved = new Matrix4f().translate(100f, 0f, 0f);

        VertexConsumer afterLeft = vertices.addVertex(moved, 10f, 2f, 0f).setColor(TEXT).setUv(0.25f, 0.5f).setLight(0xF000F0);
        vertices.addVertex(moved, 50f, 2f, 0f).setColor(TEXT).setUv(0.75f, 0.5f).setLight(0xF000F0);
        SweptVertices.release();

        assertSame(vertices, afterLeft, "the glyph keeps writing through the sweep");
        assertEquals(
                List.of(
                        "at 110.0 2.0 0.0", "color ff000000", "uv 0.25 0.5", "uv2 240 240",
                        "at 150.0 2.0 0.0", "color ffc86432", "uv 0.75 0.5", "uv2 240 240"),
                buffer.written);
    }
}
