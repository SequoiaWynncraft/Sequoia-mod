package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.ui.WorldMapUi.*;
import com.seqwawa.seq.map.WorldMapSettings;
import com.seqwawa.seq.map.WorldMapSidebarPanel;
import com.seqwawa.seq.utils.rendering.UiCanvas;

final class MapSidebar {
    static final float BUTTON_HEIGHT = 24;
    static final float INPUT_HEIGHT = 24;
    static final float PANEL_HEADER_HEIGHT = 28;
    static final float PANEL_TOP = 76;
    static final float HEADER_HEIGHT = 44;
    static final float SCROLL_STEP = 28;
    static final UiBounds CENTER_PLAYER = new UiBounds(PADDING, 46, SIDEBAR_WIDTH - 2 * PADDING, BUTTON_HEIGHT);
    private static final float PANEL_LABEL_WIDTH = 116;
    private static final float PANEL_SUMMARY_WIDTH = 50;
    private float scroll;
    private float contentHeight;

    float scroll() { return scroll; }
    float y(float contentY) { return contentY - scroll; }
    void reset() { scroll = 0; }
    void contentHeight(float height, float screenHeight) { contentHeight = height; clamp(screenHeight); }
    void scroll(double delta, float screenHeight) { scroll -= (float) delta * SCROLL_STEP; clamp(screenHeight); }
    private void clamp(float height) { scroll = Math.max(0, Math.min(scroll, maxScroll(height))); }
    private float maxScroll(float height) { return Math.max(0, contentHeight - height); }

    static void button(UiCanvas canvas, float x, float y, float w, float h, String label,
            boolean active, WorldMapFrame frame) {
        UiBounds bounds = new UiBounds(x, y, w, h);
        UiKit.action(canvas, bounds, label, bounds.contains(frame.mouseX(), frame.mouseY()),
                active ? UiKit.Tone.PRIMARY : UiKit.Tone.SECONDARY, 12);
    }
    static void header(UiCanvas canvas, float x, float width) {
        UiBounds header = new UiBounds(x, 0, width, HEADER_HEIGHT);
        header.fill(canvas, color(MAP_HEADER));
        MenuSidebar.canopy(canvas, header, color(MAP_HEADER));
        canvas.fillRect(x, HEADER_HEIGHT - 1, width, 1, color(MAP_BORDER));
    }

    void renderBase(UiCanvas canvas, WorldMapFrame frame, String centerLabel) {
        canvas.fillRect(0, 0, SIDEBAR_WIDTH, frame.height(), color(MAP_SIDEBAR));
        header(canvas, 0, SIDEBAR_WIDTH);
        UiKit.action(canvas, CENTER_PLAYER, centerLabel, CENTER_PLAYER.contains(frame.mouseX(), frame.mouseY()),
                UiKit.Tone.SECONDARY, 12);
    }

    void panelHeader(
            UiCanvas canvas,
            float y,
            String label,
            String summary,
            WorldMapSidebarPanel panel, WorldMapFrame frame, WorldMapSettings settings) {
        boolean expanded = settings.sidebarPanelExpanded(panel);
        UiBounds header = new UiBounds(PADDING, y, SIDEBAR_WIDTH - PADDING * 2, PANEL_HEADER_HEIGHT);
        boolean hovered = header.contains(frame.mouseX(), frame.mouseY());
        UiKit.surface(canvas, header, color(hovered ? MAP_CONTROL_HOVER
                : expanded ? ACCENT_PRIMARY_DARK : MAP_CONTROL_INACTIVE));
        UiKit.icon(canvas, expanded ? UiKit.Icon.DOWN : UiKit.Icon.RIGHT, header.x() + 11, header.centerY(), 12,
                color(expanded ? ACCENT_PRIMARY : MAP_SUBTEXT));
        UiKit.label(canvas, UiKit.fit(label, PANEL_LABEL_WIDTH, 12, true),
                header.x() + 22, header.centerY(), 12, color(MAP_TEXT), UiCanvas.HorizontalAlign.LEFT, true);
        drawFittedText(canvas, header.right() - 8, header.centerY(), 10, summary, color(MAP_SUBTEXT),
                PANEL_SUMMARY_WIDTH, TextAlignment.RIGHT);
    }

    void renderScrollbar(UiCanvas canvas, float screenHeight) {
        float viewportHeight = Math.max(0, screenHeight - PANEL_TOP);
        float maxScroll = maxScroll(screenHeight);
        if (maxScroll <= 0 || viewportHeight <= 0) {
            return;
        }
        float trackX = SIDEBAR_WIDTH - 5;
        float trackY = PANEL_TOP + 4;
        float trackHeight = viewportHeight - 8;
        float scrollableContentHeight = Math.max(viewportHeight, contentHeight - PANEL_TOP);
        float thumbHeight = Math.max(24, trackHeight * (viewportHeight / scrollableContentHeight));
        float thumbY = trackY + (trackHeight - thumbHeight) * (scroll / maxScroll);
        canvas.fillRect(trackX, trackY, 3, trackHeight, color(CONTROL_TRACK));
        canvas.fillRect(trackX, thumbY, 3, thumbHeight, color(CONTROL_THUMB));
    }

    static UiBounds searchBounds(float y) {
        return new UiBounds(PADDING, y, SIDEBAR_WIDTH - PADDING * 2, INPUT_HEIGHT);
    }

    static void searchInput(UiCanvas canvas, float y, boolean dropdownOpen,
            boolean inputFocused, String search, String unfocusedValue, WorldMapFrame frame) {
        var field = searchBounds(y);
        String value = inputFocused ? search : unfocusedValue;
        String displayValue = value == null ? "" : value;
        if (!inputFocused && displayValue.isBlank()) displayValue = "Search…";
        DropdownMenu.trigger(canvas, field.x(), field.y(), field.width(), field.height(), displayValue,
                dropdownOpen, true, frame.mouseX(), frame.mouseY());
        if (inputFocused) {
            float cursorX = PADDING + 8 + Math.min(textWidth(search, DropdownMenu.FONT_SIZE), Math.max(0, field.width() - 30));
            canvas.fillRect(cursorX, y + 5, 1, INPUT_HEIGHT - 10, color(ACCENT_PRIMARY));
        }
    }
}
