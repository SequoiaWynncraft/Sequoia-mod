package com.seqwawa.seq.ui;

public final class SequoiaUiStyle {
    public static final float HEADER_HEIGHT = UiKit.CONTROL_HEIGHT + 2 * (UiFrame.MARGIN + UiKit.GAP);
    public static final float CONTENT_PADDING = 16;
    static final float HEADER_CONTROL_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float SEARCH_BAR_WIDTH = 140;

    private SequoiaUiStyle() {}

    static float searchWidth(float availableWidth) {
        return Math.max(0, Math.min(SEARCH_BAR_WIDTH, availableWidth));
    }
}
