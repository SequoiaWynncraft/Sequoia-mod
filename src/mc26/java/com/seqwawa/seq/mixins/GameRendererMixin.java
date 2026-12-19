package com.seqwawa.seq.mixins;

import com.seqwawa.seq.render.MinecraftGuiOverlay;
import com.seqwawa.seq.ui.CheapestQueueEffect;
import com.seqwawa.seq.ui.unlock.UnlockPreview;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GuiRenderer guiRenderer;
    @Shadow @Final private GameRenderState gameRenderState;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;endFrame()V"))
    private void seq$renderUiLayers(CallbackInfo ci) {
        MinecraftUiRenderer.flush();
        var overlay = minecraft.gui.screen() instanceof MinecraftGuiOverlay current ? current : null;
        if (overlay == null && !CheapestQueueEffect.isActive()) return;

        var state = gameRenderState.guiRenderState;
        try {
            var window = minecraft.getWindow();
            var graphics = new GuiGraphicsExtractor(minecraft, state, window.getGuiScaledWidth(), window.getGuiScaledHeight());
            if (overlay != null) overlay.renderMinecraftGuiOverlay(graphics, MinecraftUiRenderer.metrics());
            CheapestQueueEffect.render(graphics);
            graphics.extractDeferredElements();
            guiRenderer.render();
        } finally {
            state.reset();
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void seq$afterFrame(CallbackInfo ci) {
        if (UnlockPreview.isRunning()) UnlockPreview.afterFrame(minecraft);
    }
}
