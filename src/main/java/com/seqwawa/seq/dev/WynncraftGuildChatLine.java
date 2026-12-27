package com.seqwawa.seq.dev;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public final class WynncraftGuildChatLine {

    static final FontDescription MARKER_FONT =
            new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix"));

    static final FontDescription BADGE_FONT =
            new FontDescription.Resource(Identifier.withDefaultNamespace("banner/pill"));

    static final String GUILD_ARROW = codepoints(0xCFFFC, 0xE006, 0xCFFFF, 0xE002, 0xCFFFE);

    static final String GUILD_BAR = codepoints(0xCFFFC, 0xE001, 0xD0006);

    static final String RANK = "captain";

    private static final int CAPTAIN_SHADOW_ADVANCE = 0xCFFD6;

    private WynncraftGuildChatLine() {}

    public static Component of(String account, String nickname, String message) {
        return of(account, nickname, message, false);
    }

    public static Component of(String account, String nickname, String message, boolean continuesRun) {
        MutableComponent speaker;
        if (nickname == null || nickname.isBlank() || nickname.equals(account)) {
            speaker = Component.literal(account + ":");
        } else {
            speaker = Component.literal("")
                    .append(Component.literal(nickname).withStyle(style -> style.withItalic(true)
                            .withHoverEvent(new HoverEvent.ShowText(
                                    Component.literal(nickname + "'s real name is " + account)))))
                    .append(Component.literal(":"));
        }
        return Component.literal("")
                .withStyle(ChatFormatting.AQUA)
                .append(Component.literal(continuesRun ? GUILD_BAR : GUILD_ARROW)
                        .withStyle(Style.EMPTY.withFont(MARKER_FONT)))
                .append(Component.literal(" "))
                .append(captainBadge())
                .append(Component.literal(" "))
                .append(speaker.withStyle(style -> style.withColor(ChatFormatting.DARK_AQUA).withInsertion(account)))
                .append(Component.literal(" " + message));
    }

    public static Component joined(String account) {
        return Component.literal("")
                .withStyle(ChatFormatting.AQUA)
                .append(Component.literal(GUILD_ARROW).withStyle(Style.EMPTY.withFont(MARKER_FONT)))
                .append(Component.literal(" " + account + " has joined the guild, say hello!"));
    }

    static MutableComponent captainBadge() {
        StringBuilder letters = new StringBuilder().appendCodePoint(0xE060);
        RANK.codePoints().forEach(letter -> letters.appendCodePoint(0xCFFFF).appendCodePoint(0xE030 + letter - 'a'));
        letters.appendCodePoint(0xCFFFF).appendCodePoint(0xE062).appendCodePoint(CAPTAIN_SHADOW_ADVANCE);
        StringBuilder shadow = new StringBuilder();
        RANK.codePoints().forEach(letter -> shadow.appendCodePoint(0xE000 + letter - 'a'));
        shadow.appendCodePoint(0xD0002);
        return Component.literal(letters.toString())
                .withStyle(Style.EMPTY.withFont(BADGE_FONT).withoutShadow())
                .append(Component.literal(shadow.toString()).withStyle(Style.EMPTY.withColor(0x000000)));
    }

    private static String codepoints(int... codepoints) {
        return new String(codepoints, 0, codepoints.length);
    }
}
