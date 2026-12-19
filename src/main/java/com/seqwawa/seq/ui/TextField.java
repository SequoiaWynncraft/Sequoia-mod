package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import net.minecraft.client.input.KeyEvent;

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
        if (TextInputHelper.isFind(event)) {
            focus();
            return true;
        }
        if (!focused) return false;
        switch (event.key()) {
            case InputConstants.KEY_ESCAPE -> clear(resetScroll);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> blur();
            case InputConstants.KEY_BACKSPACE -> {
                if (backspace()) resetScroll.run();
            }
        }
        return true;
    }

    void draw(UiCanvas canvas, UiBounds bounds, float size, String placeholder, boolean clearable) {
        UiKit.field(canvas, bounds, focused, false);
        boolean empty = text.isEmpty() && !focused;
        if (clearable && !text.isEmpty()) {
            UiBounds clear = clearButton(bounds);
            UiKit.icon(canvas, UiKit.Icon.CLOSE, clear.centerX(), clear.centerY(), 11, color(TEXT_SECONDARY));
            bounds = new UiBounds(bounds.x(), bounds.y(), bounds.width() - clear.width(), bounds.height());
        }
        caret.draw(canvas, bounds, empty ? placeholder : text, size, color(empty ? TEXT_MUTED : TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, focused);
    }
}
