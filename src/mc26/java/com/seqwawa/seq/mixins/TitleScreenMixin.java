package com.seqwawa.seq.mixins;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.ui.StartupVideoOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Unique
    private boolean seq$opened = false;

    @Inject(method = "init", at = @At("RETURN"))
    private void seq$titleScreenInit(CallbackInfo ci) {
        if (!seq$opened) {
            SeqClient.onGameStart();
            seq$opened = true;
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void seq$renderStartupVideo(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        StartupVideoOverlay.render(graphics, graphics.mouseX(), graphics.mouseY());
    }
}
