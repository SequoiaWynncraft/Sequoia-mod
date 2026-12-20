package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.util.function.Consumer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;

final class MeshPipeline implements AutoCloseable {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("seq", "pipeline/ui"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .build();

    private final Matrix4f identity = new Matrix4f();
    private final Projection projection = new Projection();
    private final ProjectionMatrixBuffer matrices = new ProjectionMatrixBuffer("Sequoia UI");

    BufferBuilder vertices(ByteBufferBuilder staging) {
        return new BufferBuilder(staging, PIPELINE.getPrimitiveTopology(), PIPELINE.getVertexFormatBinding(0));
    }

    void draw(UiRenderMetrics metrics, MeshData mesh, Consumer<RenderPass> submit) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var vertices = encoder.transientMemory().uploadGpu(mesh.vertexBuffer(), Float.BYTES, GpuBuffer.USAGE_VERTEX);
        projection.setupOrtho(-1, 1, metrics.width(), metrics.height(), true);
        var ortho = matrices.getBuffer(projection);
        var transform = RenderSystem.getDynamicUniforms().writeTransform(identity);
        var target = SeqClient.mc.gameRenderer.mainRenderTarget().getColorTextureView();
        try (var pass = encoder.createRenderPass(() -> "Sequoia UI", RenderPassLayouts.COLOR_ONLY, target)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE, pass.activeSubpass()));
            pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
            pass.setUniform("Projection", ortho);
            pass.setUniform("DynamicTransforms", transform);
            pass.setVertexBuffer(0, vertices);
            submit.accept(pass);
        }
    }

    @Override public void close() {
        matrices.close();
    }
}
