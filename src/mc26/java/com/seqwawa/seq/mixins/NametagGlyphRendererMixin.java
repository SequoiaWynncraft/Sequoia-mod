package com.seqwawa.seq.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.seqwawa.seq.render.NametagGlyphVisitor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import net.minecraft.client.gui.font.TextRenderable;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.renderer.feature.TextFeatureRenderer$GlyphRenderer")
abstract class NametagGlyphRendererMixin {
    @ModifyExpressionValue(
            method = "acceptRenderable",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/feature/TextFeatureRenderer$GlyphRenderer;pose:Lorg/joml/Matrix4f;"))
    private Matrix4f seq$layerNametagPill(Matrix4f pose, TextRenderable renderable) {
        return renderable instanceof TextRenderable.Styled glyph
                        && RankGradientAnimation.isBadgeLabelColor(glyph.style().getColor())
                ? NametagGlyphVisitor.foregroundPose(pose)
                : pose;
    }
}
