package com.seqwawa.seq.dev;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * A guild chat line in the shape Wynncraft sends it, for the chat bridge rig's singleplayer world,
 * where there is no Wynncraft to send one.
 *
 * <p>The whole line is aqua and opens with the guild badge glyphs, which is how Wynntils'
 * {@code RecipientType.GUILD} tells guild chat apart ({@code ^§b(󏿼󏿿󏿾)}).
 * The speaker's name carries their account in its insertion, as Wynncraft's does for shift-click; a
 * nickname is italic, with the hover Wynncraft shows ({@code <nickname>'s real name is <account>}).
 * Without Wynncraft's resource pack the badge glyphs draw as nothing or as boxes.
 */
public final class WynncraftGuildChatLine {

    /** The first line of a guild message: the badge, between Wynncraft's negative-space glyphs. */
    static final String GUILD_BADGE = "󏿼󏿿󏿾";

    private WynncraftGuildChatLine() {}

    public static Component of(String account, String nickname, String message) {
        MutableComponent speaker;
        if (nickname == null || nickname.isBlank() || nickname.equals(account)) {
            speaker = Component.literal(account).withStyle(style -> style.withInsertion(account));
        } else {
            speaker = Component.literal(nickname)
                    .withStyle(style -> style.withItalic(true)
                            .withInsertion(account)
                            .withHoverEvent(new HoverEvent.ShowText(
                                    Component.literal(nickname + "'s real name is " + account))));
        }
        return Component.empty()
                .withStyle(ChatFormatting.AQUA)
                .append(Component.literal(GUILD_BADGE + " "))
                .append(speaker)
                .append(Component.literal(": " + message));
    }
}
