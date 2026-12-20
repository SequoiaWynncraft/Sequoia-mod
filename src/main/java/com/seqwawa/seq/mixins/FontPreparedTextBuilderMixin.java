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
    private ColorRamp seq$glyphRamp;

    @Unique
    private RankGradientAnimation.Sweep seq$sweep;

    @Unique
    private ColorRamp seq$ramp;

    @Unique
    private int seq$from;

    @Unique
    private int seq$to;

    @Unique
    private boolean seq$gap;

    @Unique
    private boolean seq$mixed;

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
        RankGradientAnimation.Stop stop = RankGradientAnimation.stopOf(color);
        seq$stop = stop;
        if (stop == null) {
            return color;
        }
        seq$glyphRamp = RankGradientAnimation.sweptRamp(stop);
        return seq$glyphRamp != null ? color : RankGradientAnimation.shown(color, stop);
    }

    @WrapOperation(
            method = "accept(ILnet/minecraft/network/chat/Style;Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;createGlyph(FFIILnet/minecraft/network/chat/Style;FF)Lnet/minecraft/client/gui/font/TextRenderable$Styled;"))
    private TextRenderable.Styled seq$sweepGlyph(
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
        ColorRamp ramp = stop == null ? null : seq$glyphRamp;
        TextRenderable.Styled glyph = original.call(baked, x, y, color, shadowColor, style, boldOffset, shadowOffset);
        if (ramp == null) {
            seq$gap = seq$sweep != null;
            return glyph;
        }
        if (stop.sweep() != seq$sweep) {
            seq$closeSweep();
            seq$sweep = stop.sweep();
            seq$ramp = ramp;
            seq$from = glyphs.size();
            seq$to = seq$from;
            seq$mixed = false;
            seq$left = x;
            seq$right = x;
            seq$phase = RankGradientAnimation.sweepPhase(stop);
        }
        seq$mixed |= seq$gap;
        seq$gap = false;
        seq$left = Math.min(seq$left, x);
        seq$right = Math.max(seq$right, x + baked.info().getAdvance(style.isBold()));
        if (glyph != null) {
            seq$to = glyphs.size() + 1;
        }
        return glyph;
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
        GlyphSweep.span(
                glyphs, seq$from, seq$to, seq$mixed ? seq$sweep : null, seq$ramp, seq$left, seq$right, seq$phase);
        seq$sweep = null;
        seq$ramp = null;
        seq$gap = false;
    }
}
