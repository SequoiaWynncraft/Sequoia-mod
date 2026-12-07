package com.seqwawa.seq.images;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * One emote's atlas on the GPU, with its mip levels, registered under its own id so world-space text can
 * draw it too. Game thread only; created and closed between frames.
 */
final class EmoteTexture implements EmoteCache.Texture {
    private final Identifier id;
    private final Texture texture;
    private final GlyphRenderTypes renderTypes;
    private final long bytes;

    private EmoteTexture(Identifier id, Texture texture, GlyphRenderTypes renderTypes, long bytes) {
        this.id = id;
        this.texture = texture;
        this.renderTypes = renderTypes;
        this.bytes = bytes;
    }

    /** Uploads every level of {@code image}. */
    static EmoteTexture upload(EmoteImage image, EmoteCache.Key key) {
        var layout = image.layout();
        Identifier id = Identifier.fromNamespaceAndPath(
                "seq", "discord_emote_texture/" + key.id() + (key.animated() ? "_a" : "_s"));
        var texture = new Texture(layout.atlasWidth(), layout.atlasHeight());
        Minecraft.getInstance().getTextureManager().register(id, texture);
        // Until the cache holds the finished EmoteTexture, nothing else can release the registration.
        try {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            var levels = image.levels();
            for (int level = 0; level < EmoteImage.LEVELS; level++)
                encoder.writeToTexture(texture.getTexture(), levels[level], NativeImage.Format.RGBA, level, 0, 0, 0,
                        layout.atlasWidth() >> level, layout.atlasHeight() >> level);
            return new EmoteTexture(id, texture, GlyphRenderTypes.createForColorTexture(id), layout.textureBytes());
        } catch (Throwable failure) {
            Minecraft.getInstance().getTextureManager().release(id);
            throw failure;
        }
    }

    /** Trilinear filtering, so an emote shrunk to a chat line keeps its detail without shimmering. */
    static GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
    }

    @Override
    public GpuTextureView view() {
        return texture.getTextureView();
    }

    @Override
    public GlyphRenderTypes renderTypes() {
        return renderTypes;
    }

    @Override
    public long bytes() {
        return bytes;
    }

    @Override
    public void close() {
        Minecraft.getInstance().getTextureManager().release(id);
    }

    /** RGBA with mip levels, written once; unlike DynamicTexture it keeps no CPU copy. */
    static final class Texture extends AbstractTexture {
        Texture(int width, int height) {
            var device = RenderSystem.getDevice();
            texture = device.createTexture(
                    () -> "Sequoia Discord emote",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    TextureFormat.RGBA8,
                    width,
                    height,
                    1,
                    EmoteImage.LEVELS);
            try {
                sampler = sampler();
                textureView = device.createTextureView(texture);
            } catch (Throwable failure) {
                texture.close();
                throw failure;
            }
        }
    }
}
