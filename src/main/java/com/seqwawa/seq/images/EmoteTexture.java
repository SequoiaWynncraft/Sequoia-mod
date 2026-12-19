package com.seqwawa.seq.images;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.seqwawa.seq.utils.rendering.ClientTexture;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.resources.Identifier;

record EmoteTexture(ClientTexture texture, GlyphRenderTypes renderTypes, long bytes) implements EmoteCache.Texture {
    private static long uploads;

    static EmoteTexture upload(EmoteImage image, EmoteCache.Key key) {
        var layout = image.layout();
        Identifier id = Identifier.fromNamespaceAndPath(
                "seq", "discord_emote_texture/" + key.id() + (key.animated() ? "_a_" : "_s_") + uploads++);
        var texture = new ClientTexture(id, layout.atlasWidth(), layout.atlasHeight(), false);
        try {
            texture.upload(image.texels(), 0, 0, layout.atlasWidth(), layout.atlasHeight());
            return new EmoteTexture(texture, GlyphRenderTypes.createForColorTexture(id), layout.textureBytes());
        } catch (Throwable failure) {
            texture.release();
            throw failure;
        }
    }

    @Override public GpuTextureView view() {
        return texture.getTextureView();
    }

    @Override public void close() {
        texture.release();
    }
}
