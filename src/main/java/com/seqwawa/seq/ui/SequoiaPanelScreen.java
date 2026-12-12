package com.seqwawa.seq.ui;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.ui.SequoiaSidebarNavigation.Destination;
import com.seqwawa.seq.ui.SequoiaSidebarNavigation.Foot;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class SequoiaPanelScreen extends Screen {
    protected final Screen parent;
    protected UiPointer pointer = UiPointer.ORIGIN;
    private final Destination destination;

    protected SequoiaPanelScreen(Component title, Screen parent, Destination destination) {
        super(title);
        this.parent = parent;
        this.destination = destination;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        pointer = UiPointer.at(mouseX, mouseY);
        beforeFrame();
        UiRenderer.renderScreen(this, this::draw);
    }

    protected void beforeFrame() {}

    protected abstract void draw(UiCanvas canvas);

    protected Foot sidebarFoot(float screenHeight) {
        return Foot.profileCard(screenHeight);
    }

    protected Screen sidebarParent() {
        return parent;
    }

    protected final void drawSidebar(UiCanvas canvas) {
        SequoiaSidebarNavigation.render(canvas, destination, pointer, sidebarFoot(canvas.metrics().height()));
    }

    protected final boolean clickSidebar(UiPointer at) {
        float height = MinecraftUiRenderer.screenHeight();
        return SequoiaSidebarNavigation.press(at, height, destination, sidebarParent(), sidebarFoot(height));
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
