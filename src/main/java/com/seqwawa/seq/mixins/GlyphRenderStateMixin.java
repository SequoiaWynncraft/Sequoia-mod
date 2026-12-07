package com.seqwawa.seq.mixins;

import com.seqwawa.seq.images.DiscordEmotes;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GlyphRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The GUI samples every glyph with nearest filtering, which suits pixel fonts. A Discord emote is a picture
 * shrunk to a chat line, so it is sampled with its mip levels instead.
 */
@Mixin(GlyphRenderState.class)
abstract class GlyphRenderStateMixin {
    @Shadow
    @Final
    private TextRenderable renderable;

    @Inject(method = "textureSetup", at = @At("HEAD"), cancellable = true)
    private void seq$smoothEmotes(CallbackInfoReturnable<TextureSetup> result) {
        TextureSetup emote = DiscordEmotes.textureSetup(renderable);
        if (emote != null) result.setReturnValue(emote);
    }
}
