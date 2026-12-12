package com.seqwawa.seq.ui.theme;

import java.awt.Color;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public enum UiColor {
    BACKGROUND_OVERLAY("background.overlay", rgba(9, 18, 20, 219), true),
    BACKGROUND_MODAL_OVERLAY("background.modal_overlay", rgba(4, 10, 14, 203)),
    BACKGROUND_SIDEBAR("background.sidebar", rgba(14, 27, 32, 252), true),
    BACKGROUND_BODY("background.body", rgba(16, 27, 32, 238), true),
    BACKGROUND_BODY_OPAQUE("background.body_opaque", rgba(16, 27, 32, 255), true),
    BACKGROUND_HEADER("background.header", rgba(20, 35, 41, 249), true),
    BACKGROUND_CONTENT("background.content", rgba(25, 41, 47, 255), true),
    BACKGROUND_CONTENT_FOCUSED("background.content_focused", rgba(32, 54, 59, 255), true),
    BACKGROUND_POPUP("background.popup", rgba(33, 54, 61, 255)),

    ACCENT_PRIMARY("accent.primary", rgba(114, 223, 183, 255), true),
    ACCENT_PRIMARY_HOVER("accent.primary_hover", rgba(153, 238, 209, 255), true),
    ACCENT_PRIMARY_DARK("accent.primary_dark", rgba(26, 68, 61, 255), true),
    ACCENT_PRIMARY_DARK_HOVER("accent.primary_dark_hover", rgba(35, 86, 76, 255), true),
    ACCENT_DISABLED("accent.disabled", rgba(40, 57, 63, 255), true),
    ACCENT_SECONDARY("accent.secondary", rgba(90, 117, 122, 255), true),
    ACCENT_DIVIDER("accent.divider", rgba(43, 65, 71, 255), true),

    TEXT_PRIMARY("text.primary", rgba(244, 248, 246, 255), true),
    TEXT_SECONDARY("text.secondary", rgba(214, 229, 227, 255), true),
    TEXT_MUTED("text.muted", rgba(159, 182, 184, 255), true),
    TEXT_DISABLED("text.disabled", rgba(121, 143, 149, 255), true),

    CONTROL_INPUT("control.input", rgba(37, 59, 66, 255), true),
    CONTROL_INPUT_SECONDARY("control.input_secondary", rgba(68, 91, 98, 255), true),
    CONTROL_INPUT_HOVER("control.input_hover", rgba(50, 78, 83, 255), true),
    CONTROL_BORDER("control.border", rgba(104, 214, 173, 255)),
    CONTROL_TRACK("control.scrollbar_track", rgba(25, 45, 51, 255), true),
    CONTROL_THUMB("control.scrollbar_thumb", rgba(83, 124, 121, 255), true),
    CONTROL_DANGER("control.danger", rgba(173, 67, 81, 255), true),
    CONTROL_DANGER_HOVER("control.danger_hover", rgba(197, 83, 93, 255), true),
    CONTROL_WARNING("control.warning", rgba(242, 191, 106, 255), true),
    CONTROL_SUCCESS("control.success", rgba(114, 223, 183, 255), true),

    ACHIEVEMENT_BRONZE("achievement.bronze", rgba(200, 129, 60, 255)),
    ACHIEVEMENT_SILVER("achievement.silver", rgba(196, 204, 216, 255)),
    ACHIEVEMENT_GOLD("achievement.gold", rgba(242, 192, 68, 255)),
    ACHIEVEMENT_PLATINUM("achievement.platinum", rgba(95, 220, 196, 255)),
    ACHIEVEMENT_DIAMOND("achievement.diamond", rgba(107, 182, 255, 255)),
    ACHIEVEMENT_OBSIDIAN("achievement.obsidian", rgba(169, 155, 209, 255)),
    ACHIEVEMENT_MYTHRIL("achievement.mythril", rgba(226, 244, 255, 255)),

    STATUS_SUCCESS_BACKGROUND("status.success_background", rgba(28, 64, 55, 255)),
    STATUS_SUCCESS_BORDER("status.success_border", rgba(121, 230, 185, 255)),
    STATUS_WARNING_BACKGROUND("status.warning_background", rgba(69, 55, 38, 255)),
    STATUS_WARNING_BORDER("status.warning_border", rgba(242, 201, 131, 255)),
    STATUS_DANGER_BACKGROUND("status.danger_background", rgba(73, 41, 52, 255)),
    STATUS_DANGER_BORDER("status.danger_border", rgba(255, 156, 168, 255)),

    MAP_SIDEBAR("map.sidebar", rgba(16, 33, 39, 245)),
    MAP_TINT("map.tint", rgba(4, 7, 10, 32)),
    MAP_HEADER("map.header", rgba(22, 43, 49, 245)),
    MAP_CONTROL("map.control", rgba(34, 57, 65, 243)),
    MAP_CONTROL_INACTIVE("map.control_inactive", rgba(25, 45, 51, 235)),
    MAP_CONTROL_HOVER("map.control_hover", rgba(48, 76, 85, 245)),
    MAP_CONTROL_ACTIVE("map.control_active", rgba(34, 88, 77, 246)),
    MAP_BORDER("map.border", rgba(58, 88, 95, 245)),
    MAP_TEXT("map.text", rgba(244, 248, 246, 255)),
    MAP_SUBTEXT("map.subtext", rgba(175, 196, 198, 255)),
    MAP_TITLE("map.title", rgba(139, 226, 193, 255)),
    MAP_PLAYER("map.player", rgba(255, 255, 255, 255)),
    MAP_SELECTED_CLUSTER("map.selected_cluster", rgba(235, 58, 58, 255)),
    MAP_TERRITORY("map.territory", rgba(75, 194, 205, 175)),
    MAP_TERRITORY_HOVER_TEXT("map.territory_hover_text", rgba(185, 247, 250, 255)),
    MAP_SELECTED_TERRITORY("map.selected_territory", rgba(255, 204, 82, 235)),
    MAP_WORLD_EVENT("map.world_event", rgba(62, 190, 218, 245)),
    MAP_TRACKED_WORLD_EVENT("map.tracked_world_event", rgba(255, 194, 72, 250)),
    MAP_TOTEM("map.totem", rgba(255, 194, 72, 245)),
    MAP_TOTEM_MUTED("map.totem_muted", rgba(190, 150, 76, 130)),
    MAP_TOTEM_RANGE("map.totem_range", rgba(74, 220, 235, 235)),
    MAP_TOTEM_REACH("map.totem_reach", rgba(126, 232, 242, 175));

    private static final Map<String, UiColor> BY_KEY = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(UiColor::key, Function.identity()));

    private final String key;
    private final Color fallback;
    private final boolean required;

    UiColor(String key, Color fallback) {
        this(key, fallback, false);
    }

    UiColor(String key, Color fallback, boolean required) {
        this.key = key;
        this.fallback = fallback;
        this.required = required;
    }

    public String key() {
        return key;
    }

    public Color fallback() {
        return fallback;
    }

    public boolean required() {
        return required;
    }

    public static UiColor fromKey(String key) {
        return BY_KEY.get(key);
    }

    private static Color rgba(int red, int green, int blue, int alpha) {
        return new Color(red, green, blue, alpha);
    }
}
