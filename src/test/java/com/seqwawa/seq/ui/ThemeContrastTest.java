package com.seqwawa.seq.ui;

import static com.seqwawa.seq.ui.theme.UiColor.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.managers.ThemeManager;
import com.seqwawa.seq.ui.theme.Theme;
import com.seqwawa.seq.ui.theme.UiColor;
import com.seqwawa.seq.utils.ThemeReader;
import java.awt.Color;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ThemeContrastTest {
    @Test
    void defaultMenusOverBrightAndDarkTerrain() throws IOException {
        try (var input = getClass().getResourceAsStream("/assets/seq/themes/default.theme.yml")) {
            Theme theme = ThemeReader.fromStream(input, "default");
            for (Color scene : List.of(Color.WHITE, Color.BLACK)) {
                Color body = over(theme.color(BACKGROUND_BODY), over(theme.color(BACKGROUND_OVERLAY), scene));
                check(theme.color(ACCENT_SECONDARY), body, 4.5);
                Color sidebar = over(theme.color(BACKGROUND_SIDEBAR), body);
                check(theme.color(ACCENT_SECONDARY), sidebar, 4.5);
                check(theme.color(ACCENT_SECONDARY), over(theme.color(BACKGROUND_HIGHLIGHT), sidebar), 4.5);
                Color map = over(theme.color(MAP_SIDEBAR), scene);
                for (UiColor layer : List.of(MAP_SIDEBAR, MAP_CONTROL, MAP_CONTROL_INACTIVE, MAP_CONTROL_ACTIVE,
                        MAP_CONTROL_HOVER)) {
                    Color surface = layer == MAP_SIDEBAR ? map : over(theme.color(layer), map);
                    check(theme.color(MAP_BORDER), surface, 4.5);
                    check(theme.color(MAP_TEXT), surface, 7);
                    check(theme.color(MAP_SUBTEXT), surface, 7);
                    check(theme.color(MAP_TITLE), surface, 7);
                }
                for (UiColor layer : List.of(BACKGROUND_BODY, BACKGROUND_SIDEBAR, BACKGROUND_HEADER,
                        BACKGROUND_CONTENT, BACKGROUND_CONTENT_FOCUSED, BACKGROUND_HIGHLIGHT, BACKGROUND_POPUP, ACCENT_PRIMARY_DARK,
                        ACCENT_PRIMARY_DARK_HOVER, CONTROL_INPUT, CONTROL_INPUT_SECONDARY, CONTROL_INPUT_HOVER)) {
                    Color surface = layer == BACKGROUND_BODY ? body : over(theme.color(layer), body);
                    for (UiColor ink : List.of(TEXT_PRIMARY, TEXT_SECONDARY, TEXT_MUTED, ACCENT_PRIMARY,
                            STATUS_DANGER_BORDER, STATUS_SUCCESS_BORDER, STATUS_WARNING_BORDER)) {
                        check(theme.color(ink), surface, 7);
                    }
                    check(theme.color(CONTROL_BORDER), surface, 4.5);
                }
            }
            check(theme.color(CONTROL_THUMB), theme.color(CONTROL_TRACK), 4.5);
            check(theme.color(STATUS_SUCCESS_BORDER), theme.color(STATUS_SUCCESS_BACKGROUND), 7);
            for (UiColor button : List.of(ACCENT_PRIMARY, ACCENT_PRIMARY_HOVER, CONTROL_INPUT_SECONDARY,
                    CONTROL_INPUT_HOVER, CONTROL_DANGER, CONTROL_DANGER_HOVER)) {
                Color fill = theme.color(button);
                check(UiKit.contrast(fill), fill, 7);
            }
        }
    }

    @Test
    void buttonLabelsSurviveMatchingThemeColors() {
        Theme saved = ThemeManager.currentTheme();
        try {
            ThemeManager.previewTheme(new Theme("snow", Map.of(TEXT_PRIMARY, Color.WHITE, BACKGROUND_BODY_OPAQUE, Color.WHITE)));
            for (int i = 0; i <= 255; i++) {
                Color fill = new Color(i, i, i);
                check(UiKit.contrast(fill), fill, 4.5);
            }
        } finally {
            ThemeManager.previewTheme(saved);
        }
    }

    private static Color over(Color front, Color back) {
        float a = front.getAlpha() / 255f;
        return new Color(Math.round(front.getRed() * a + back.getRed() * (1 - a)),
                Math.round(front.getGreen() * a + back.getGreen() * (1 - a)),
                Math.round(front.getBlue() * a + back.getBlue() * (1 - a)));
    }

    private static void check(Color ink, Color surface, double minimum) {
        double a = luminance(over(ink, surface)), b = luminance(surface);
        double ratio = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
        assertTrue(ratio >= minimum, () -> ink + " on " + surface + " yielded " + ratio);
    }

    private static double luminance(Color color) {
        return .2126 * linear(color.getRed()) + .7152 * linear(color.getGreen()) + .0722 * linear(color.getBlue());
    }

    private static double linear(int value) {
        double channel = value / 255.0;
        return channel <= .04045 ? channel / 12.92 : Math.pow((channel + .055) / 1.055, 2.4);
    }
}
