package com.seqwawa.seq.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.ui.unlock.UnlockPreview;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void seq$onInit(CallbackInfo ci) {
        SeqClient.onMinecraftFinishedLoading();
    }

    @ModifyExpressionValue(
            method = "pauseIfInactive",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;pauseOnLostFocus:Z"))
    private boolean seq$keepPreviewRunning(boolean pauseOnLostFocus) {
        return pauseOnLostFocus && !UnlockPreview.isRunning();
    }
}
