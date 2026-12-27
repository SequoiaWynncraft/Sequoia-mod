package com.seqwawa.seq.mixins;

import static com.seqwawa.seq.client.SeqClient.mc;

import com.seqwawa.seq.raids.tna.TnaBeamIndicatorHudRenderer;
import com.seqwawa.seq.ui.EventCounterHudRenderer;
import com.seqwawa.seq.ui.SettingsScreen;
import com.seqwawa.seq.ui.WarTerritoryQueueHudRenderer;
import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class InGameHudMixin {
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void seq$onRenderCrosshair(CallbackInfo ci) {
        if (mc.gui.screen() instanceof SettingsScreen) ci.cancel();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void seq$onRender(CallbackInfo ci) {
        Screen screen = mc.gui.screen();
        if (screen == null) {
            UiRenderer.renderHud(InGameHudMixin::seq$drawOverlays);
        } else if (screen instanceof ChatScreen) {
            UiRenderer.renderScreen(screen, InGameHudMixin::seq$drawOverlays);
        }
    }

    @Unique
    private static void seq$drawOverlays(UiCanvas canvas) {
        TnaBeamIndicatorHudRenderer.render(canvas);
        WarTerritoryQueueHudRenderer.render(canvas);
        EventCounterHudRenderer.render(canvas, mc.gui.hud.isHidden());
        UnlockOverlay.getInstance().render(canvas);
    }
}
