package com.seqwawa.seq.ui;

import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import net.minecraft.client.input.MouseButtonEvent;

public record UiPointer(float x, float y) {

    public static final UiPointer ORIGIN = new UiPointer(0, 0);

    public static UiPointer at(double guiX, double guiY) {
        return new UiPointer(MinecraftUiRenderer.mouseX(guiX), MinecraftUiRenderer.mouseY(guiY));
    }

    public static UiPointer at(MouseButtonEvent event) {
        return at(event.x(), event.y());
    }
}
