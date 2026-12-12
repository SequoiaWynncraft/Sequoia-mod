package com.seqwawa.seq.chat;

import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.model.DiscordMention;
import com.seqwawa.seq.utils.ComponentTextEditor;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

/** Discord tags keep their original text. Only a verified link to this player receives the gold highlight. */
final class MentionStyle {
    static final int MENTION = 0xC4C9FF;
    static final int DIRECT = 0xFFDA80;

    private MentionStyle() {}

    static Component decorate(Component line, int bodyStart, int length, List<DiscordMention> mentions, String player) {
        int offset = line.getString().length() - length - bodyStart;
        var fragments = ComponentTextEditor.flatten(line);
        for (var tag : mentions) {
            if (tag.start() < bodyStart || tag.end() > bodyStart + length) continue;
            String account = tag.role() ? null : DiscordRankService.getInstance().minecraftNameForDiscordId(tag.id());
            fragments = ComponentTextEditor.restyleRange(fragments, offset + tag.start(), offset + tag.end(),
                    style -> highlight(style, tag, account, player));
        }
        return ComponentTextEditor.toComponent(fragments);
    }

    static Style highlight(Style style, DiscordMention tag, String account, String player) {
        boolean direct = account != null && account.equalsIgnoreCase(player);
        int color = direct ? DIRECT : MENTION;
        var tooltip = Component.literal("@" + tag.name()).withColor(color);
        if (tag.role()) {
            tooltip.append(Component.literal("\nDiscord role").withStyle(ChatFormatting.GRAY));
        } else if (account != null) {
            tooltip.append(Component.literal(direct ? "\nMentioned you" : "\nMinecraft · " + account)
                    .withStyle(ChatFormatting.GRAY));
            tooltip.append(Component.literal("\nShift-click to insert @" + account).withStyle(ChatFormatting.GRAY));
            style = style.withInsertion("@" + account);
        }
        return style.withColor(color).withBold(direct).withHoverEvent(new HoverEvent.ShowText(tooltip));
    }
}
