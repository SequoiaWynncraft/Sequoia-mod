package com.seqwawa.seq.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Adds a block's rail to the visual lines Minecraft's chat wrapping makes. Each wrapped row starts
 * with the rail and its text right after it: the one space Minecraft puts in front of a wrapped row
 * is dropped.
 */
public final class ChatBridgeLineWrapping {

    private ChatBridgeLineWrapping() {}

    /**
     * @param splitAtWidth splits the message into lines no wider than the given width, as
     *                     {@code GuiMessage.splitLines} does
     */
    public static List<FormattedCharSequence> wrapColoredBridgeMessage(
            List<FormattedCharSequence> initialLines,
            Font font,
            int maxWidth,
            Component continuationPrefix,
            IntFunction<List<FormattedCharSequence>> splitAtWidth) {
        return addAutomaticContinuationPrefixes(
                initialLines,
                maxWidth,
                font.width(continuationPrefix),
                font.width(" "),
                splitAtWidth,
                continuationPrefix.getVisualOrderText());
    }

    static List<FormattedCharSequence> addAutomaticContinuationPrefixes(
            List<FormattedCharSequence> initialLines,
            int maxWidth,
            int prefixWidth,
            int indentWidth,
            IntFunction<List<FormattedCharSequence>> wrapAtWidth,
            FormattedCharSequence prefix) {
        if (initialLines.size() <= 1) {
            return initialLines;
        }

        // A row loses Minecraft's indent, so it can hold that much more after the rail.
        int rowWidth = Math.min(maxWidth, maxWidth - prefixWidth + indentWidth);
        List<FormattedCharSequence> wrappedLines = wrapAtWidth.apply(Math.max(1, rowWidth));
        List<FormattedCharSequence> prefixedLines = new ArrayList<>(wrappedLines.size());
        for (int index = 0; index < wrappedLines.size(); index++) {
            FormattedCharSequence line = wrappedLines.get(index);
            prefixedLines.add(index == 0
                    ? line
                    : FormattedCharSequence.composite(prefix, withoutVanillaContinuationIndent(line)));
        }
        return List.copyOf(prefixedLines);
    }

    /** Minecraft prepends one plain space to every automatically wrapped row. */
    private static FormattedCharSequence withoutVanillaContinuationIndent(FormattedCharSequence line) {
        return sink -> {
            boolean[] first = {true};
            return line.accept((index, style, codePoint) -> {
                if (first[0]) {
                    first[0] = false;
                    if (codePoint == ' ') {
                        return true;
                    }
                }
                return sink.accept(index, style, codePoint);
            });
        };
    }
}
