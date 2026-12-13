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

    static void drawPanelFrame(UiCanvas canvas, float headerHeight) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        canvas.fillRect(0, 0, width, height, color(BACKGROUND_OVERLAY));
        UiKit.panel(canvas, new UiBounds(0, 0, width, height), color(BACKGROUND_BODY), color(ACCENT_SECONDARY), 2);
        Color header = color(BACKGROUND_HEADER);
        canvas.fillVerticalGradient(MenuSidebar.WIDTH, 3, width - MenuSidebar.WIDTH - 3, headerHeight + CONTENT_PADDING, header,
                new Color(header.getRed(), header.getGreen(), header.getBlue(), 0));
    }

    static float searchWidth(float availableWidth) {
        return Math.max(0, Math.min(SEARCH_BAR_WIDTH, availableWidth));
    }

    static Color sidebarButtonColor(boolean active, boolean hovered) {
        return color(active ? ACCENT_PRIMARY_DARK : hovered ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT);
    }
}
