package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.nio.ByteBuffer;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

final class MeshPipeline implements AutoCloseable {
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

    private final Matrix4f identity = new Matrix4f();
    private final Vector4f white = new Vector4f(1);
    private final Vector3f zero = new Vector3f();
    private final CachedOrthoProjectionMatrixBuffer projection =
            new CachedOrthoProjectionMatrixBuffer("Sequoia UI", -1, 1, true);
    private MappableRingBuffer stream;

    BufferBuilder vertices(ByteBufferBuilder staging) {
        return new BufferBuilder(staging, PIPELINE.getVertexFormatMode(), PIPELINE.getVertexFormat());
    }

    void draw(UiRenderMetrics metrics, MeshData mesh, Consumer<RenderPass> submit) {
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
            submit.accept(pass);
        }
        stream.rotate();
    }

    @Override public void close() {
        if (stream != null) stream.close();
        projection.close();
    }
}
