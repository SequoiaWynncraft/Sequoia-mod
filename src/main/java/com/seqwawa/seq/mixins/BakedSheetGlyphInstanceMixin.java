package com.seqwawa.seq.mixins;

import com.seqwawa.seq.render.GlyphSweep;
import com.seqwawa.seq.utils.ColorRamp;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.font.glyphs.BakedSheetGlyph$GlyphInstance")
abstract class BakedSheetGlyphInstanceMixin implements GlyphSweep.Glyph {
    @Shadow
    @Final
    private int color;

    @Shadow
    @Final
    private float shadowOffset;

    @Shadow
    @Final
    private Style style;

    @Unique
    private ColorRamp seq$ramp;

    @Unique
    private float seq$left;

    @Unique
    private float seq$scale;

    @Unique
    private float seq$phase;

    @Override
    public TextColor seq$color() {
        return style.getColor();
    }

    @Override
    public void seq$sweep(ColorRamp ramp, float left, float scale, float phase) {
        seq$ramp = ramp;
        seq$left = left;
        seq$scale = scale;
        seq$phase = phase;
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void seq$beginSweep(CallbackInfo ci) {
        GlyphSweep.begin(seq$ramp, seq$left, seq$scale, seq$phase, color, shadowOffset);
    }
}
