package com.seqwawa.seq.ui.theme;

import java.awt.Color;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public enum UiColor {
    BACKGROUND_OVERLAY("background.overlay", rgba(14, 13, 26, 45), true),
    BACKGROUND_MODAL_OVERLAY("background.modal_overlay", rgba(13, 10, 25, 143)),
    BACKGROUND_SIDEBAR("background.sidebar", rgba(15, 14, 26, 208), true),
    BACKGROUND_CANOPY("background.canopy", rgba(39, 22, 73, 115)),
    BACKGROUND_BODY("background.body", rgba(7, 6, 20, 178), true),
    BACKGROUND_BODY_OPAQUE("background.body_opaque", rgba(17, 16, 29, 255), true),
    BACKGROUND_HEADER("background.header", rgba(33, 30, 48, 62), true),
    BACKGROUND_CONTENT("background.content", rgba(36, 30, 58, 60), true),
    BACKGROUND_CONTENT_FOCUSED("background.content_focused", rgba(66, 55, 87, 90), true),
    BACKGROUND_HIGHLIGHT("background.highlight", rgba(61, 51, 81, 46)),
    BACKGROUND_POPUP("background.popup", rgba(30, 30, 46, 255)),

    ACCENT_PRIMARY("accent.primary", rgba(234, 215, 255, 255), true),
    ACCENT_PRIMARY_HOVER("accent.primary_hover", rgba(241, 223, 255, 255), true),
    ACCENT_PRIMARY_DARK("accent.primary_dark", rgba(49, 42, 66, 165), true),
    ACCENT_PRIMARY_DARK_HOVER("accent.primary_dark_hover", rgba(61, 52, 86, 192), true),
    ACCENT_DISABLED("accent.disabled", rgba(38, 38, 56, 255), true),
    ACCENT_SECONDARY("accent.secondary", rgba(203, 166, 247, 255), true),
    ACCENT_DIVIDER("accent.divider", rgba(120, 104, 151, 145), true),

    TEXT_PRIMARY("text.primary", rgba(253, 251, 255, 255), true),
    TEXT_SECONDARY("text.secondary", rgba(238, 234, 255, 255), true),
    TEXT_MUTED("text.muted", rgba(222, 221, 246, 255), true),
    TEXT_DISABLED("text.disabled", rgba(170, 168, 195, 255), true),

    CONTROL_INPUT("control.input", rgba(14, 14, 26, 252), true),
    CONTROL_INPUT_SECONDARY("control.input_secondary", rgba(25, 24, 41, 255), true),
    CONTROL_INPUT_HOVER("control.input_hover", rgba(57, 48, 84, 255), true),
    CONTROL_BORDER("control.border", rgba(185, 170, 231, 255)),
    CONTROL_TRACK("control.scrollbar_track", rgba(16, 16, 28, 255), true),
    CONTROL_THUMB("control.scrollbar_thumb", rgba(203, 166, 247, 255), true),
    CONTROL_DANGER("control.danger", rgba(119, 40, 67, 255), true),
    CONTROL_DANGER_HOVER("control.danger_hover", rgba(139, 47, 72, 255), true),
    CONTROL_WARNING("control.warning", rgba(249, 221, 158, 255), true),
    CONTROL_SUCCESS("control.success", rgba(177, 241, 177, 255), true),

    FRAME_GROOTSLANGS("frame.grootslangs", rgba(85, 170, 125, 255)),
    FRAME_ANOMALY("frame.anomaly", rgba(172, 124, 220, 255)),
    FRAME_COLOSSUS("frame.colossus", rgba(96, 169, 194, 255)),
    FRAME_NEXUS("frame.nexus", rgba(224, 172, 84, 255)),
    FRAME_PALACE("frame.palace", rgba(223, 114, 118, 255)),
    FRAME_ANNIHILATION("frame.annihilation", rgba(223, 88, 128, 255)),

    ACHIEVEMENT_BRONZE("achievement.bronze", rgba(240, 175, 121, 255)),
    ACHIEVEMENT_SILVER("achievement.silver", rgba(196, 204, 216, 255)),
    ACHIEVEMENT_GOLD("achievement.gold", rgba(242, 192, 68, 255)),
    ACHIEVEMENT_PLATINUM("achievement.platinum", rgba(95, 220, 196, 255)),
    ACHIEVEMENT_DIAMOND("achievement.diamond", rgba(107, 182, 255, 255)),
    ACHIEVEMENT_OBSIDIAN("achievement.obsidian", rgba(188, 163, 234, 255)),
    ACHIEVEMENT_MYTHRIL("achievement.mythril", rgba(226, 244, 255, 255)),

    STATUS_SUCCESS_BACKGROUND("status.success_background", rgba(36, 57, 52, 255)),
    STATUS_SUCCESS_BORDER("status.success_border", rgba(177, 241, 177, 255)),
    STATUS_WARNING_BACKGROUND("status.warning_background", rgba(68, 49, 36, 255)),
    STATUS_WARNING_BORDER("status.warning_border", rgba(249, 221, 158, 255)),
    STATUS_DANGER_BACKGROUND("status.danger_background", rgba(73, 34, 53, 255)),
    STATUS_DANGER_BORDER("status.danger_border", rgba(255, 209, 218, 255)),

    MAP_SIDEBAR("map.sidebar", rgba(7, 6, 20, 192)),
    MAP_TINT("map.tint", rgba(30, 30, 46, 15)),
    MAP_HEADER("map.header", rgba(34, 22, 56, 250)),
    MAP_CONTROL("map.control", rgba(25, 24, 41, 255)),
    MAP_CONTROL_INACTIVE("map.control_inactive", rgba(38, 38, 56, 255)),
    MAP_CONTROL_HOVER("map.control_hover", rgba(57, 48, 84, 255)),
    MAP_CONTROL_ACTIVE("map.control_active", rgba(49, 42, 66, 165)),
    MAP_BORDER("map.border", rgba(185, 170, 231, 255)),
    MAP_TEXT("map.text", rgba(253, 251, 255, 255)),
    MAP_SUBTEXT("map.subtext", rgba(222, 221, 246, 255)),
    MAP_TITLE("map.title", rgba(234, 215, 255, 255)),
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
