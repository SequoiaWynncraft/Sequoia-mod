package com.seqwawa.seq.chat;

import com.seqwawa.seq.images.EmoteLineView;
import com.seqwawa.seq.images.ImagePreviews;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.PrivateMessageGuildTagDecorator;
import com.seqwawa.seq.managers.PrivateMessageGuildTagView;
import com.seqwawa.seq.managers.WorldSwitchChatDecorator;
import com.seqwawa.seq.utils.ChatBridgeLineWrapping;
import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * What happens to a chat line on its way into the chat, in order: {@link #decorate}
 * as it is added, {@link #split} as it is laid out into visual lines. Every line takes
 * this path, since {@code addMessage(Component)} delegates to the hook that calls it,
 * so it also covers lines Wynntils has already reformatted (timestamps, nickname
 * rendering). Attribution stays at the packet hook in
 * {@link com.seqwawa.seq.managers.ChatManager}; styling stays here, because splitting
 * a name into gradient pieces before Wynntils runs would stop its nickname revealer
 * from finding the whole nickname.
 */
public final class ChatLines {

    private ChatLines() {}

    public static Component decorate(Component message) {
        Component ranked = message;
        if (!BridgeLines.isOwnLine(message)) {
            BridgeLines.endBlocks();
            ranked = GuildLineRewriter.decorateGuildChat(message);
        }
        return ImagePreviews.decorate(WorldSwitchChatDecorator.decorate(ranked));
    }

    public static List<FormattedCharSequence> split(
            GuiMessage message,
            Font font,
            int maxWidth,
            PrivateMessageGuildTagView guildTags,
            EmoteLineView emoteLines,
            Splitter split) {
        if (PrivateMessageGuildTagDecorator.isPrivateMessage(message.content())) {
            return guildTags.wrap(message, PrivateMessageGuildTagDecorator::decorate,
                    tagged -> split.split(
                            new GuiMessage(message.addedTime(), tagged, message.signature(), message.tag()),
                            font, maxWidth));
        }
        return emoteLines.track(message, railed(message, font, maxWidth, split),
                () -> railed(message, font, maxWidth, split));
    }

    private static List<FormattedCharSequence> railed(GuiMessage message, Font font, int maxWidth, Splitter split) {
        List<FormattedCharSequence> initialLines = split.split(message, font, maxWidth);
        if (initialLines.size() > 1 && BridgeLines.isReplyRow(message.content())) {
            Component cut = BridgeLines.cutReplyRow(message.content(), font, maxWidth);
            return List.of(split.split(new GuiMessage(message.addedTime(), cut, message.signature(), message.tag()),
                    font, maxWidth).getFirst());
        }
        Component continuationPrefix = BridgeLines.bridgeContinuationPrefixFor(message.content());
        if (continuationPrefix == null || initialLines.size() <= 1) {
            return initialLines;
        }

        Component content = GuildChatMarkers.withoutWrapBars(message.content());
        GuiMessage forLayout = content == message.content() ? message
                : new GuiMessage(message.addedTime(), content, message.signature(), message.tag());
        return ChatBridgeLineWrapping.wrapColoredBridgeMessage(
                initialLines, font, maxWidth, continuationPrefix, width -> split.split(forLayout, font, width));
    }

    @FunctionalInterface
    public interface Splitter {
        List<FormattedCharSequence> split(GuiMessage message, Font font, int maxWidth);
    }
}
