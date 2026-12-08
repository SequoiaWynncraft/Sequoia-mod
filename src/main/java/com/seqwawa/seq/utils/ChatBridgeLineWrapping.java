package com.seqwawa.seq.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Adds aligned Discord rails to visual lines created by Minecraft's chat wrapping. Each wrapped row
 * keeps the one space Minecraft puts in front of it, so only a message's first row sits at the column.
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
                splitAtWidth,
                continuationPrefix.getVisualOrderText());
    }

    static List<FormattedCharSequence> addAutomaticContinuationPrefixes(
            List<FormattedCharSequence> initialLines,
            int maxWidth,
            int prefixWidth,
            IntFunction<List<FormattedCharSequence>> wrapAtWidth,
            FormattedCharSequence prefix) {
        if (initialLines.size() <= 1) {
            return initialLines;
        }

        List<FormattedCharSequence> wrappedLines = wrapAtWidth.apply(Math.max(1, maxWidth - prefixWidth));
        List<FormattedCharSequence> prefixedLines = new ArrayList<>(wrappedLines.size());
        for (int index = 0; index < wrappedLines.size(); index++) {
            FormattedCharSequence line = wrappedLines.get(index);
            prefixedLines.add(index == 0
                    ? line
                    : FormattedCharSequence.composite(prefix, line));
        }
        return List.copyOf(prefixedLines);
    }
}
