package com.seqwawa.seq.utils;

import net.minecraft.network.chat.TextColor;

/**
 * The colours Sequoia itself picks for chat text and marks, held to WCAG 2.2 AA:
 * 4.5:1 for letters against what they sit on, 3:1 for marks. {@code SeqPaletteTest}
 * checks every pair. Wynncraft's, Wynntils' and Discord roles' colours are theirs,
 * not this palette's. Notices keep their colours in {@code NoticeTopic} and
 * {@code Notice.Tone}, and the test holds those to the same bar.
 * <p>
 * Text in chat sits on the chat box over the world. The two backgrounds below are
 * that box, black at Minecraft's default 50% text background opacity, over the rig
 * world's scenes with Wynncraft's pack: daylight grass and night. Each is the 95th
 * percentile by luminance of the box's area in {@code scene-day.png} and
 * {@code scene-night.png} from {@code scripts/bridge-rig-palette.txt}. Minecraft's
 * text shadow is not counted.
 */
public final class SeqPalette {

    /** The chat box over daylight grass: the lighter of the two, so the one light text must beat. */
    public static final int CHAT_OVER_DAY = 0x2A3610;

    /** The chat box over the world at night. */
    public static final int CHAT_OVER_NIGHT = 0x0B0F06;

    /** Vanilla's tooltip fill, under every hover text the mod writes. */
    public static final int TOOLTIP = 0x100010;

    /**
     * Letters on a light pill: dark, short of pure black, which at chat's glyph size
     * looks like a hole punched in the pill. Rank pills use it too.
     */
    public static final int PILL_LABEL = 0x1F2126;

    /** Letters on a dark pill. */
    public static final int PILL_LABEL_ON_DARK = 0xFFFFFF;

    /** A hover line that matters less than the one above it, such as the guild rank under a Sequoia rank. */
    public static final int TOOLTIP_DIM = 0x777777;

    /**
     * Discord blurple lightened in OKLCH, hue and chroma kept, until the Discord mark and
     * the bridge rail stand 3:1 off the chat box by day. Discord's own #5865F2 is 2.8:1.
     */
    public static final int DISCORD_MARK = 0x5F6DFB;

    /** A Sequoia rank with no published colour, behind {@link #PILL_LABEL}. */
    public static final int RANK_FALLBACK = 0x00AA00;

    /**
     * The fill and letters of a pill the mod draws. The fills are Minecraft's own colours,
     * so each keeps its meaning at a glance; the letters say it, so it never rests on
     * colour alone.
     */
    public enum Pill {
        /** Join, accept, yes. */
        GO(0x55FF55, PILL_LABEL),
        /** Deny, don't ask again. */
        STOP(0xFF5555, PILL_LABEL),
        /** Extend, wait. */
        WAIT(0xFFAA00, PILL_LABEL),
        /** Dismiss. */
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

    /** WCAG 2.2's contrast ratio between two opaque sRGB colours, from 1 to 21. */
    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** WCAG 2.2's relative luminance of an sRGB colour. */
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
