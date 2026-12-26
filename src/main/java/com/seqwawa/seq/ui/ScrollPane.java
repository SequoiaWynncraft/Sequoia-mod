package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_THUMB;
import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_TRACK;

import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.rendering.UiCanvas;

final class ScrollPane {
    static final float MIN_THUMB = 20;

    private float offset;
    private float max;
    private enum Grip { NONE, THUMB, CONTENT }

    private Grip grip = Grip.NONE;
    private float dragStartY;
    private float dragStartOffset;

    record Bar(UiBounds track, float thumbY, float thumbHeight) {
        UiBounds thumb() {
            return new UiBounds(track.x(), thumbY, track.width(), thumbHeight);
        }
    }

    float offset() {
        return offset;
    }

    float max() {
        return max;
    }

    boolean canScroll() {
        return max > 0;
    }

    boolean dragging() {
        return grip != Grip.NONE;
    }

    void setMax(float max) {
        this.max = Math.max(0, max);
        move(offset);
    }

    void scrollBy(float amount) {
        move(offset + amount);
    }

    void scrollTo(float offset) {
        move(offset);
    }

    void reset() {
        move(0);
    }

    static Bar bar(UiBounds track, float offset, float max) {
        if (max <= 0 || track.height() <= 0) return null;
        float height = track.height();
        float thumb = Math.min(height, Math.max(MIN_THUMB, height * height / (height + max)));
        return new Bar(track, track.y() + (height - thumb) * offset / max, thumb);
    }

    Bar bar(UiBounds track) {
        return bar(track, offset, max);
    }

    void draw(UiCanvas canvas, UiBounds track) {
        Bar bar = bar(track);
        if (bar == null) return;
        UiKit.surface(canvas, track, color(CONTROL_TRACK));
        UiKit.surface(canvas, bar.thumb(), PixelArt.withAlpha(color(CONTROL_THUMB), 0.6f));
    }

    boolean startDrag(UiPointer pointer, UiBounds grab) {
        return hold(Grip.THUMB, pointer, grab);
    }

    boolean startContentDrag(UiPointer pointer, UiBounds view) {
        return hold(Grip.CONTENT, pointer, view);
    }

    private boolean hold(Grip held, UiPointer pointer, UiBounds area) {
        if (!canScroll() || !area.contains(pointer)) return false;
        grip = held;
        dragStartY = pointer.y();
        dragStartOffset = offset;
        return true;
    }

    boolean drag(UiPointer pointer, UiBounds track) {
        switch (grip) {
            case NONE -> {
                return false;
            }
            case CONTENT -> move(dragStartOffset - (pointer.y() - dragStartY));
            case THUMB -> {
                Bar bar = bar(track);
                float room = bar == null ? 0 : track.height() - bar.thumbHeight();
                if (room > 0) move(dragStartOffset + (pointer.y() - dragStartY) / room * max);
            }
        }
        return true;
    }

    boolean release() {
        boolean was = grip != Grip.NONE;
        grip = Grip.NONE;
        return was;
    }

    private void move(float value) {
        float to = Math.max(0, Math.min(max, value));
        if (to != offset) UiMotion.scrolled();
        offset = to;
    }
}
