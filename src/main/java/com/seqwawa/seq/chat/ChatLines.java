package com.seqwawa.seq.chat;

import com.seqwawa.seq.images.ImagePreviews;
import com.seqwawa.seq.managers.WorldSwitchChatDecorator;
import net.minecraft.network.chat.Component;

/**
 * What happens to a chat line on its way into the chat, in order. Every line takes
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
}
