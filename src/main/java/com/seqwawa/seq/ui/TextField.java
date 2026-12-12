package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;

final class TextField {
    static final float TEXT_INSET = 6;
    static final int CARET_BLINK_FRAMES = 1000;

    private String text = "";
    private boolean focused;
    private int frames;

    String text() {
        return text;
    }

    boolean focused() {
        return focused;
    }

    void focus() {
        focused = true;
        frames = 0;
    }

    void blur() {
        focused = false;
    }

    boolean type(String typed) {
        if (!focused || typed == null || typed.isEmpty()) return false;
        text += typed;
        return true;
    }

    boolean backspace() {
        if (!focused || text.isEmpty()) return false;
        text = text.substring(0, text.length() - 1);
        return true;
    }

    void draw(UiCanvas canvas, UiBounds bounds, String font, float fontSize, String placeholder) {
        bounds.fill(canvas, focused ? color(CONTROL_INPUT_HOVER) : color(CONTROL_INPUT));
        if (focused) bounds.stroke(canvas, 1, color(CONTROL_BORDER));
        canvas.save();
        canvas.scissor(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        boolean showPlaceholder = text.isEmpty() && !focused;
        canvas.drawText(showPlaceholder ? placeholder : text, bounds.x() + TEXT_INSET, bounds.centerY(),
                new UiCanvas.TextStyle(font, fontSize, color(showPlaceholder ? TEXT_DISABLED : TEXT_PRIMARY),
                        UiCanvas.HorizontalAlign.LEFT, UiCanvas.VerticalAlign.MIDDLE));
        canvas.restore();

        frames++;
        if (focused && caretShown(frames)) {
            float textWidth = text.isEmpty() ? 0 : UiRenderer.measureText(text, font, fontSize).width();
            canvas.fillRect(caretX(bounds, textWidth), bounds.y() + 3, 1, bounds.height() - 6, color(TEXT_PRIMARY));
        }
    }

    static boolean caretShown(int frames) {
        return (frames / CARET_BLINK_FRAMES) % 2 == 0;
    }

    static float caretX(UiBounds bounds, float textWidth) {
        return Math.min(bounds.x() + TEXT_INSET + textWidth + 1, bounds.right() - 1);
    }
}
