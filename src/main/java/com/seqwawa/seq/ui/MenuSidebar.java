package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.managers.AssetManager;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;

record MenuSidebar(float height, int rows, float start, float step, UiBounds profile, UiBounds leaderboard) {
    static final float WIDTH = 140;
    private static final float INSET = 9;

    static MenuSidebar fit(float height, int rows, boolean player, boolean scores) {
        float floor = Math.max(32, height - 5);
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
        return new UiBounds(INSET, y, WIDTH - 2 * INSET, height);
    }

    UiBounds row(int index) {
        return band(start + index * step, step - 1);
    }

    int rowAt(UiPointer pointer) {
        int i = (int) ((pointer.y() - start) / step);
        return i >= 0 && i < rows && row(i).contains(pointer) ? i : -1;
    }

    void draw(UiCanvas canvas) {
        Color base = color(BACKGROUND_SIDEBAR);
        canvas.fillRect(3, 3, WIDTH - 4, height - 6, base);
        canopy(canvas, new UiBounds(3, 3, WIDTH - 4, start + step), base);
        UiKit.trim(canvas, new UiBounds(0, 0, canvas.metrics().width(), height));
        canvas.fillRect(WIDTH - 1, 3, 1, height - 6, color(ACCENT_SECONDARY));
        canvas.fillRect(WIDTH - 3, 1, 5, 3, color(ACCENT_PRIMARY));
        canvas.fillRect(WIDTH - 3, height - 4, 5, 3, color(ACCENT_PRIMARY));
        float titleY = start - Math.min(21, start * .36f);
        UiKit.title(canvas, "Sequoia", WIDTH / 2, titleY, 17, UiCanvas.HorizontalAlign.CENTER);
    }

    static void canopy(UiCanvas canvas, UiBounds area, Color base) {
        var image = AssetManager.get("autumn");
        var tint = color(BACKGROUND_CANOPY);
        if (image == null || tint.getAlpha() == 255) return;
        float h = Math.max(area.width() * image.height() / image.width(), area.height() * 1.85f);
        float w = h * image.width() / image.height();
        canvas.save();
        canvas.scissor(area.x(), area.y(), area.width(), area.height());
        canvas.drawImage(image, area.centerX() - w / 2, area.y(), w, h, 1);
        canvas.fillVerticalGradient(area.x(), area.y(), area.width(), area.height(), tint,
                new Color(base.getRGB()));
        canvas.restore();
    }

    void item(UiCanvas canvas, int index, String label, boolean selected, UiPointer pointer) {
        var box = row(index);
        boolean hovered = box.contains(pointer);
        if (selected || hovered) {
            var fill = SequoiaUiStyle.sidebarButtonColor(selected, hovered);
            canvas.fillHorizontalGradient(box.x(), box.y(), box.width(), box.height(), fill,
                    new Color(fill.getRGB() & 0x00ffffff, true));
        }
        float size = Math.clamp(box.height() - 1, 8, 11.5f);
        Color ink = selected ? UiKit.legible(color(ACCENT_PRIMARY), color(ACCENT_PRIMARY_DARK))
                : color(hovered ? TEXT_PRIMARY : TEXT_SECONDARY);
        if (selected) UiKit.icon(canvas, UiKit.Icon.CURSOR, box.x() + 8, box.centerY(), 10, ink);
        UiKit.label(canvas, label, box.x() + 18, box.centerY(), size, ink, UiCanvas.HorizontalAlign.LEFT, false);
    }
}
