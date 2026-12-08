package com.seqwawa.seq.dev;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * A guild chat line in the shape Wynncraft sends it, for the chat bridge rig's singleplayer world,
 * where there is no Wynncraft to send one.
 *
 * <p>The line has the tree Wynncraft sends: an empty aqua root whose children are the marker, a
 * space, the badge, a space, the speaker in dark aqua with the colon inside it, and the message
 * after a space. It opens with Wynncraft's guild marker in the {@code chat/prefix} font of
 * Wynncraft's resource pack: the guild crest and arrow on the first line of a run of guild messages,
 * the bar on the lines that follow it. Wynntils' {@code RecipientType.GUILD} matches both
 * ({@code ^§b((󏿼󏿿󏿾)|(󏿼󐀆))}). Then the speaker's guild rank badge, in the two-layer
 * {@code banner/pill} form Wynncraft draws today (letters, then their shadow), and the speaker. The
 * speaker's name carries their account in its insertion, as Wynncraft's does for shift-click; a
 * nickname is italic, with the hover Wynncraft shows ({@code <nickname>'s real name is <account>}).
 *
 * <p>With Wynncraft's resource pack loaded, the marker and badge draw as they do on Wynncraft;
 * without it they draw as boxes. The badge keeps the line's aqua: the colour Wynncraft gives it is
 * not known here.
 */
public final class WynncraftGuildChatLine {

    static final FontDescription MARKER_FONT =
            new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix"));

    static final FontDescription BADGE_FONT =
            new FontDescription.Resource(Identifier.withDefaultNamespace("banner/pill"));

    /** First line of a run: negative space, the guild crest, negative space, the arrow, negative space. */
    static final String GUILD_ARROW = codepoints(0xCFFFC, 0xE006, 0xCFFFF, 0xE002, 0xCFFFE);

    /** Later lines of a run: negative space, the bar, space. */
    static final String GUILD_BAR = codepoints(0xCFFFC, 0xE001, 0xD0006);

    /** The rank every rig speaker holds. */
    static final String RANK = "captain";

    /** Advance Wynncraft puts between a "captain" badge's letters and their shadow layer. */
    private static final int CAPTAIN_SHADOW_ADVANCE = 0xCFFD6;

    private WynncraftGuildChatLine() {}

    /** The first guild line of a run, which carries the crest and arrow. */
    public static Component of(String account, String nickname, String message) {
        return of(account, nickname, message, false);
    }

    /** A guild line; {@code continuesRun} gives it the bar Wynncraft draws under the previous guild line. */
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

    /**
     * Wynncraft's two-layer badge: corners and letters joined by negative space, then, as the
     * badge's one child and in black, the letters' shadow layer.
     */
    static MutableComponent captainBadge() {
        StringBuilder letters = new StringBuilder().appendCodePoint(0xE060);
        RANK.codePoints().forEach(letter -> letters.appendCodePoint(0xCFFFF).appendCodePoint(0xE030 + letter - 'a'));
        letters.appendCodePoint(0xCFFFF).appendCodePoint(0xE062).appendCodePoint(CAPTAIN_SHADOW_ADVANCE);
        StringBuilder shadow = new StringBuilder();
        RANK.codePoints().forEach(letter -> shadow.appendCodePoint(0xE000 + letter - 'a'));
        shadow.appendCodePoint(0xD0002);
        // Without Minecraft's text shadow, as Wynncraft draws its pills: with it, every letter's
        // shadow lands on the black layer and the label smears.
        return Component.literal(letters.toString())
                .withStyle(Style.EMPTY.withFont(BADGE_FONT).withoutShadow())
                .append(Component.literal(shadow.toString()).withStyle(Style.EMPTY.withColor(0x000000)));
    }

    private static String codepoints(int... codepoints) {
        return new String(codepoints, 0, codepoints.length);
    }
}
