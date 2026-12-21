package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderBackend;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import com.seqwawa.seq.utils.rendering.UiTextMetrics;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

public final class MeshBackend implements UiRenderBackend {
    private final Set<MeshImage> images = new HashSet<>();
    private final UiFonts fonts = new UiFonts();
    private final MeshCanvas canvas = new MeshCanvas(fonts);
    private ByteBufferBuilder staging;
    private MeshPipeline pipeline;

    @Override public boolean initialize() {
        RenderSystem.assertOnRenderThread();
        staging = new ByteBufferBuilder(256 * 1024);
        pipeline = new MeshPipeline();
        return true;
    }

    @Override public boolean isAvailable() { return pipeline != null; }

    @Override public boolean registerFont(String name, ByteBuffer data) { return fonts.register(name, data); }

    @Override public UiTextMetrics measureText(String text, String font, float size) {
        return fonts.measure(text, font, size);
    }

    @Override public UiImage createImage(ByteBuffer data, boolean nearestNeighbor) {
        MeshImage image = decode(data, nearestNeighbor);
        if (image != null) images.add(image);
        return image;
    }

    @Override public UiImage createImage(int width, int height, ByteBuffer rgba, boolean nearestNeighbor) {
        if (rgba == null || width <= 0 || height <= 0 || rgba.remaining() < width * height * 4) return null;
        MeshImage image = new MeshImage(width, height, nearestNeighbor, rgba);
        images.add(image);
        return image;
    }

    @Override public void updateImage(UiImage image, ByteBuffer rgba) {
        if (image instanceof MeshImage mesh && images.contains(mesh)) mesh.write(rgba);
    }

    private static MeshImage decode(ByteBuffer source, boolean nearest) {
        if (source == null || !source.hasRemaining()) return null;
        ByteBuffer data = source.isDirect() ? source : MemoryUtil.memAlloc(source.remaining());
        try {
            if (data != source) data.put(source.duplicate()).flip();
            int[] w = new int[1], h = new int[1];
            ByteBuffer rgba = STBImage.stbi_load_from_memory(data, w, h, new int[1], 4);
            if (rgba == null) return null;
            try {
                return new MeshImage(w[0], h[0], nearest, rgba);
            } finally {
                STBImage.stbi_image_free(rgba);
            }
        } finally {
            if (data != source) MemoryUtil.memFree(data);
        }
    }

    @Override public void deleteImage(UiImage image) {
        if (image instanceof MeshImage mesh && images.remove(mesh)) mesh.close();
    }

    @Override public void renderFrame(UiRenderMetrics metrics, List<Consumer<UiCanvas>> commands) {
        RenderSystem.assertOnRenderThread();
        fonts.beginFrame(metrics);
        var vertices = pipeline.vertices(staging);
        canvas.begin(metrics, vertices, fonts.white());
        for (var command : commands) {
            try {
                command.accept(canvas);
            } catch (RuntimeException error) {
                SeqClient.LOGGER.error("UI draw failed", error);
                canvas.reset();
            }
        }
        try (MeshData mesh = vertices.build()) {
            if (mesh == null) return;
            fonts.flush();
            draw(metrics, mesh);
        }
    }

    private void draw(UiRenderMetrics metrics, MeshData mesh) {
        pipeline.draw(metrics, mesh, pass -> {
            var batches = canvas.batches;
            for (int i = 0; i < batches.size(); i++) {
                var batch = batches.get(i);
                int end = i + 1 == batches.size() ? mesh.drawState().vertexCount() : batches.get(i + 1).first();
                if (end == batch.first()) continue;
                var clip = batch.clip();
                if (clip == null) {
                    pass.disableScissor();
                } else {
                    if (clip.right() <= clip.left() || clip.bottom() <= clip.top()) continue;
                    pass.enableScissor(clip.left(), metrics.framebufferHeight() - clip.bottom(),
                            clip.right() - clip.left(), clip.bottom() - clip.top());
                }
                ((MeshImage) batch.image()).draw(pass, batch.first(), end - batch.first());
            }
        });
    }

    @Override public void close() {
        if (staging != null) staging.close();
        if (pipeline != null) pipeline.close();
        staging = null;
        pipeline = null;
        fonts.close();
        images.forEach(MeshImage::close);
        images.clear();
    }
}
