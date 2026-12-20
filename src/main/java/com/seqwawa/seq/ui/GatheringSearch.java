package com.seqwawa.seq.ui;

import static com.seqwawa.seq.ui.WorldMapUi.PADDING;
import static com.seqwawa.seq.ui.WorldMapUi.SIDEBAR_WIDTH;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.ui.DropdownMenu.Popup;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

final class GatheringSearch {
    enum Field { RESOURCE, TERRITORY }
    static final String ALL = "All resources";

    final Field field;
    private List<String> options = List.of();
    private List<String> matches = List.of();
    private String query = "";
    private int first;
    private int cursor = -1;

    GatheringSearch(Field field, List<String> options) {
        this.field = field;
        setOptions(options);
    }

    void setOptions(List<String> values) {
        if (values.equals(options)) return;
        options = values;
        filter();
    }

    String query() { return query; }

    private void filter() {
        first = 0;
        cursor = -1;
        String needle = query.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            matches = options;
            return;
        }
        var prefix = new ArrayList<String>();
        var rest = new ArrayList<String>();
        for (String value : options) {
            String name = value.toLowerCase(Locale.ROOT);
            if (value.equals(ALL) && (needle.length() < 3 || !name.startsWith(needle))) continue;
            if (name.equals(needle)) prefix.addFirst(value);
            else if (name.startsWith(needle)) prefix.add(value);
            else if (name.contains(needle)) rest.add(value);
        }
        prefix.addAll(rest);
        matches = prefix;
    }

    void type(String text) {
        if (text == null || text.isEmpty()) return;
        query += text;
        filter();
    }

    void edit(int key, int rows) {
        switch (key) {
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                if (matches.isEmpty() || rows < 1) return;
                int next = cursor < 0 ? first : cursor + (key == InputConstants.KEY_UP ? -1 : 1);
                cursor = Math.clamp(next, 0, matches.size() - 1);
                first = Math.clamp(first, cursor - rows + 1, cursor);
            }
            case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> {
                if (query.isEmpty()) return;
                query = key == InputConstants.KEY_DELETE ? "" : query.substring(0, query.offsetByCodePoints(query.length(), -1));
                filter();
            }
        }
    }

    String current() {
        return matches.isEmpty() ? null : matches.get(cursor < 0 ? first : cursor);
    }

    Popup popup(float inputY, float height) {
        var popup = DropdownMenu.fit(PADDING, inputY, SIDEBAR_WIDTH - 2 * PADDING, MapSidebar.INPUT_HEIGHT,
                Math.max(1, matches.size()), MapSidebar.PANEL_TOP, height - PADDING);
        int rows = Math.max(1, popup.rows());
        first = DropdownMenu.clampScroll(first, matches.size(), rows);
        if (cursor >= 0) first = Math.clamp(first, cursor - rows + 1, cursor);
        return popup;
    }

    boolean contains(Popup popup, float x, float mouseY) {
        return popup.optionAt(x, mouseY, first) >= 0;
    }

    void scroll(Popup popup, double delta) {
        first = DropdownMenu.clampScroll(first + (delta > 0 ? -1 : 1), matches.size(), popup.rows());
        cursor = -1;
    }

    String at(Popup popup, float x, float mouseY) {
        return matches.isEmpty() ? null : matches.get(popup.optionAt(x, mouseY, first));
    }

    void render(UiCanvas canvas, Popup popup, WorldMapFrame frame, Predicate<String> selected) {
        if (popup.rows() == 0) return;
        DropdownMenu.list(canvas, popup.x(), popup.y(), popup.width(), DropdownMenu.ROW_HEIGHT, matches,
                i -> selected.test(matches.get(i)), first, popup.rows(), frame.mouseX(), frame.mouseY(), cursor);
    }
}
