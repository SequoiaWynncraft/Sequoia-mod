package com.seqwawa.seq.chat;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.utils.TextRuns;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public final class NoticeLines {

    static final String TREE_GLYPH = "";

    static final String BAR_GLYPH = "";

    static final FontDescription NOTICE_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("seq", "notice"));

    private static final Style MARK_STYLE = Style.EMPTY.withFont(NOTICE_FONT).withBold(false).withObfuscated(false);

    private NoticeLines() {}

    public static void show(Notice notice) {
        Runnable display = () -> {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                BridgeLines.showSafely("Sequoia notice", () -> display(notice, line -> ChatMessages.show(player, line)));
            }
        };
        if (ClientThread.isCurrent()) {
            display.run();
        } else {
            ClientThread.execute(display);
        }
    }

    static void display(Notice notice, Consumer<Component> chat) {
        for (int index = 0; index < notice.lines().size(); index++) {
            Component body = notice.lines().get(index);
            MutableComponent line = index > 0 || BridgeLines.openBlock() == notice.topic()
                    ? laterLine(notice.topic(), body)
                    : openingLine(notice.topic(), body);
            BridgeLines.displayUndecorated(line, () -> chat.accept(line), notice.topic());
        }
    }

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

    static MutableComponent laterLine(NoticeTopic topic, Component body) {
        return withTopicMark(rail(topic), topic).append(body);
    }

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

    private static MutableComponent withTopicMark(Component prefix, NoticeTopic topic) {
        return Component.empty()
                .append(Component.literal(topic.lineMark()).withStyle(MARK_STYLE))
                .append(prefix);
    }

    static NoticeTopic topicOf(Component message) {
        if (message == null) {
            return null;
        }
        return TextRuns.<NoticeTopic>find(message, (style, text) -> {
            if (!NOTICE_FONT.equals(style.getFont())) {
                return Optional.empty();
            }
            for (NoticeTopic topic : NoticeTopic.values()) {
                if (text.contains(topic.lineMark())) {
                    return Optional.of(topic);
                }
            }
            return Optional.empty();
        }).orElse(null);
    }

    static Component railFor(Component message) {
        NoticeTopic topic = topicOf(message);
        return topic == null ? null : rail(topic);
    }
}
