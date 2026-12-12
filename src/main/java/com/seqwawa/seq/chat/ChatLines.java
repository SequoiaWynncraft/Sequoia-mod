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

    /**
     * The line as chat should store it.
     * <ol>
     *   <li>A line {@link BridgeLines} built is left as it is. Any other line ends the
     *       current bridge and relay blocks, and gets its rank: a guild line its Discord
     *       rank pill, a party line its speaker's colour.</li>
     *   <li>World names become {@code /switch} links. This runs after the rank, which
     *       rebuilds a guild line around the pill it inserts; linking only restyles, so
     *       it survives. It is not limited to guild chat, so a world named on the bridge
     *       or in a shared bomb list is clickable too.</li>
     *   <li>Media links become {@code [View Image]}.</li>
     * </ol>
     */
    public static Component decorate(Component message) {
        Component ranked = message;
        if (!BridgeLines.isOwnLine(message)) {
            BridgeLines.endBlocks();
            ranked = GuildLineRewriter.decorateGuildChat(message);
        }
        return ImagePreviews.decorate(WorldSwitchChatDecorator.decorate(ranked));
    }

    /**
     * The visual lines of {@code message}, laid out at {@code maxWidth}. Every split goes
     * through {@code split}, the call being wrapped, so another mod wrapping the same call
     * still applies to the lines made here.
     * <ul>
     *   <li>A private message gets the other player's guild tag before it is split.</li>
     *   <li>Otherwise a bridge or relay line keeps room for its rail, and every line
     *       Minecraft wraps off it gets the rail. A reply row stays one row instead, cut
     *       with an ellipsis to the width. A line holding Discord emotes is noted, with
     *       how to lay it out again for when an emote's image arrives.</li>
     * </ul>
     *
     * @param guildTags this chat's private messages, retagged in place when a tag arrives
     * @param emoteLines this chat's lines holding emotes, laid out again in place
     */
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

        // A server-wrapped guild message already carries a bar after each newline. Remove those
        // only for layout: the wrapper reserves the space and supplies one bar on every later row.
        Component content = GuildChatMarkers.withoutWrapBars(message.content());
        GuiMessage forLayout = content == message.content() ? message
                : new GuiMessage(message.addedTime(), content, message.signature(), message.tag());
        return ChatBridgeLineWrapping.wrapColoredBridgeMessage(
                initialLines, font, maxWidth, continuationPrefix, width -> split.split(forLayout, font, width));
    }

    /** {@code GuiMessage.splitLines}, as the game, or a mod wrapping it, runs it. */
    @FunctionalInterface
    public interface Splitter {
        List<FormattedCharSequence> split(GuiMessage message, Font font, int maxWidth);
    }
}
