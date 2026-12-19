package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderBackend;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import com.seqwawa.seq.utils.rendering.UiTextMetrics;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class MeshBackend implements UiRenderBackend {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("seq", "pipeline/ui"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0")
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.TRIANGLES)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();

    private final Set<MeshImage> images = new HashSet<>();
    private final UiFonts fonts = new UiFonts();
    private final MeshCanvas canvas = new MeshCanvas(fonts);
    private final Matrix4f identity = new Matrix4f();
    private final Vector4f white = new Vector4f(1);
    private final Vector3f zero = new Vector3f();
    private ByteBufferBuilder staging;
    private MappableRingBuffer stream;
    private CachedOrthoProjectionMatrixBuffer projection;

    @Override public boolean initialize() {
        RenderSystem.assertOnRenderThread();
        staging = new ByteBufferBuilder(256 * 1024);
        projection = new CachedOrthoProjectionMatrixBuffer("Sequoia UI", -1, 1, true);
        return true;
    }

    @Override public boolean isAvailable() { return projection != null; }

    @Override public boolean registerFont(String name, ByteBuffer data) { return fonts.register(name, data); }

    @Override public UiTextMetrics measureText(String text, String font, float size) {
        return fonts.measure(text, font, size);
    }

    @Override public UiImage createImage(ByteBuffer data, boolean nearestNeighbor) {
        MeshImage image = MeshImage.decode(data, nearestNeighbor);
        if (image != null) images.add(image);
        return image;
    }

    @Override public void deleteImage(UiImage image) {
        if (image instanceof MeshImage mesh && images.remove(mesh)) mesh.close();
    }

    @Override public void renderFrame(UiRenderMetrics metrics, List<Consumer<UiCanvas>> commands) {
        RenderSystem.assertOnRenderThread();
        fonts.beginFrame(metrics);
        var vertices = new BufferBuilder(staging, PIPELINE.getVertexFormatMode(), PIPELINE.getVertexFormat());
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
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        ByteBuffer data = mesh.vertexBuffer();
        int bytes = data.remaining();
        if (stream == null || stream.size() < bytes) {
            if (stream != null) stream.close();
            stream = new MappableRingBuffer(() -> "Sequoia UI vertices", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE,
                    Integer.highestOneBit(bytes - 1) << 1);
        }
        var buffer = stream.currentBuffer();
        try (var mapped = encoder.mapBuffer(buffer.slice(0, bytes), false, true)) {
            mapped.data().put(data);
        }
        var ortho = projection.getBuffer(metrics.width(), metrics.height());
        var transform = RenderSystem.getDynamicUniforms().writeTransform(identity, white, zero, identity);
        var target = SeqClient.mc.getMainRenderTarget().getColorTextureView();
        try (var pass = encoder.createRenderPass(() -> "Sequoia UI", target, OptionalInt.empty())) {
            pass.setPipeline(PIPELINE);
            pass.setUniform("Projection", ortho);
            pass.setUniform("DynamicTransforms", transform);
            pass.setVertexBuffer(0, buffer);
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
                ((MeshImage) batch.image()).bind(pass);
                pass.draw(batch.first(), end - batch.first());
            }
        }
        stream.rotate();
    }

    @Override public void close() {
        if (stream != null) stream.close();
        if (staging != null) staging.close();
        if (projection != null) projection.close();
        stream = null;
        staging = null;
        projection = null;
        fonts.close();
        images.forEach(MeshImage::close);
        images.clear();
    }
}
