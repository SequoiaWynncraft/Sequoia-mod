package com.seqwawa.seq.chat;

import com.seqwawa.seq.client.ClientThread;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Shows Sequoia's own notices in the bridge's shape, so a notice, a Discord line and a
 * guild line share one column:
 * <pre>
 * [topic mark][tree, topic colour] Topic message text
 * [topic mark][bar, topic colour] the next notice of the same block, under the topic word
 * [topic mark][bar, topic colour]a later line of the same notice, or a wrapped row
 * </pre>
 * Consecutive notices of one topic form a block, as consecutive Discord lines do; any
 * other line ends it. Every line starts with its topic's zero-advance mark, never with
 * Wynncraft's guild arrow or bar, so Wynntils does not file it into the guild tab, and
 * so its rail and block survive another mod copying it. See {@code docs/chat-notices.md}.
 */
public final class NoticeLines {

    /** The tree that opens a notice block. */
    static final String TREE_GLYPH = "";

    /** The bar down a notice block until Wynncraft's own has been seen. White, to take the topic colour. */
    static final String BAR_GLYPH = "";

    static final FontDescription NOTICE_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("seq", "notice"));

    /** A zero-advance mark's style. Bold would add a pixel to any glyph's advance. */
    private static final Style MARK_STYLE = Style.EMPTY.withFont(NOTICE_FONT).withBold(false).withObfuscated(false);

    private NoticeLines() {}

    /**
     * Shows {@code notice} in chat, from any thread. Whether it opens a block or continues
     * one is decided on the game thread as it is shown, so notices raised together on the
     * socket thread still read as one block.
     */
    public static void show(Notice notice) {
        Runnable display = () -> {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                BridgeLines.showSafely("Sequoia notice", () -> display(notice, line -> player.displayClientMessage(line, false)));
            }
        };
        if (ClientThread.isCurrent()) {
            display.run();
        } else {
            ClientThread.execute(display);
        }
    }

    /** Shows {@code notice}'s lines into {@code chat}. Game thread only. */
    static void display(Notice notice, Consumer<Component> chat) {
        for (int index = 0; index < notice.lines().size(); index++) {
            Component body = notice.lines().get(index);
            MutableComponent line = index > 0
                    ? laterLine(notice.topic(), body)
                    : BridgeLines.openBlock() == notice.topic()
                            ? continuedLine(notice.topic(), body)
                            : openingLine(notice.topic(), body);
            BridgeLines.displayUndecorated(line, () -> chat.accept(line), notice.topic());
        }
    }

    /** A block's first line: the tree and the topic word, in the topic colour, then the text. */
    static MutableComponent openingLine(NoticeTopic topic, Component body) {
        Style label = Style.EMPTY.withColor(topic.colour()).withHoverEvent(hover(topic));
        MutableComponent tree = BridgeLines.pinnedMark(
                Component.literal(TREE_GLYPH).withStyle(Style.EMPTY.withFont(NOTICE_FONT).withColor(topic.colour())),
                topic.colour());
        return withTopicMark(BridgeLines.alignToGuildColumn(tree.withStyle(style -> style.withHoverEvent(hover(topic)))),
                        topic)
                .append(Component.literal(topic.label()).withStyle(label))
                .append(Component.literal(" "))
                .append(body);
    }

    /**
     * The next notice of a block: the bar in the topic colour, aligned to the guild column,
     * then the text, so it starts where the block's topic word does, as a Discord block's
     * later messages start under its first.
     */
    static MutableComponent continuedLine(NoticeTopic topic, Component body) {
        return withTopicMark(BridgeLines.alignToGuildColumn(rail(topic)), topic).append(body);
    }

    /** A later line of one notice: the rail, then the text right after it, as wrapped rows are. */
    static MutableComponent laterLine(NoticeTopic topic, Component body) {
        return withTopicMark(rail(topic), topic).append(body);
    }

    /** The bar for {@code topic}, ending in the small space Wynncraft's bar leaves before the text. */
    private static MutableComponent rail(NoticeTopic topic) {
        MutableComponent captured = BridgeLines.capturedBar(topic.colour());
        return captured != null
                ? captured
                : BridgeLines.withSeparator(Component.literal(BAR_GLYPH)
                        .withStyle(Style.EMPTY.withFont(NOTICE_FONT).withColor(topic.colour())));
    }

    private static HoverEvent hover(NoticeTopic topic) {
        return new HoverEvent.ShowText(Component.literal("Sequoia · " + topic.label()));
    }

    /** {@code prefix} after {@code topic}'s zero-advance mark, so the line says its topic however it is copied. */
    private static MutableComponent withTopicMark(Component prefix, NoticeTopic topic) {
        return Component.empty()
                .append(Component.literal(topic.lineMark()).withStyle(MARK_STYLE))
                .append(prefix);
    }

    /** The topic of a notice line, read from its mark, or null for any other line. */
    static NoticeTopic topicOf(Component message) {
        if (message == null) {
            return null;
        }
        return message.<NoticeTopic>visit((style, text) -> {
            if (!NOTICE_FONT.equals(style.getFont())) {
                return Optional.empty();
            }
            for (NoticeTopic topic : NoticeTopic.values()) {
                if (text.contains(topic.lineMark())) {
                    return Optional.of(topic);
                }
            }
            return Optional.empty();
        }, Style.EMPTY).orElse(null);
    }

    /**
     * The rail for the rows Minecraft wraps off a notice line: its topic's bar, with the
     * row's text right after it. Null for any other line. It depends on the line's mark alone.
     */
    static Component railFor(Component message) {
        NoticeTopic topic = topicOf(message);
        return topic == null ? null : rail(topic);
    }
}
