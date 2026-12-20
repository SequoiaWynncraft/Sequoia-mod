package com.seqwawa.seq.mixins;

import com.seqwawa.seq.render.GlyphSweep;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(BakedSheetGlyph.class)
abstract class BakedSheetGlyphMixin {
    @ModifyArg(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;addVertex(Lorg/joml/Matrix4fc;FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"),
            index = 1)
    private float seq$sweepAt(float x) {
        return GlyphSweep.at(x);
    }

    @ModifyArg(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setColor(I)Lcom/mojang/blaze3d/vertex/VertexConsumer;"),
            index = 0)
    private int seq$sweepColor(int color) {
        return GlyphSweep.paint(color);
    }
}
