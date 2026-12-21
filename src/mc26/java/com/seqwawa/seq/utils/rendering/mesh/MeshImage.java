package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.nio.ByteBuffer;

final class MeshImage implements UiImage, AutoCloseable {
    private final GpuTexture texture;
    private final GpuTextureView view;
    private final FilterMode filter;

    MeshImage(int width, int height, boolean nearest, ByteBuffer rgba) {
        var device = RenderSystem.getDevice();
        filter = nearest ? FilterMode.NEAREST : FilterMode.LINEAR;
        texture = device.createTexture("Sequoia UI", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        try {
            device.createCommandEncoder().writeToTexture(texture, rgba, 0, 0, 0, 0, width, height);
            view = device.createTextureView(texture);
        } catch (Throwable failure) {
            texture.close();
            throw failure;
        }
    }

    MeshImage(NativeImage image, boolean nearest) {
        this(image.getWidth(), image.getHeight(), nearest, image.getPixelBytes());
    }

    void write(ByteBuffer rgba) {
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, rgba, 0, 0, 0, 0, width(), height());
    }

    void upload(NativeImage image, int x, int y, int width, int height) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        int stride = image.getWidth() * Integer.BYTES;
        int rowBytes = width * Integer.BYTES;
        var pixels = image.getPixelBytes();
        var staging = encoder.transientMemory().allocateStaging((long) rowBytes * height, Integer.BYTES, GpuBuffer.USAGE_COPY_SRC);
        try (staging) {
            for (int row = 0; row < height; row++) {
                staging.data().put(row * rowBytes, pixels, (y + row) * stride + x * Integer.BYTES, rowBytes);
            }
        }
        encoder.copyBufferToTexture(staging.slice(), 0, 0, width, height, texture, x, y, width, height, 0, 0);
    }

    void draw(RenderPass pass, int first, int count) {
        pass.setUniform("Sampler0", view, RenderSystem.getSamplerCache().getClampToEdge(filter));
        pass.draw(count, 1, first, 0);
    }

    @Override public int width() { return texture.getWidth(0); }
    @Override public int height() { return texture.getHeight(0); }

    @Override public void close() {
        view.close();
        texture.close();
    }
}
