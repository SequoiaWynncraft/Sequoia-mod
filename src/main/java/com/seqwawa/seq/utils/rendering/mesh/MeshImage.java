package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.nio.ByteBuffer;
import java.util.function.Consumer;

final class MeshImage implements UiImage, AutoCloseable {
    private final GpuTexture texture;
    private final GpuTextureView view;
    private final FilterMode filter;

    private MeshImage(int width, int height, boolean nearest, Consumer<GpuTexture> upload) {
        var device = RenderSystem.getDevice();
        filter = nearest ? FilterMode.NEAREST : FilterMode.LINEAR;
        texture = device.createTexture("Sequoia UI", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                TextureFormat.RGBA8, width, height, 1, 1);
        try {
            upload.accept(texture);
            view = device.createTextureView(texture);
        } catch (Throwable failure) {
            texture.close();
            throw failure;
        }
    }

    MeshImage(NativeImage image, boolean nearest) {
        this(image.getWidth(), image.getHeight(), nearest,
                gpu -> RenderSystem.getDevice().createCommandEncoder().writeToTexture(gpu, image));
    }

    MeshImage(int width, int height, boolean nearest, ByteBuffer rgba) {
        this(width, height, nearest, gpu -> RenderSystem.getDevice().createCommandEncoder()
                .writeToTexture(gpu, rgba, NativeImage.Format.RGBA, 0, 0, 0, 0, width, height));
    }

    void write(ByteBuffer rgba) {
        RenderSystem.getDevice().createCommandEncoder()
                .writeToTexture(texture, rgba, NativeImage.Format.RGBA, 0, 0, 0, 0, width(), height());
    }

    void upload(NativeImage image, int x, int y, int width, int height) {
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image, 0, 0, x, y, width, height, x, y);
    }

    void draw(RenderPass pass, int first, int count) {
        pass.bindTexture("Sampler0", view, RenderSystem.getSamplerCache().getClampToEdge(filter));
        pass.draw(first, count);
    }

    @Override public int width() { return texture.getWidth(0); }
    @Override public int height() { return texture.getHeight(0); }

    @Override
    public void close() {
        view.close();
        texture.close();
    }
}
