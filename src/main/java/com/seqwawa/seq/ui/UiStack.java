package com.seqwawa.seq.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

final class UiStack<T> {
    record Row<T>(T item, UiBounds bounds) {}

    private final List<T> items;
    private final float gap;
    private final float[] tops;

    UiStack(List<T> items, ToDoubleFunction<T> height, float padding, float gap) {
        this.items = List.copyOf(items);
        this.gap = gap;
        tops = new float[items.size() + 1];
        tops[0] = padding;
        for (int i = 0; i < items.size(); i++) {
            tops[i + 1] = tops[i] + ((float) height.applyAsDouble(items.get(i)) + gap);
        }
    }

    List<Row<T>> visible(ScrollPane scroll, UiBounds view, float overhang) {
        scroll.setMax(tops[items.size()] - view.height());
        if (view.height() <= 0 || view.width() <= 0) return List.of();

        float offset = scroll.offset();
        float bottom = offset + view.height() + overhang;
        int start = Arrays.binarySearch(tops, offset);
        if (start < 0) start = Math.max(0, -start - 2);

        List<Row<T>> rows = new ArrayList<>();
        for (int i = start; i < items.size() && tops[i] < bottom; i++) {
            float end = tops[i + 1] - gap;
            if (end <= offset) continue;
            UiBounds bounds = new UiBounds(view.x(), view.y() + tops[i] - offset, view.width(), end - tops[i]);
            rows.add(new Row<>(items.get(i), bounds));
        }
        return rows;
    }
}
