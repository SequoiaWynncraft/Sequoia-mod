package com.seqwawa.seq.utils.rendering.mesh;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.awt.Color;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MeshCanvasTest {
    private record Image(int width, int height) implements UiImage {}

    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_TEX_COLOR;
    private static final int STRIDE = FORMAT.getVertexSize();
    private final ByteBufferBuilder buffer = new ByteBufferBuilder(1024);
    private final BufferBuilder vertices = new BufferBuilder(buffer, VertexFormat.Mode.TRIANGLES, FORMAT);
    private final MeshCanvas canvas = new MeshCanvas(null);
    private final UiImage atlas = new Image(1024, 1024);

    MeshCanvasTest() {
        canvas.begin(new UiRenderMetrics(1600, 900, 2, 1), vertices, atlas);
    }

    @AfterEach void close() {
        buffer.close();
    }

    @Test void adjacentFractionalTilesShareAnEdgeAndRetainAlpha() {
        var tile = new Image(256, 256);
        float x = 10.25f, span = 11.3f;
        canvas.drawImageTile(tile, x, 20, span, span, .35f);
        canvas.drawImageTile(tile, x + span, 20, span, span, .35f);
        try (var mesh = vertices.buildOrThrow()) {
            var bytes = mesh.vertexBuffer();
            assertEquals(12, mesh.drawState().vertexCount());
            assertEquals(x + span, bytes.getFloat(STRIDE));
            assertEquals(bytes.getFloat(STRIDE), bytes.getFloat(6 * STRIDE));
            for (int i = 0; i < 12; i++) assertEquals(89, bytes.get((i + 1) * STRIDE - 1));
        }
    }

    @Test void batchesPreserveOrderAndRestoreTransformedClips() {
        var tile = new Image(64, 64);
        canvas.fillRect(2, 2, 6, 8, Color.WHITE);
        canvas.save();
        canvas.translate(5, 6);
        canvas.scale(2, 3);
        canvas.scissor(1, 2, 10, 4);
        canvas.drawImage(tile, 1, 2, 10, 4, 1);
        canvas.restore();
        canvas.fillRect(0, 2, 1, 2, new Color(32, 96, 160, 224));
        canvas.glyph(atlas, 1, 2, 2, 2, 0, 0, .5f, .5f, -1);
        try (var mesh = vertices.buildOrThrow()) {
            assertEquals(List.of(new MeshCanvas.Batch(atlas, null, 0),
                    new MeshCanvas.Batch(tile, new MeshCanvas.Clip(14, 24, 54, 48), 6),
                    new MeshCanvas.Batch(atlas, null, 12)), canvas.batches);
            var bytes = mesh.vertexBuffer();
            assertEquals(7, bytes.getFloat(6 * STRIDE));
            assertEquals(12, bytes.getFloat(6 * STRIDE + 4));
            assertEquals(0, bytes.getFloat(12 * STRIDE));
            assertEquals(32, bytes.get(13 * STRIDE - 4));
            assertEquals(224, Byte.toUnsignedInt(bytes.get(13 * STRIDE - 1)));
        }
    }

    @Test void adjacentRankColumnsClipGlyphUvsInOneBatch() {
        for (int x = 0; x < 8; x++) {
            canvas.scissor(x, 0, 1, 8);
            canvas.glyph(atlas, 2, 0, 4, 8, 0, 0, .5f, .5f, -1);
        }
        try (var mesh = vertices.buildOrThrow()) {
            assertEquals(1, canvas.batches.size());
            assertEquals(24, mesh.drawState().vertexCount());
            var bytes = mesh.vertexBuffer();
            for (int i = 0; i < 4; i++) {
                assertEquals(i + 2, bytes.getFloat(i * 6 * STRIDE));
                assertEquals(i / 8f, bytes.getFloat(i * 6 * STRIDE + 12));
                assertEquals((i + 1) / 8f, bytes.getFloat((i * 6 + 1) * STRIDE + 12));
            }
        }
    }
}
