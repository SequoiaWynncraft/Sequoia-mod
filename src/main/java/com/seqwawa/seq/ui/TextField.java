package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.utils.rendering.UiCanvas;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

final class TextField {
    private final UiCaret caret = new UiCaret();
    private String text = "";
    private boolean focused;

    String text() {
        return text;
    }

    boolean focused() {
        return focused;
    }

    void focus() {
        focused = true;
        caret.reset();
    }

    void blur() {
        focused = false;
    }

    boolean type(String typed) {
        if (!focused || typed == null || typed.isEmpty()) return false;
        caret.reset();
        text += typed;
        return true;
    }

    boolean backspace() {
        if (!focused || text.isEmpty()) return false;
        caret.reset();
        text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        return true;
    }

    private static UiBounds clearButton(UiBounds bounds) {
        float width = Math.min(bounds.width() / 2, bounds.height());
        return new UiBounds(bounds.right() - width, bounds.y(), width, bounds.height());
    }

    boolean clickSearch(UiBounds bounds, UiPointer at, Runnable resetScroll) {
        if (!bounds.contains(at)) {
            blur();
            return false;
        }
        if (!text.isEmpty() && clearButton(bounds).contains(at)) {
            clear(resetScroll);
        } else {
            focus();
        }
        return true;
    }

    private void clear(Runnable resetScroll) {
        text = "";
        blur();
        resetScroll.run();
    }

    boolean searchKey(KeyEvent event, Runnable resetScroll) {
        if (event.key() == GLFW.GLFW_KEY_F && (event.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0) {
            focus();
            return true;
        }
        if (!focused) return false;
        switch (event.key()) {
            case GLFW.GLFW_KEY_ESCAPE -> clear(resetScroll);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> blur();
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (backspace()) resetScroll.run();
            }
        }
        return true;
    }

    void draw(UiCanvas canvas, UiBounds bounds, float size, String placeholder, UiKit.Icon icon) {
        UiKit.field(canvas, bounds, focused, false);
        boolean empty = text.isEmpty() && !focused;
        if (!text.isEmpty() && icon == UiKit.Icon.SEARCH) {
            UiBounds clear = clearButton(bounds);
            UiKit.icon(canvas, UiKit.Icon.CLOSE, clear.centerX(), clear.centerY(), 11, color(TEXT_SECONDARY));
            bounds = new UiBounds(bounds.x(), bounds.y(), bounds.width() - clear.width(), bounds.height());
        } else if (empty && icon != null && bounds.width() > 58) {
            UiKit.icon(canvas, icon, bounds.x() + 11, bounds.centerY(), 11, color(TEXT_MUTED));
            bounds = new UiBounds(bounds.x() + 15, bounds.y(), bounds.width() - 15, bounds.height());
        }
        caret.draw(canvas, bounds, empty ? placeholder : text, size, color(empty ? TEXT_MUTED : TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, focused);
    }
}
