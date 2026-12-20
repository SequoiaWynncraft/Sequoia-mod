package com.seqwawa.seq.accessors;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.NotNull;

import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.SeqPalette;
import com.seqwawa.seq.utils.WynnPillGlyphs;

import java.util.function.IntFunction;

public interface NotificationAccessor {

    String PILL_CORNER_LEFT = "⁤";
    String PILL_CORNER_RIGHT = "⁤";
    String PILL_BG_BACK = "";
    String PILL_BG_FRONT = "";

    static @NotNull MutableComponent wynnPill(String label, SeqPalette.Pill tone, ClickEvent clickEvent) {
        return wynnPill(label, tone.fillColor(), tone.labelColor(), clickEvent);
    }

    static @NotNull MutableComponent wynnPill(
            String label,
            ChatFormatting backgroundColor,
            ChatFormatting foregroundColor) {
        return wynnPill(label, backgroundColor, foregroundColor, null);
    }

    static @NotNull MutableComponent wynnPill(
            String label,
            ChatFormatting backgroundColor,
            ChatFormatting foregroundColor,
            ClickEvent clickEvent) {
        return wynnPill(
                label,
                TextColor.fromLegacyFormat(backgroundColor),
                TextColor.fromLegacyFormat(foregroundColor),
                clickEvent);
    }

    static @NotNull MutableComponent wynnPill(
            String label,
            TextColor backgroundColor,
            TextColor foregroundColor,
            ClickEvent clickEvent) {
        return wynnPill(label, index -> backgroundColor, index -> foregroundColor, clickEvent);
    }

    static @NotNull MutableComponent wynnPill(
            String label,
            ColorRamp ramp,
            TextColor labelColor,
            ClickEvent clickEvent) {
        return wynnPill(label, ramp, ramp, labelColor, clickEvent, null);
    }

    static @NotNull MutableComponent wynnPill(
            String label,
            ColorRamp ramp,
            TextColor labelColor,
            ClickEvent clickEvent,
            TextColor baseBackgroundColor) {
        return wynnPill(label, ramp, ramp, labelColor, clickEvent, baseBackgroundColor);
    }

    static @NotNull MutableComponent wynnPill(
            String label,
            ColorRamp displayRamp,
            ColorRamp roleRamp,
            TextColor labelColor,
            ClickEvent clickEvent,
            TextColor baseBackgroundColor) {
        RankGradientAnimation.Sweep sweep = displayRamp.isGradient() || roleRamp.isGradient()
                ? RankGradientAnimation.newSweep() : null;
        IntFunction<TextColor> backgroundAt = index -> {
            double position = gradientPosition(index, label.length());
            return sweep == null
                    ? RankGradientAnimation.colorAt(
                            displayRamp,
                            roleRamp,
                            position,
                            RankGradientAnimation.Target.RANK_BADGE,
                            baseBackgroundColor)
                    : RankGradientAnimation.sweepColor(
                            displayRamp,
                            roleRamp,
                            position,
                            RankGradientAnimation.Target.RANK_BADGE,
                            sweep,
                            baseBackgroundColor);
        };
        return RankGradientAnimation.batchRegistrations(
                () -> wynnPill(label, backgroundAt, index -> labelColor, clickEvent));
    }

    private static double gradientPosition(int index, int length) {
        return length <= 1 ? 0d : (double) index / (length - 1);
    }

    private static @NotNull MutableComponent wynnPill(
            String label,
            IntFunction<TextColor> backgroundAt,
            IntFunction<TextColor> labelAt,
            ClickEvent clickEvent) {
        int lastIndex = Math.max(0, label.length() - 1);
        MutableComponent pill = Component.empty();
        pill.append(styledPillPart(PILL_CORNER_LEFT, backgroundAt.apply(0), clickEvent));

        for (int i = 0; i < label.length(); i++) {
            char rawChar = label.charAt(i);
            pill.append(styledPillPart(PILL_BG_BACK, backgroundAt.apply(i), clickEvent));
            if (WynnPillGlyphs.hasGlyph(rawChar)) {
                pill.append(labelPillPart(PILL_BG_FRONT + toWynncraftGlyph(rawChar), labelAt.apply(i), clickEvent));
            }
        }

        pill.append(styledPillPart(PILL_CORNER_RIGHT, backgroundAt.apply(lastIndex), clickEvent));
        return pill;
    }

    private static MutableComponent labelPillPart(
            String text,
            TextColor color,
            ClickEvent clickEvent) {
        return styledPillPart(text, color, clickEvent).withStyle(Style::withoutShadow);
    }

    private static MutableComponent styledPillPart(
            String text,
            TextColor color,
            ClickEvent clickEvent) {
        return Component.literal(text).withStyle(style -> {
            style = style.withColor(color);
            if (clickEvent != null) {
                style = style.withClickEvent(clickEvent);
            }
            return style;
        });
    }

    private static String toWynncraftGlyph(char rawChar) {
        return WynnPillGlyphs.encodeGlyph(rawChar);
    }
}
