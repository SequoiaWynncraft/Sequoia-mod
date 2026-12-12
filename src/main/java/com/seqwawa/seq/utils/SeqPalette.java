package com.seqwawa.seq.utils;

import net.minecraft.network.chat.TextColor;

public final class SeqPalette {

    public static final int CHAT_OVER_DAY = 0x2A3610;

    public static final int CHAT_OVER_NIGHT = 0x0B0F06;

    public static final int TOOLTIP = 0x100010;

    public static final int PILL_LABEL = 0x1F2126;

    public static final int PILL_LABEL_ON_DARK = 0xFFFFFF;

    public static final int TOOLTIP_DIM = 0x777777;

    public static final int DISCORD_MARK = 0x5F6DFB;

    public static final int RANK_FALLBACK = 0x00AA00;

    public enum Pill {
        GO(0x55FF55, PILL_LABEL),
        STOP(0xFF5555, PILL_LABEL),
        WAIT(0xFFAA00, PILL_LABEL),
        QUIET(0x555555, PILL_LABEL_ON_DARK);

        public final int fill;
        public final int label;

        Pill(int fill, int label) {
            this.fill = fill;
            this.label = label;
        }

        public TextColor fillColor() {
            return TextColor.fromRgb(fill);
        }

        public TextColor labelColor() {
            return TextColor.fromRgb(label);
        }
    }

    private SeqPalette() {}

    public static TextColor text(int rgb) {
        return TextColor.fromRgb(rgb);
    }

    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    public static double luminance(int rgb) {
        return 0.2126 * linear((rgb >> 16) & 0xFF)
                + 0.7152 * linear((rgb >> 8) & 0xFF)
                + 0.0722 * linear(rgb & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255d;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
