package com.seqwawa.seq.mixins;

import com.seqwawa.seq.managers.GuildChatMarkers;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.SpecialGlyphs;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link GuildChatMarkers} which glyphs the fonts draw, each time the fonts have been
 * loaded: on the client thread, once the new font sets are in place.
 */
@Mixin(FontManager.class)
abstract class FontManagerMixin {
    @Shadow
    abstract FontSet getFontSetRaw(Identifier id);

    @Inject(method = "apply", at = @At("TAIL"))
    private void seq$fontsLoaded(CallbackInfo ci) {
        // A font set answers a glyph it lacks with the missing-glyph box, whose info is
        // SpecialGlyphs.MISSING; a font that is not defined at all is the missing font set.
        GuildChatMarkers.fontsLoaded((font, codePoint) -> font instanceof FontDescription.Resource resource
                && getFontSetRaw(resource.id()).source(false).getGlyph(codePoint).info() != SpecialGlyphs.MISSING);
    }
}
