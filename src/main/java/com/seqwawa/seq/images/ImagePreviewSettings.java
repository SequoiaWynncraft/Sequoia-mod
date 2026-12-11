package com.seqwawa.seq.images;

import com.seqwawa.seq.config.Setting;

public final class ImagePreviewSettings {
    private static final Setting.BooleanSetting MEDIA = new Setting.BooleanSetting("show_media_links", "chat", true);
    // Was "image_previews", off by default. Every config file saved that off, so the new key turns previews on
    // once for everyone, as the owner decided; players can turn them off again.
    private static final Setting.BooleanSetting ENABLED = new Setting.BooleanSetting("show_image_previews", "chat", true);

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
    }

    private ImagePreviewSettings() {}

    public static Setting.BooleanSetting setting() {
        return ENABLED;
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
