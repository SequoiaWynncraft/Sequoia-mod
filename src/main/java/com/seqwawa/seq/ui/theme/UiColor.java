package com.seqwawa.seq.ui.theme;

import java.awt.Color;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public enum UiColor {
    BACKGROUND_OVERLAY("background.overlay", rgba(8, 10, 22, 219), true),
    BACKGROUND_MODAL_OVERLAY("background.modal_overlay", rgba(6, 7, 20, 212)),
    BACKGROUND_SIDEBAR("background.sidebar", rgba(16, 19, 34, 252), true),
    BACKGROUND_BODY("background.body", rgba(13, 16, 29, 238), true),
    BACKGROUND_BODY_OPAQUE("background.body_opaque", rgba(13, 16, 29, 255), true),
    BACKGROUND_HEADER("background.header", rgba(20, 24, 41, 250), true),
    BACKGROUND_CONTENT("background.content", rgba(26, 30, 48, 255), true),
    BACKGROUND_CONTENT_FOCUSED("background.content_focused", rgba(36, 41, 66, 255), true),
    BACKGROUND_POPUP("background.popup", rgba(32, 37, 57, 255)),

    ACCENT_PRIMARY("accent.primary", rgba(243, 196, 119, 255), true),
    ACCENT_PRIMARY_HOVER("accent.primary_hover", rgba(255, 221, 151, 255), true),
    ACCENT_PRIMARY_DARK("accent.primary_dark", rgba(73, 53, 84, 255), true),
    ACCENT_PRIMARY_DARK_HOVER("accent.primary_dark_hover", rgba(98, 67, 103, 255), true),
    ACCENT_DISABLED("accent.disabled", rgba(41, 42, 60, 255), true),
    ACCENT_SECONDARY("accent.secondary", rgba(85, 81, 116, 255), true),
    ACCENT_DIVIDER("accent.divider", rgba(54, 57, 81, 255), true),

    TEXT_PRIMARY("text.primary", rgba(255, 245, 221, 255), true),
    TEXT_SECONDARY("text.secondary", rgba(228, 223, 242, 255), true),
    TEXT_MUTED("text.muted", rgba(180, 179, 206, 255), true),
    TEXT_DISABLED("text.disabled", rgba(141, 140, 166, 255), true),

    CONTROL_INPUT("control.input", rgba(27, 32, 52, 255), true),
    CONTROL_INPUT_SECONDARY("control.input_secondary", rgba(61, 66, 96, 255), true),
    CONTROL_INPUT_HOVER("control.input_hover", rgba(43, 48, 75, 255), true),
    CONTROL_BORDER("control.border", rgba(195, 164, 245, 255)),
    CONTROL_TRACK("control.scrollbar_track", rgba(23, 26, 44, 255), true),
    CONTROL_THUMB("control.scrollbar_thumb", rgba(119, 116, 153, 255), true),
    CONTROL_DANGER("control.danger", rgba(150, 54, 78, 255), true),
    CONTROL_DANGER_HOVER("control.danger_hover", rgba(181, 68, 91, 255), true),
    CONTROL_WARNING("control.warning", rgba(255, 195, 120, 255), true),
    CONTROL_SUCCESS("control.success", rgba(135, 218, 176, 255), true),

    ACHIEVEMENT_BRONZE("achievement.bronze", rgba(200, 129, 60, 255)),
    ACHIEVEMENT_SILVER("achievement.silver", rgba(196, 204, 216, 255)),
    ACHIEVEMENT_GOLD("achievement.gold", rgba(242, 192, 68, 255)),
    ACHIEVEMENT_PLATINUM("achievement.platinum", rgba(95, 220, 196, 255)),
    ACHIEVEMENT_DIAMOND("achievement.diamond", rgba(107, 182, 255, 255)),
    ACHIEVEMENT_OBSIDIAN("achievement.obsidian", rgba(169, 155, 209, 255)),
    ACHIEVEMENT_MYTHRIL("achievement.mythril", rgba(226, 244, 255, 255)),

    STATUS_SUCCESS_BACKGROUND("status.success_background", rgba(28, 57, 55, 255)),
    STATUS_SUCCESS_BORDER("status.success_border", rgba(137, 228, 186, 255)),
    STATUS_WARNING_BACKGROUND("status.warning_background", rgba(70, 49, 36, 255)),
    STATUS_WARNING_BORDER("status.warning_border", rgba(255, 209, 128, 255)),
    STATUS_DANGER_BACKGROUND("status.danger_background", rgba(69, 33, 54, 255)),
    STATUS_DANGER_BORDER("status.danger_border", rgba(248, 146, 160, 255)),

    MAP_SIDEBAR("map.sidebar", rgba(16, 19, 34, 245)),
    MAP_TINT("map.tint", rgba(16, 14, 28, 32)),
    MAP_HEADER("map.header", rgba(23, 25, 42, 245)),
    MAP_CONTROL("map.control", rgba(32, 36, 57, 243)),
    MAP_CONTROL_INACTIVE("map.control_inactive", rgba(24, 27, 45, 235)),
    MAP_CONTROL_HOVER("map.control_hover", rgba(48, 53, 86, 245)),
    MAP_CONTROL_ACTIVE("map.control_active", rgba(74, 57, 87, 246)),
    MAP_BORDER("map.border", rgba(65, 65, 92, 255)),
    MAP_TEXT("map.text", rgba(249, 237, 211, 255)),
    MAP_SUBTEXT("map.subtext", rgba(186, 184, 210, 255)),
    MAP_TITLE("map.title", rgba(255, 211, 136, 255)),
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
