package com.seqwawa.seq.mixins;

import com.seqwawa.seq.images.DiscordEmotes;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.gui.font.FontManager$CachedFontProvider")
abstract class FontManagerCachedFontProviderMixin {
    @Shadow
    private GlyphSource getGlyphSource(FontDescription description) {
        throw new AssertionError();
    }

    @Inject(method = "getGlyphSource", at = @At("HEAD"), cancellable = true)
    private void seq$discordEmote(FontDescription description, CallbackInfoReturnable<GlyphSource> result) {
        if (!(description instanceof FontDescription.Resource resource) || !DiscordEmotes.claims(resource.id())) return;
        GlyphSource text = getGlyphSource(FontDescription.DEFAULT);
        GlyphSource glyphs = DiscordEmotes.glyphs(resource.id(), text);
        result.setReturnValue(glyphs != null ? glyphs : text);
    }
}
