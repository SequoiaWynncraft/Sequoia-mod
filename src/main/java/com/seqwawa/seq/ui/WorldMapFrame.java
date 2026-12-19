package com.seqwawa.seq.ui;

import com.seqwawa.seq.map.MapViewport;

record WorldMapFrame(float width, float height, float mouseX, float mouseY, MapViewport viewport, boolean dragging,
                     boolean hasInsights) {
    WorldMapFrame(float width, float height, float mouseX, float mouseY, MapViewport viewport, boolean dragging) {
        this(width, height, mouseX, mouseY, viewport, dragging, false);
    }

    UiBounds tooltipBounds(float preferredWidth, float topInset) {
        float left = viewport.screenX() + 8;
        float right = viewport.screenX() + viewport.screenWidth() - 8;
        float tooltipHeight = 42;
        float lastY = viewport.screenY() + viewport.screenHeight() - 8 - tooltipHeight;
        if (lastY < viewport.screenY() + 8) return new UiBounds(left, viewport.screenY(), 0, 0);

        float top = Math.min(viewport.screenY() + topInset, lastY);
        float y = Math.max(top, mouseY + 12);
        if (y > lastY) y = Math.max(top, mouseY - 12 - tooltipHeight);
        if (mouseY >= y && mouseY <= y + tooltipHeight) {
            if (mouseX < (left + right) / 2) left = mouseX + 12;
            else right = mouseX - 12;
        }
        float w = Math.min(preferredWidth, Math.max(0, right - left));
        float x = Math.max(left, Math.min(mouseX + 12, right - w));
        return new UiBounds(x, y, w, tooltipHeight);
    }
}
