package com.seqwawa.seq.mixins;

import static com.seqwawa.seq.client.SeqClient.mc;

import com.seqwawa.seq.raids.tna.TnaBeamIndicatorHudRenderer;
import com.seqwawa.seq.ui.EventCounterHudRenderer;
import com.seqwawa.seq.ui.SettingsScreen;
import com.seqwawa.seq.ui.WarTerritoryQueueHudRenderer;
import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class InGameHudMixin {

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void seq$onRenderCrosshair(GuiGraphics context, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (mc.screen instanceof SettingsScreen) {
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void seq$onRender(GuiGraphics context, DeltaTracker tickCounter, CallbackInfo ci) {
        Screen currentScreen = mc.screen;
        if (currentScreen == null) {
            UiRenderer.renderHud(canvas -> {
                TnaBeamIndicatorHudRenderer.render(canvas);
                WarTerritoryQueueHudRenderer.render(canvas);
                EventCounterHudRenderer.render(canvas, mc.options.hideGui);
                UnlockOverlay.getInstance().render(canvas);
            });
        } else if (currentScreen instanceof ChatScreen) {
            UiRenderer.renderScreen(currentScreen, canvas -> {
                TnaBeamIndicatorHudRenderer.render(canvas);
                WarTerritoryQueueHudRenderer.render(canvas);
                EventCounterHudRenderer.render(canvas, mc.options.hideGui);
                UnlockOverlay.getInstance().render(canvas);
            });
        }
    }

}
