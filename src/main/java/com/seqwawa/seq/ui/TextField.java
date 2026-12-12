package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.utils.rendering.UiCanvas;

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

    void draw(UiCanvas canvas, UiBounds bounds, float size, String placeholder, UiKit.Icon icon) {
        UiKit.field(canvas, bounds, focused, false);
        boolean empty = text.isEmpty() && !focused;
        if (empty && icon != null && bounds.width() > 58) {
            UiKit.icon(canvas, icon, bounds.x() + 11, bounds.centerY(), 11, color(TEXT_MUTED));
            bounds = new UiBounds(bounds.x() + 15, bounds.y(), bounds.width() - 15, bounds.height());
        }
        caret.draw(canvas, bounds, empty ? placeholder : text, size, color(empty ? TEXT_MUTED : TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, focused);
    }
}
