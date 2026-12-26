package com.seqwawa.seq.images;

import com.seqwawa.seq.config.Setting;

public final class ImagePreviewSettings {
    private static final Setting.BooleanSetting MEDIA = new Setting.BooleanSetting("show_media_links", "chat", true);
    private static final Setting.BooleanSetting ENABLED = new Setting.BooleanSetting("show_image_previews", "chat", true);
    private static final Setting.BooleanSetting BORDER = new Setting.BooleanSetting("show_image_preview_border", "chat", true);

    static {
        MEDIA.setPresentation(
                "Show media links",
                "Show images, GIFs and media links from Discord. Turn off to hide media while keeping accompanying text.",
                "Discord chat");
        ENABLED.setParentSetting(MEDIA);
        ENABLED.setPresentation(
                "Show image and GIF previews",
                "Hover or click to load a preview. The media host sees your IP address when it loads.",
                "Discord chat");
        BORDER.setParentSetting(ENABLED);
        BORDER.setPresentation(
                "Show a border around previews",
                "Frame images and GIFs in your theme's colors.",
                "Discord chat");
    }

    private ImagePreviewSettings() {}

    public static Setting.BooleanSetting setting() {
        return ENABLED;
    }

    public static Setting.BooleanSetting borderSetting() {
        return BORDER;
    }

    public static Setting.BooleanSetting mediaSetting() {
        return MEDIA;
    }

    public static boolean hidden() {
        return !MEDIA.getValue();
    }

    public static boolean enabled() {
        return ENABLED.getValue() && ENABLED.isEnabled();
    }
}
