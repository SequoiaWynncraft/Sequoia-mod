package com.seqwawa.seq.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

/**
 * One of Sequoia's own chat notices: its topic, its tone, and the chat lines it shows,
 * without their marks. {@link NoticeLines} adds the tree or the bar when it shows them.
 * Make one from its topic, for example {@code NoticeTopic.PARTY.error("...")}.
 *
 * @param lines what each line says, already in the tone's colour; never empty
 */
public record Notice(NoticeTopic topic, Tone tone, List<Component> lines) {

    /**
     * How a notice reads: normal is grey, an error red, as Wynncraft's own error lines are.
     * The red is a little lighter than Minecraft's, so it reads at 4.5:1 on the chat box by day.
     */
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

    /** One line per line of {@code text}, as a bridged message is split. */
    static Notice of(NoticeTopic topic, Tone tone, String text) {
        return new Notice(topic, tone, BridgeLines.splitMessageLines(String.valueOf(text)).stream()
                .map(line -> (Component) Component.literal(line).withStyle(style -> style.withColor(tone.colour())))
                .toList());
    }

    static Notice of(NoticeTopic topic, Tone tone, Component line) {
        return new Notice(topic, tone, List.of(toned(tone, line)));
    }

    /**
     * This notice with {@code row} as its next line: a prompt's buttons, or the next entry
     * of a list. It shows under the bar, in the same block.
     */
    public Notice then(Component row) {
        List<Component> more = new ArrayList<>(lines);
        more.add(toned(tone, row));
        return new Notice(topic, tone, more);
    }

    /** What the notice says, a line per line, without marks or label. */
    public String text() {
        return lines.stream().map(Component::getString).collect(Collectors.joining("\n"));
    }

    /** {@code line} on a root in the tone's colour, so any part that sets no colour of its own takes it. */
    private static Component toned(Tone tone, Component line) {
        return Component.empty().withStyle(style -> style.withColor(tone.colour())).append(line);
    }
}
