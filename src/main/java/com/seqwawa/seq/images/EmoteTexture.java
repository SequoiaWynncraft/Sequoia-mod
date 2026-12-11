package com.seqwawa.seq.images;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * One emote's atlas on the GPU, one texel per screen pixel, registered under its own id so world-space text can
 * draw it too. Game thread only; created and closed between frames.
 */
final class EmoteTexture implements EmoteCache.Texture {
    /**
     * Uploads so far, which keeps each texture's id its own: an emote built again at a new scale uploads its new
     * texture before freeing the old, and freeing the old must not release the new one's id.
     */
    private static long uploads;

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

    /** Uploads {@code image}. */
    static EmoteTexture upload(EmoteImage image, EmoteCache.Key key) {
        var layout = image.layout();
        Identifier id = Identifier.fromNamespaceAndPath(
                "seq", "discord_emote_texture/" + key.id() + (key.animated() ? "_a_" : "_s_") + uploads++);
        var texture = new Texture(layout.atlasWidth(), layout.atlasHeight());
        Minecraft.getInstance().getTextureManager().register(id, texture);
        // Until the cache holds the finished EmoteTexture, nothing else can release the registration.
        try {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), image.texels(),
                    NativeImage.Format.RGBA, 0, 0, 0, 0, layout.atlasWidth(), layout.atlasHeight());
            return new EmoteTexture(id, texture, GlyphRenderTypes.createForColorTexture(id), layout.textureBytes());
        } catch (Throwable failure) {
            Minecraft.getInstance().getTextureManager().release(id);
            throw failure;
        }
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

    /**
     * RGBA, written once; unlike DynamicTexture it keeps no CPU copy. Sampled nearest, as the GUI samples every
     * glyph, so each texel is one screen pixel.
     */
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
                    1);
            try {
                sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                textureView = device.createTextureView(texture);
            } catch (Throwable failure) {
                texture.close();
                throw failure;
            }
        }
    }
}
