package com.seqwawa.seq.utils.rendering;

public record UiTextMetrics(float minX, float minY, float maxX, float maxY) {
    public float width() {
        return maxX - minX;
    }

    public float height() {
        return maxY - minY;
    }
}
