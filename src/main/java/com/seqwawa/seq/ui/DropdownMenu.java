package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;
import java.util.List;
import java.util.function.IntPredicate;

public final class DropdownMenu {
    public static final float CONTROL_HEIGHT = UiKit.CONTROL_HEIGHT;
    public static final float ROW_HEIGHT = 22;
    public static final float FONT_SIZE = UiKit.CONTROL_TEXT;
    private DropdownMenu() {}

    public static void trigger(UiCanvas canvas, float x, float y, float width, float height,
            String label, boolean open, boolean enabled, float mouseX, float mouseY) {
        var bounds = new UiBounds(x, y, width, height);
        UiKit.field(canvas, bounds, open, enabled && bounds.contains(mouseX, mouseY));
        label(canvas, x + 8, y + height / 2, Math.max(0, width - 28), label,
                color(enabled ? TEXT_PRIMARY : TEXT_DISABLED));
        chevron(canvas, x + width - 10, y + height / 2, open, enabled);
    }

    public static void chevron(UiCanvas canvas, float x, float y, boolean open, boolean enabled) {
        UiKit.icon(canvas, open ? UiKit.Icon.UP : UiKit.Icon.DOWN, x, y, 12, color(enabled ? TEXT_SECONDARY : TEXT_DISABLED));
    }

    public static void unfold(UiCanvas canvas, UiBounds rows, Runnable draw) {
        float open = UiMotion.appear(List.of("dropdown", rows.x(), rows.y()), 150);
        UiBounds shown = new UiBounds(rows.x(), rows.y(), rows.width(), canvas.metrics().snap(rows.height() * open));
        canvas.save();
        UiKit.panel(canvas, shown.inset(-3, -3), new Color(color(BACKGROUND_POPUP).getRGB()), color(ACCENT_SECONDARY));
        if (open < 1) canvas.scissor(shown.x(), shown.y(), shown.width(), shown.height());
        draw.run();
        canvas.restore();
    }

    public static void row(UiCanvas canvas, float x, float y, float width, float height,
            String label, boolean selected, boolean hovered) {
        row(canvas, x, y, width, height, label, null, selected, hovered, true);
    }

    public static void row(UiCanvas canvas, float x, float y, float width, float height,
            String label, String detail, boolean selected, boolean hovered, boolean enabled) {
        canvas.fillRect(x, y, width, height, new Color(color(BACKGROUND_POPUP).getRGB()));
        if (selected || enabled && hovered) {
            canvas.fillRect(x, y, width, height, color(selected ? ACCENT_PRIMARY_DARK : CONTROL_INPUT_HOVER));
        }
        float detailWidth = detail == null ? 0 : Math.min(120, width * .42f);
        label(canvas, x + 8, y + height / 2, Math.max(0, width - 16 - detailWidth), label,
                color(enabled ? TEXT_PRIMARY : TEXT_DISABLED));
        if (detail != null) label(canvas, x + width - detailWidth, y + height / 2,
                Math.max(0, detailWidth - 8), detail, color(TEXT_MUTED));
    }

    public static void list(UiCanvas canvas, float x, float y, float width, float rowHeight,
            List<String> labels, IntPredicate selected, int scroll, int visibleRows, float mouseX, float mouseY) {
        list(canvas, x, y, width, rowHeight, labels, selected, scroll, visibleRows, mouseX, mouseY, -1);
    }

    public static void list(UiCanvas canvas, float x, float y, float width, float rowHeight,
            List<String> labels, IntPredicate selected, int scroll, int visibleRows, float mouseX, float mouseY,
            int focusedIndex) {
        int count = Math.min(visibleRows, labels.size());
        unfold(canvas, new UiBounds(x, y, width, Math.max(1, count) * rowHeight), () -> rows(canvas, x, y, width,
                rowHeight, labels, selected, clampScroll(scroll, labels.size(), count), count, mouseX, mouseY, focusedIndex));
    }

    private static void rows(UiCanvas canvas, float x, float y, float width, float rowHeight, List<String> labels,
            IntPredicate selected, int scroll, int count, float mouseX, float mouseY, int focusedIndex) {
        if (count == 0) {
            label(canvas, x + 8, y + rowHeight / 2, Math.max(0, width - 16), "No matches", color(TEXT_MUTED));
            return;
        }
        boolean scrolling = labels.size() > count;
        for (int i = 0; i < count; i++) {
            row(canvas, x, y + i * rowHeight, width, rowHeight, labels.get(scroll + i), selected.test(scroll + i),
                    scroll + i == focusedIndex || contains(mouseX, mouseY, x, y + i * rowHeight, width, rowHeight));
        }
        if (scrolling) {
            float height = count * rowHeight;
            float thumbHeight = Math.max(8, height * count / labels.size());
            float thumbY = y + (height - thumbHeight) * scroll / (labels.size() - count);
            canvas.fillRect(x + width - 3, y, 3, height, color(CONTROL_TRACK));
            canvas.fillRect(x + width - 3, thumbY, 3, thumbHeight, PixelArt.withAlpha(color(CONTROL_THUMB), 0.6f));
        }
    }

    public static void label(UiCanvas canvas, float x, float centerY, float width, String value, Color tint) {
        label(canvas, x, centerY, width, value, tint, FONT_SIZE);
    }

    public static void label(UiCanvas canvas, float x, float centerY, float width, String value, Color tint, float fontSize) {
        String text = UiKit.fit(value == null ? "" : value, width, fontSize, false);
        UiKit.label(canvas, text, x, centerY, fontSize, tint, UiCanvas.HorizontalAlign.LEFT, false);
    }

    public static int optionAt(float mouseX, float mouseY, float x, float y, float width,
            float rowHeight, int visibleRows, int scroll) {
        if (!contains(mouseX, mouseY, x, y, width, rowHeight * visibleRows)) return -1;
        return scroll + (int) ((mouseY - y) / rowHeight);
    }

    public static boolean contains(float mouseX, float mouseY, float x, float y, float width, float height) {
        return width > 0 && height > 0 && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public static int clampScroll(int scroll, int count, int visibleRows) {
        return Math.max(0, Math.min(scroll, Math.max(0, count - visibleRows)));
    }

    public static Popup fit(float x, float y, float width, float height, int count, float top, float bottom) {
        float below = Math.max(0, bottom - y - height);
        float above = Math.max(0, y - top);
        boolean upward = below < Math.min(count, 8) * ROW_HEIGHT && above > below;
        int rows = Math.min(Math.min(count, 8), (int) ((upward ? above : below) / ROW_HEIGHT));
        return new Popup(x, upward ? y - rows * ROW_HEIGHT : y + height, width, Math.max(0, rows));
    }

    public record Popup(float x, float y, float width, int rows) {
        public int optionAt(float mouseX, float mouseY, int scroll) {
            return DropdownMenu.optionAt(mouseX, mouseY, x, y, width, ROW_HEIGHT, rows, scroll);
        }
    }
}
