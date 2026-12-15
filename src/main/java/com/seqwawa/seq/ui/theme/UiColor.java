package com.seqwawa.seq.ui.theme;

import java.awt.Color;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public enum UiColor {
    BACKGROUND_OVERLAY("background.overlay", rgba(17, 17, 27, 56), true),
    BACKGROUND_MODAL_OVERLAY("background.modal_overlay", rgba(17, 17, 27, 195)),
    BACKGROUND_SIDEBAR("background.sidebar", rgba(27, 23, 46, 166), true),
    BACKGROUND_CANOPY("background.canopy", rgba(67, 37, 116, 103)),
    BACKGROUND_BODY("background.body", rgba(30, 30, 46, 202), true),
    BACKGROUND_BODY_OPAQUE("background.body_opaque", rgba(30, 30, 46, 255), true),
    BACKGROUND_HEADER("background.header", rgba(66, 42, 100, 140), true),
    BACKGROUND_CONTENT("background.content", rgba(48, 45, 73, 130), true),
    BACKGROUND_CONTENT_FOCUSED("background.content_focused", rgba(60, 52, 88, 219), true),
    BACKGROUND_POPUP("background.popup", rgba(37, 34, 57, 255)),

    ACCENT_PRIMARY("accent.primary", rgba(203, 166, 247, 255), true),
    ACCENT_PRIMARY_HOVER("accent.primary_hover", rgba(229, 204, 255, 255), true),
    ACCENT_PRIMARY_DARK("accent.primary_dark", rgba(86, 44, 130, 237), true),
    ACCENT_PRIMARY_DARK_HOVER("accent.primary_dark_hover", rgba(103, 65, 151, 255), true),
    ACCENT_DISABLED("accent.disabled", rgba(52, 50, 72, 255), true),
    ACCENT_SECONDARY("accent.secondary", rgba(223, 181, 105, 255), true),
    ACCENT_DIVIDER("accent.divider", rgba(97, 86, 126, 255), true),

    TEXT_PRIMARY("text.primary", rgba(246, 242, 255, 255), true),
    TEXT_SECONDARY("text.secondary", rgba(224, 222, 246, 255), true),
    TEXT_MUTED("text.muted", rgba(196, 197, 223, 255), true),
    TEXT_DISABLED("text.disabled", rgba(166, 173, 200, 255), true),

    CONTROL_INPUT("control.input", rgba(22, 21, 35, 248), true),
    CONTROL_INPUT_SECONDARY("control.input_secondary", rgba(40, 36, 61, 255), true),
    CONTROL_INPUT_HOVER("control.input_hover", rgba(72, 52, 96, 255), true),
    CONTROL_BORDER("control.border", rgba(167, 141, 206, 255)),
    CONTROL_TRACK("control.scrollbar_track", rgba(24, 24, 37, 255), true),
    CONTROL_THUMB("control.scrollbar_thumb", rgba(232, 191, 120, 255), true),
    CONTROL_DANGER("control.danger", rgba(137, 52, 79, 255), true),
    CONTROL_DANGER_HOVER("control.danger_hover", rgba(166, 61, 91, 255), true),
    CONTROL_WARNING("control.warning", rgba(249, 214, 139, 255), true),
    CONTROL_SUCCESS("control.success", rgba(166, 227, 161, 255), true),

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
    STATUS_SUCCESS_BORDER("status.success_border", rgba(166, 227, 161, 255)),
    STATUS_WARNING_BACKGROUND("status.warning_background", rgba(68, 49, 36, 255)),
    STATUS_WARNING_BORDER("status.warning_border", rgba(249, 214, 139, 255)),
    STATUS_DANGER_BACKGROUND("status.danger_background", rgba(73, 34, 53, 255)),
    STATUS_DANGER_BORDER("status.danger_border", rgba(247, 171, 191, 255)),

    MAP_SIDEBAR("map.sidebar", rgba(30, 30, 46, 214)),
    MAP_TINT("map.tint", rgba(30, 30, 46, 15)),
    MAP_HEADER("map.header", rgba(40, 29, 66, 248)),
    MAP_CONTROL("map.control", rgba(40, 36, 61, 255)),
    MAP_CONTROL_INACTIVE("map.control_inactive", rgba(52, 50, 72, 255)),
    MAP_CONTROL_HOVER("map.control_hover", rgba(72, 52, 96, 255)),
    MAP_CONTROL_ACTIVE("map.control_active", rgba(86, 44, 130, 237)),
    MAP_BORDER("map.border", rgba(167, 141, 206, 255)),
    MAP_TEXT("map.text", rgba(246, 242, 255, 255)),
    MAP_SUBTEXT("map.subtext", rgba(196, 197, 223, 255)),
    MAP_TITLE("map.title", rgba(203, 166, 247, 255)),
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
