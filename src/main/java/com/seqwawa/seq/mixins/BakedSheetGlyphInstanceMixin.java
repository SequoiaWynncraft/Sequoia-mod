package com.seqwawa.seq.mixins;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.seqwawa.seq.render.GlyphSweep;
import com.seqwawa.seq.render.SweptVertices;
import com.seqwawa.seq.utils.ColorRamp;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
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

    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private VertexConsumer seq$sweepVertices(VertexConsumer vertices) {
        if (seq$ramp == null) {
            return vertices;
        }
        GlyphSweep.begin(seq$ramp, seq$left, seq$scale, seq$phase, color, shadowOffset);
        return SweptVertices.over(vertices);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void seq$releaseVertices(CallbackInfo ci) {
        if (seq$ramp != null) {
            SweptVertices.release();
        }
    }
}
