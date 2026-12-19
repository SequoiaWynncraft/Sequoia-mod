package com.seqwawa.seq.utils;

import java.util.Optional;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

public final class TextRuns {
    private TextRuns() {}

    public static <T> Optional<T> find(FormattedText text, FormattedText.StyledContentConsumer<T> match) {
        return text.visit(match, Style.EMPTY);
    }

    public static void forEach(FormattedText text, BiConsumer<Style, String> action) {
        text.visit((style, run) -> {
            action.accept(style, run);
            return Optional.empty();
        }, Style.EMPTY);
    }

    public static void forEach(ComponentContents contents, Style parent, BiConsumer<Style, String> action) {
        contents.visit((style, run) -> {
            action.accept(style, run);
            return Optional.empty();
        }, parent);
    }
}
