package com.seqwawa.seq.ui;

import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;

public record UiBounds(float x, float y, float width, float height) {

    public float right() {
        return x + width;
    }

    public float bottom() {
        return y + height;
    }

    public float centerX() {
        return x + width / 2f;
    }

    public float centerY() {
        return y + height / 2f;
    }

    public boolean contains(float pointX, float pointY) {
        return width > 0 && height > 0 && pointX >= x && pointX <= x + width
                && pointY >= y && pointY <= y + height;
    }

    public boolean contains(UiPointer pointer) {
        return contains(pointer.x(), pointer.y());
    }

    public UiBounds inset(float dx, float dy) {
        return new UiBounds(x + dx, y + dy, width - 2 * dx, height - 2 * dy);
    }

    void fill(UiCanvas canvas, Color color) { canvas.fillRect(x, y, width, height, color); }
    void stroke(UiCanvas canvas, float thickness, Color color) { canvas.strokeRect(x, y, width, height, thickness, color); }
}
