package com.seqwawa.seq.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seqwawa.seq.render.GlyphSweep;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.RankGradientAnimation;
import java.util.List;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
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

@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
public class FontPreparedTextBuilderMixin {
    @Shadow
    @Final
    List<TextRenderable.Styled> glyphs;

    @Unique
    private RankGradientAnimation.Stop seq$stop;

    @Unique
    private RankGradientAnimation.Sweep seq$sweep;

    @Unique
    private ColorRamp seq$ramp;

    @Unique
    private int seq$from;

    @Unique
    private float seq$left;

    @Unique
    private float seq$right;

    @Unique
    private float seq$phase;

    @ModifyVariable(
            method = "getTextColor(Lnet/minecraft/network/chat/TextColor;)I",
            at = @At("HEAD"),
            argsOnly = true)
    private TextColor seq$animateRankGradient(TextColor color) {
        seq$stop = RankGradientAnimation.stopOf(color);
        return seq$stop == null ? color : RankGradientAnimation.shown(color, seq$stop);
    }

    @WrapOperation(
            method = "accept(ILnet/minecraft/network/chat/Style;Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;createGlyph(FFIILnet/minecraft/network/chat/Style;FF)Lnet/minecraft/client/gui/font/TextRenderable$Styled;"))
    private TextRenderable.Styled seq$sweepName(
            BakedGlyph baked,
            float x,
            float y,
            int color,
            int shadowColor,
            Style style,
            float boldOffset,
            float shadowOffset,
            Operation<TextRenderable.Styled> original) {
        RankGradientAnimation.Stop stop = seq$stop;
        RankGradientAnimation.Sweep sweep = stop == null ? null : stop.sweep();
        if (sweep != seq$sweep) {
            seq$closeSweep();
            ColorRamp ramp = RankGradientAnimation.sweptRamp(stop);
            if (ramp != null) {
                seq$sweep = sweep;
                seq$ramp = ramp;
                seq$from = glyphs.size();
                seq$left = x;
                seq$phase = RankGradientAnimation.sweepPhase(stop);
            }
        }
        if (seq$sweep != null) {
            seq$right = x + baked.info().getAdvance(style.isBold());
        }
        return original.call(baked, x, y, color, shadowColor, style, boldOffset, shadowOffset);
    }

    @Inject(method = "visit(Lnet/minecraft/client/gui/Font$GlyphVisitor;)V", at = @At("HEAD"))
    private void seq$finishSweep(CallbackInfo ci) {
        seq$closeSweep();
    }

    @Unique
    private void seq$closeSweep() {
        if (seq$sweep == null) {
            return;
        }
        GlyphSweep.span(glyphs, seq$from, seq$ramp, seq$left, seq$right, seq$phase);
        seq$sweep = null;
        seq$ramp = null;
    }
}
