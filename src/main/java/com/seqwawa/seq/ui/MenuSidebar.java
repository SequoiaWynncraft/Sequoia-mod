package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;

record MenuSidebar(float height, int rows, float start, float step, UiBounds profile, UiBounds leaderboard) {
    static final float WIDTH = 140;
    private static final float INSET = 11;

    static MenuSidebar fit(float height, int rows, boolean player, boolean scores) {
        float floor = Math.max(32, height - 2 * UiFrame.MARGIN);
        float spare = floor - 32 - rows * 12;
        float board = scores && spare >= PrincessLeaderboardPanel.MIN_HEIGHT
                ? Math.min(PrincessLeaderboardPanel.HEIGHT, spare) : 0;
        float foot = player && spare - board >= 56 ? 56 : 0;
        float bottom = floor - foot - board;
        float header = Math.clamp(height * .24f, 32, 132);
        float step = Math.clamp((bottom - header) / rows, Math.min(12, (bottom - 26) / rows), 28);
        float start = Math.min(header, bottom - rows * step);
        return new MenuSidebar(height, rows, start, step, band(floor - foot, foot), band(bottom, board));
    }

    private static UiBounds band(float y, float height) {
        return new UiBounds(INSET + UiFrame.MARGIN, y, WIDTH - 2 * INSET - UiFrame.MARGIN, height);
    }

    UiBounds row(int index) {
        return band(start + index * step, step - 1);
    }

    int rowAt(UiPointer pointer) {
        int i = (int) ((pointer.y() - start) / step);
        return i >= 0 && i < rows && row(i).contains(pointer) ? i : -1;
    }

    void draw(UiCanvas canvas, float headerHeight, boolean preview) {
        UiFrame.menu(canvas, headerHeight, start + step - UiFrame.MARGIN, preview);
        float titleY = start - Math.min(21, start * .36f);
        UiKit.title(canvas, "Sequoia", (WIDTH + UiFrame.MARGIN) / 2, titleY, 17, UiCanvas.HorizontalAlign.CENTER);
    }

    void item(UiCanvas canvas, int index, String label, boolean selected, UiPointer pointer) {
        var box = row(index);
        boolean hovered = box.contains(pointer);
        float size = Math.clamp(box.height() - 1, 8, 11.5f);
        Color ink = selected ? UiKit.legible(color(ACCENT_SECONDARY), color(BACKGROUND_SIDEBAR))
                : color(hovered ? ACCENT_PRIMARY_HOVER : TEXT_SECONDARY);
        if (hovered && !selected) UiKit.surface(canvas, box, color(BACKGROUND_CONTENT));
        if (selected) UiKit.icon(canvas, UiKit.Icon.CURSOR, box.x() + 8, box.centerY(), 10, ink);
        UiKit.label(canvas, UiKit.fit(label, box.width() - 20, size, selected), box.x() + 18, box.centerY(),
                size, ink, UiCanvas.HorizontalAlign.LEFT, selected);
    }
}
