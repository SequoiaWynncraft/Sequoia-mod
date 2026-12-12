package com.seqwawa.seq.ui;

import static org.lwjgl.glfw.GLFW.*;

import com.seqwawa.seq.ui.SequoiaSidebarNavigation.Destination;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class SequoiaScreen extends Screen {
    private final Home home = new Home();

    public SequoiaScreen() {
        super(Component.literal("Sequoia"));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        var pointer = UiPointer.at(mouseX, mouseY);
        UiRenderer.renderScreen(this, canvas -> home.draw(canvas, pointer));
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() == 0 && open(home.hit(UiPointer.at(click)))) return true;
        return super.mouseClicked(click, outsideScreen);
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        switch (event.key()) {
            case GLFW_KEY_UP -> home.move(true);
            case GLFW_KEY_DOWN -> home.move(false);
            case GLFW_KEY_TAB -> home.move((event.modifiers() & GLFW_MOD_SHIFT) != 0);
            case GLFW_KEY_SPACE, GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> {
                return open(home.focused());
            }
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    private boolean open(Destination destination) {
        if (destination == null) return false;
        SequoiaSidebarNavigation.open(destination, this);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
