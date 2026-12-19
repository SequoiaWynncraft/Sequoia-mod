package com.seqwawa.seq.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class SequoiaScreen extends Screen {
    protected SequoiaScreen(Component title) {
        super(title);
    }

    @Override
    public void added() {
        super.added();
        minecraft.onTextInputFocusChange(this, true);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics) {
        render(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
    }

    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics);
    }

    @Override
    public final void extractBackground(GuiGraphicsExtractor graphics) {
        renderBackground(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
    }

    public void renderBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics);
    }
}
