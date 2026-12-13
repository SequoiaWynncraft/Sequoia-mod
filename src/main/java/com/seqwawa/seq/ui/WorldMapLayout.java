package com.seqwawa.seq.ui;

import static com.seqwawa.seq.ui.WorldMapUi.PADDING;
import static com.seqwawa.seq.ui.WorldMapUi.SIDEBAR_WIDTH;

import com.seqwawa.seq.map.MapDisplayMode;

record WorldMapLayout(UiBounds map, UiBounds insights, UiBounds toggle, UiBounds close, boolean compact) {
    static final float INSIGHTS_WIDTH = 250;
    private static final float MIN_MAP_WIDTH = 250;
    static final UiBounds MODE = new UiBounds(SequoiaUiStyle.CONTENT_PADDING, (MapSidebar.HEADER_HEIGHT - UiKit.CONTROL_HEIGHT) / 2, 112, UiKit.CONTROL_HEIGHT);

    static WorldMapLayout fit(float width, float height, boolean wideInsights, boolean compactInsights) {
        boolean compact = width < SIDEBAR_WIDTH + INSIGHTS_WIDTH + MIN_MAP_WIDTH;
        boolean open = compact ? compactInsights : wideInsights;
        float left = compact && open ? INSIGHTS_WIDTH : SIDEBAR_WIDTH;
        float right = open && !compact ? width - INSIGHTS_WIDTH : width;
        var map = new UiBounds(left, 0, Math.max(1, right - left), height);
        var insights = new UiBounds(compact && open ? 0 : right, 0, open ? INSIGHTS_WIDTH : 0, height);
        var toggle = new UiBounds((open && !compact ? width : left) - SequoiaUiStyle.CONTENT_PADDING - 80, MODE.y(), 80, MODE.height());
        var close = new UiBounds(right - PADDING - MODE.height(), MODE.y(), MODE.height(), MODE.height());
        return new WorldMapLayout(map, insights, toggle, close, compact);
    }

    boolean showFilters() { return !compact || !showInsights(); }
    boolean showInsights() { return insights.width() > 0; }

    String toggleLabel() {
        return !showInsights() ? "Insights" : compact ? "Filters" : "Hide";
    }

    static boolean overMode(float x, float y, boolean open) {
        return MODE.contains(x, y) || open && optionAt(x, y) >= 0;
    }

    static int optionAt(float x, float y) {
        return DropdownMenu.optionAt(x, y, MODE.x(), MODE.bottom(), MODE.width(),
                MODE.height(), MapDisplayMode.values().length, 0);
    }
}
