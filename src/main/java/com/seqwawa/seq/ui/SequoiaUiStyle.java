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

    static void drawSidebarTitle(UiCanvas canvas) {
        float center = SequoiaSidebarNavigation.WIDTH / 2;
        UiKit.caption(canvas, "Sequoia", center, 22, 16, color(TEXT_PRIMARY), UiCanvas.HorizontalAlign.CENTER);
        canvas.fillRect(10, 41, center * 2 - 20, 1, color(ACCENT_DIVIDER));
    }

    static void drawSidebarTitle(
            UiCanvas canvas, String font, float sidebarWidth, String title, float fontSize, Color textColor) {
        canvas.drawText(title, sidebarWidth / 2, 22, new UiCanvas.TextStyle(
                font, fontSize, textColor, UiCanvas.HorizontalAlign.CENTER, UiCanvas.VerticalAlign.MIDDLE));
    }

    static void drawPanelFrame(UiCanvas canvas, float headerHeight) {
        float x = SequoiaSidebarNavigation.WIDTH;
        float width = Math.max(0, canvas.metrics().width() - x);
        canvas.fillRect(0, 0, canvas.metrics().width(), canvas.metrics().height(), color(BACKGROUND_OVERLAY));
        canvas.fillRect(x, headerHeight, width, Math.max(0, canvas.metrics().height() - headerHeight), color(BACKGROUND_BODY));
        canvas.fillRect(x, 0, width, headerHeight, color(BACKGROUND_HEADER));
    }

    static float searchWidth(float availableWidth) {
        return Math.max(0, Math.min(SEARCH_BAR_WIDTH, availableWidth));
    }

    static Color sidebarButtonColor(boolean active, boolean hovered) {
        return color(active ? ACCENT_PRIMARY_DARK : hovered ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT);
    }
}
