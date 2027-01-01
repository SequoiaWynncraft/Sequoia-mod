package com.seqwawa.seq.chat;

import com.seqwawa.seq.images.DiscordEmotes;
import com.seqwawa.seq.images.EmoteLineView;
import com.seqwawa.seq.images.ImagePreviews;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.PrivateMessageGuildTagDecorator;
import com.seqwawa.seq.managers.PrivateMessageGuildTagView;
import com.seqwawa.seq.managers.WorldSwitchChatDecorator;
import com.seqwawa.seq.ui.HudLayout;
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
        return HudLayout.decorate(ImagePreviews.decorate(WorldSwitchChatDecorator.decorate(ranked)));
    }

    public static List<FormattedCharSequence> split(
            GuiMessage message,
            Font font,
            int maxWidth,
            PrivateMessageGuildTagView guildTags,
            EmoteLineView emoteLines,
            Splitter split) {
        NicknameReveal reveal = NicknameReveal.forMessage(message);
        if (PrivateMessageGuildTagDecorator.isPrivateMessage(message.content())) {
            return guildTags.wrap(message, PrivateMessageGuildTagDecorator::decorate,
                    tagged -> split.split(reveal.layout(message, tagged), font, maxWidth));
        }
        GuiMessage layout = reveal.layout(message, message.content());
        return emoteLines.track(message, railed(layout, font, maxWidth, split),
                () -> railed(layout, font, maxWidth, split));
    }

    private static List<FormattedCharSequence> railed(GuiMessage message, Font font, int maxWidth, Splitter split) {
        Component layout = DiscordEmotes.stickerLayout(message.content(), maxWidth);
        if (layout != message.content()) message = ChatMessages.withContent(message, layout);
        List<FormattedCharSequence> initialLines = split.split(message, font, maxWidth);
        if (initialLines.size() > 1 && BridgeLines.isReplyRow(message.content())) {
            Component cut = BridgeLines.cutReplyRow(message.content(), font, maxWidth);
            return List.of(split.split(ChatMessages.withContent(message, cut), font, maxWidth).getFirst());
        }
        Component continuationPrefix = BridgeLines.bridgeContinuationPrefixFor(message.content());
        if (continuationPrefix == null || initialLines.size() <= 1) {
            return initialLines;
        }

        Component content = GuildChatMarkers.withoutWrapBars(message.content());
        GuiMessage forLayout = content == message.content() ? message
                : ChatMessages.withContent(message, content);
        return ChatBridgeLineWrapping.wrapColoredBridgeMessage(
                initialLines, font, maxWidth, continuationPrefix, width -> split.split(forLayout, font, width));
    }

    @FunctionalInterface
    public interface Splitter {
        List<FormattedCharSequence> split(GuiMessage message, Font font, int maxWidth);
    }
}
