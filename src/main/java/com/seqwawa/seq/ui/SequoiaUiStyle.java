package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import java.awt.Color;
import com.seqwawa.seq.utils.rendering.UiCanvas;

public final class SequoiaUiStyle {
    public static final float HEADER_HEIGHT = 30;
    public static final float CONTENT_PADDING = 8;
    static final float HEADER_CONTROL_HEIGHT = DropdownMenu.CONTROL_HEIGHT;
    private static final float SEARCH_BAR_WIDTH = 140;

    private SequoiaUiStyle() {}

    static void drawMenu(UiCanvas canvas, float bottom) {
        float center = SequoiaSidebarNavigation.WIDTH / 2;
        UiKit.frame(canvas, new UiBounds(5, 5, center * 2 - 10, bottom), color(BACKGROUND_SIDEBAR), color(ACCENT_SECONDARY));
        UiKit.title(canvas, "Sequoia", center, 23, 17, UiCanvas.HorizontalAlign.CENTER);
        canvas.fillRect(20, 37, center - 26, 1, color(ACCENT_SECONDARY));
        canvas.fillRect(center + 6, 37, center - 26, 1, color(ACCENT_SECONDARY));
        canvas.fillRect(center - 1, 35, 2, 5, color(ACCENT_PRIMARY));
        canvas.fillRect(center - 3, 37, 6, 1, color(ACCENT_PRIMARY));
    }

    static void menuItem(UiCanvas canvas, UiBounds button, String label, boolean selected, boolean hovered) {
        if (selected || hovered) UiKit.surface(canvas, button, sidebarButtonColor(selected, hovered));
        float size = Math.min(11.5f, button.height() - 2);
        if (selected) {
            UiKit.icon(canvas, UiKit.Icon.CURSOR, button.x() + 8, button.centerY(), Math.min(12, size), color(ACCENT_PRIMARY));
        }
        UiKit.label(canvas, label, button.centerX(), button.centerY(), size,
                color(selected ? ACCENT_PRIMARY_HOVER : hovered ? TEXT_PRIMARY : TEXT_SECONDARY),
                UiCanvas.HorizontalAlign.CENTER, selected);
    }

    static void drawSidebarTitle(
            UiCanvas canvas, String font, float sidebarWidth, String title, float fontSize, Color textColor) {
        canvas.drawText(title, sidebarWidth / 2, 22, new UiCanvas.TextStyle(
                font, fontSize, textColor, UiCanvas.HorizontalAlign.CENTER, UiCanvas.VerticalAlign.MIDDLE));
    }

    static void drawPanelFrame(UiCanvas canvas, float headerHeight) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        canvas.fillRect(0, 0, width, height, color(BACKGROUND_OVERLAY));
        canvas.fillRect(0, 0, width, height, color(BACKGROUND_BODY));
        Color header = color(BACKGROUND_HEADER);
        canvas.fillVerticalGradient(0, 0, width, headerHeight + CONTENT_PADDING, header,
                new Color(header.getRed(), header.getGreen(), header.getBlue(), 0));
    }

    static float searchWidth(float availableWidth) {
        return Math.max(0, Math.min(SEARCH_BAR_WIDTH, availableWidth));
    }

    static Color sidebarButtonColor(boolean active, boolean hovered) {
        return color(active ? ACCENT_PRIMARY_DARK : hovered ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT);
    }
}
