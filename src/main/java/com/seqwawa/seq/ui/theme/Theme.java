package com.seqwawa.seq.ui.theme;

import java.awt.Color;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

public final class Theme {
    private final String name;
    private final Map<UiColor, Color> colors;
    private final RowInk body, highlightedBody, sidebar, highlightedSidebar;

    public Theme(String name, Map<UiColor, Color> colors) {
        this.name = Objects.requireNonNull(name, "name");
        EnumMap<UiColor, Color> resolved = new EnumMap<>(UiColor.class);
        for (UiColor token : UiColor.values()) {
            resolved.put(token, colors.getOrDefault(token, token.fallback()));
        }
        this.colors = Map.copyOf(resolved);
        body = new RowInk(this.colors, UiColor.BACKGROUND_BODY, false);
        highlightedBody = new RowInk(this.colors, UiColor.BACKGROUND_BODY, true);
        sidebar = new RowInk(this.colors, UiColor.BACKGROUND_SIDEBAR, false);
        highlightedSidebar = new RowInk(this.colors, UiColor.BACKGROUND_SIDEBAR, true);
    }

    public RowInk rowInk(UiColor layer, boolean highlighted) {
        return switch (layer) {
            case BACKGROUND_BODY -> highlighted ? highlightedBody : body;
            case BACKGROUND_SIDEBAR -> highlighted ? highlightedSidebar : sidebar;
            default -> throw new IllegalArgumentException(layer.key());
        };
    }

    public String name() {
        return name;
    }

    public Color color(UiColor token) {
        return colors.get(Objects.requireNonNull(token, "token"));
    }

    public Map<UiColor, Color> colors() {
        return colors;
    }

    public static Theme defaults() {
        return new Theme("default", Map.of());
    }
}
