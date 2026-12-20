package com.seqwawa.seq.utils;

import java.util.Optional;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Unit;

public final class TextRuns {
    private TextRuns() {}

    public static <T> Optional<T> find(FormattedText text, FormattedText.StyledContentConsumer<T> match) {
        return text.visit((style, run) -> match.accept(style, run).map(Optional::of), Optional.<T>empty(), Style.EMPTY)
                .orElseGet(Optional::empty);
    }

    public static void forEach(FormattedText text, BiConsumer<Style, String> action) {
        text.visitWithoutResult(visitor(action), Style.EMPTY);
    }

    public static void forEach(ComponentContents contents, Style parent, BiConsumer<Style, String> action) {
        contents.visitUnbounded(visitor(action).bounded(FormattedText.DEFAULT_MAX_ITERATION, Unit.INSTANCE), parent);
    }

    private static FormattedText.StyledContentConsumer<Unit> visitor(BiConsumer<Style, String> action) {
        return (style, run) -> {
            action.accept(style, run);
            return Optional.empty();
        };
    }
}
