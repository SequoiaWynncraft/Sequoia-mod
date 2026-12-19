package com.seqwawa.seq.mixins;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.GuildWarStateObserver;
import com.seqwawa.seq.managers.RaidGambitRosterTracker;
import com.seqwawa.seq.ui.GuildStorageShortcutOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin<T extends AbstractContainerMenu> {
    @Shadow @Final protected int imageWidth;
    @Shadow protected int leftPos;
    @Shadow protected int topPos;
    @Shadow @Final protected T menu;

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void seq$renderGuildStorageShortcut(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        GuildStorageShortcutOverlay.render(
                graphics, menu, leftPos, topPos, imageWidth, graphics.mouseX(), graphics.mouseY());
    }

    @Inject(method = "extractContents", at = @At("TAIL"))
    private void seq$observeRaidGambitRoster(CallbackInfo ci) {
        RaidGambitRosterTracker.observe(menu, ((Screen) (Object) this).getTitle());
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void seq$clickGuildStorageShortcut(
            MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (event.isLeftMouse()
                && GuildStorageShortcutOverlay.mouseClicked(menu, leftPos, topPos, imageWidth, event.x(), event.y())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "slotClicked", at = @At("HEAD"))
    private void seq$clickWarQueueButton(
            SlotWidget widget, int slotId, int button, ContainerInput input, CallbackInfo ci) {
        if (widget == null || (input != ContainerInput.PICKUP && input != ContainerInput.SWAP)) {
            return;
        }

        String title = ((Screen) (Object) this).getTitle().getString();
        var item = widget.slot().getItem();
        GuildWarStateObserver.onAttackClick(title, item);
        if (SeqClient.guildWarTracker != null) {
            SeqClient.guildWarTracker.onSlotClick(title, item);
        }
    }
}
