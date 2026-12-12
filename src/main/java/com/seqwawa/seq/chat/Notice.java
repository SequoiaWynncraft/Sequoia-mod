package com.seqwawa.seq.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

public record Notice(NoticeTopic topic, Tone tone, List<Component> lines) {

    public enum Tone {
        NORMAL(TextColor.fromLegacyFormat(ChatFormatting.GRAY)),
        ERROR(TextColor.fromRgb(0xFF6B65));

        private final TextColor colour;

        Tone(TextColor colour) {
            this.colour = colour;
        }

        public TextColor colour() {
            return colour;
        }
    }

    public Notice {
        Objects.requireNonNull(topic, "topic");
        Objects.requireNonNull(tone, "tone");
        lines = List.copyOf(lines);
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("a notice shows at least one line");
        }
    }

    static Notice of(NoticeTopic topic, Tone tone, String text) {
        return new Notice(topic, tone, BridgeLines.splitMessageLines(String.valueOf(text)).stream()
                .map(line -> (Component) Component.literal(line).withStyle(style -> style.withColor(tone.colour())))
                .toList());
    }

    static Notice of(NoticeTopic topic, Tone tone, Component line) {
        return new Notice(topic, tone, List.of(toned(tone, line)));
    }

    public Notice then(Component row) {
        List<Component> more = new ArrayList<>(lines);
        more.add(toned(tone, row));
        return new Notice(topic, tone, more);
    }

    public String text() {
        return lines.stream().map(Component::getString).collect(Collectors.joining("\n"));
    }

    private static Component toned(Tone tone, Component line) {
        return Component.empty().withStyle(style -> style.withColor(tone.colour())).append(line);
    }
}
