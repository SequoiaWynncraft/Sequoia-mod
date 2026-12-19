package com.seqwawa.seq.utils.rendering;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

public final class ClientTexture extends AbstractTexture {
    private final Identifier id;

    public ClientTexture(Identifier id, int width, int height, boolean smooth) {
        this(id, width, height, smooth, null);
    }

    public ClientTexture(Identifier id, NativeImage image) {
        this(id, image.getWidth(), image.getHeight(), false, image);
    }

    private ClientTexture(Identifier id, int width, int height, boolean smooth, NativeImage image) {
        this.id = id;
        var device = RenderSystem.getDevice();
        texture = device.createTexture(id::toString, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                TextureFormat.RGBA8, width, height, 1, 1);
        try {
            if (image != null) device.createCommandEncoder().writeToTexture(texture, image);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(smooth ? FilterMode.LINEAR : FilterMode.NEAREST);
            textureView = device.createTextureView(texture);
            Minecraft.getInstance().getTextureManager().register(id, this);
        } catch (Throwable failure) {
            close();
            throw failure;
        }
    }

    public static int maxSize() {
        return RenderSystem.getDevice().getMaxTextureSize();
    }

    public Identifier id() {
        return id;
    }

    public boolean isRegistered() {
        return Minecraft.getInstance().getTextureManager().getTexture(id) == this;
    }

    public void upload(ByteBuffer pixels, int x, int y, int width, int height) {
        RenderSystem.getDevice().createCommandEncoder()
                .writeToTexture(texture, pixels, NativeImage.Format.RGBA, 0, 0, x, y, width, height);
    }

    public void release() {
        Minecraft.getInstance().getTextureManager().release(id);
    }
}
