package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.ui.WorldMapUi.*;
import com.seqwawa.seq.map.WorldMapSettings;
import com.seqwawa.seq.map.WorldMapSidebarPanel;
import com.seqwawa.seq.utils.rendering.UiCanvas;

final class MapSidebar {
    static final float BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;
    static final float INPUT_HEIGHT = UiKit.CONTROL_HEIGHT;
    static final float PANEL_HEADER_HEIGHT = 28;
    static final float PANEL_TOP = 76;
    static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    static final float SCROLL_STEP = 28;
    static final float GAP = 4;
    static final float COLUMN_WIDTH = (SIDEBAR_WIDTH - 2 * PADDING - GAP) / 2;
    static final float SECOND_COLUMN = PADDING + COLUMN_WIDTH + GAP;
    static final UiBounds CENTER_PLAYER = new UiBounds(PADDING, 46, COLUMN_WIDTH, BUTTON_HEIGHT);
    static final UiBounds FIT_MAP = new UiBounds(SECOND_COLUMN, 46, COLUMN_WIDTH, BUTTON_HEIGHT);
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
        UiKit.mapAction(canvas, bounds, label, bounds.contains(frame.mouseX(), frame.mouseY()), active, true);
    }

    static void panel(UiCanvas canvas, UiBounds panel) {
        UiFrame.map(canvas, panel, HEADER_HEIGHT - 2);
        UiKit.rule(canvas, panel.x() + PADDING, HEADER_HEIGHT - 2, panel.width() - 2 * PADDING);
    }

    void beginPanel(UiCanvas canvas, WorldMapFrame frame, String centerLabel) {
        panel(canvas, new UiBounds(0, 0, SIDEBAR_WIDTH, frame.height()));
        UiKit.mapAction(canvas, CENTER_PLAYER, centerLabel, CENTER_PLAYER.contains(frame.mouseX(), frame.mouseY()), false, true);
        UiKit.mapAction(canvas, FIT_MAP, "Fit map", FIT_MAP.contains(frame.mouseX(), frame.mouseY()), false, true);
        canvas.scissor(PADDING, PANEL_TOP, SIDEBAR_WIDTH - PADDING * 2, Math.max(0, frame.height() - PANEL_TOP - PADDING));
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
        if (hovered) UiKit.surface(canvas, header, color(BACKGROUND_CONTENT_FOCUSED));
        UiKit.icon(canvas, expanded ? UiKit.Icon.DOWN : UiKit.Icon.CURSOR, header.x() + 11, header.centerY(), 12,
                color(expanded ? MAP_TITLE : MAP_SUBTEXT));
        UiKit.label(canvas, UiKit.fit(label, PANEL_LABEL_WIDTH, 12, true),
                header.x() + 22, header.centerY(), 12, color(expanded ? MAP_TITLE : MAP_TEXT), UiCanvas.HorizontalAlign.LEFT, true);
        drawFittedText(canvas, header.right() - 8, header.centerY(), 10, summary, color(MAP_SUBTEXT),
                PANEL_SUMMARY_WIDTH, TextAlignment.RIGHT);
    }

    void renderScrollbar(UiCanvas canvas, float screenHeight) {
        float maxScroll = maxScroll(screenHeight);
        float trackX = SIDEBAR_WIDTH - PADDING + 1;
        float trackY = PANEL_TOP + 4;
        float trackHeight = screenHeight - UiFrame.cornerInset(canvas) - trackY;
        if (maxScroll <= 0 || trackHeight <= 0) return;
        float viewportHeight = screenHeight - PANEL_TOP - PADDING;
        float scrollableContentHeight = Math.max(viewportHeight, contentHeight - PANEL_TOP);
        float thumbHeight = Math.min(trackHeight, Math.max(24, trackHeight * viewportHeight / scrollableContentHeight));
        float thumbY = trackY + (trackHeight - thumbHeight) * (scroll / maxScroll);
        canvas.fillRect(trackX, trackY, 3, trackHeight, color(CONTROL_TRACK));
        canvas.fillRect(trackX, thumbY, 3, thumbHeight, color(CONTROL_THUMB));
    }

    static UiBounds searchBounds(float y) {
        return new UiBounds(PADDING, y, SIDEBAR_WIDTH - PADDING * 2, INPUT_HEIGHT);
    }

    static void searchInput(UiCanvas canvas, float y, boolean dropdownOpen,
            boolean inputFocused, String search, String unfocusedValue, WorldMapFrame frame) {
        searchInput(canvas, searchBounds(y), dropdownOpen, inputFocused, search, unfocusedValue, frame);
    }

    static void searchInput(UiCanvas canvas, UiBounds field, boolean dropdownOpen,
            boolean inputFocused, String search, String unfocusedValue, WorldMapFrame frame) {
        String value = inputFocused ? search : unfocusedValue;
        String displayValue = value == null ? "" : value;
        if (inputFocused) displayValue = UiKit.tail(displayValue, field.width() - 30, DropdownMenu.FONT_SIZE);
        else if (displayValue.isBlank()) displayValue = "Search…";
        DropdownMenu.trigger(canvas, field.x(), field.y(), field.width(), field.height(), displayValue,
                dropdownOpen, true, frame.mouseX(), frame.mouseY());
        if (inputFocused) {
            float cursorX = field.x() + 8 + textWidth(displayValue, DropdownMenu.FONT_SIZE);
            canvas.fillRect(cursorX, field.y() + 5, 1, INPUT_HEIGHT - 10, color(ACCENT_PRIMARY));
        }
    }
}
