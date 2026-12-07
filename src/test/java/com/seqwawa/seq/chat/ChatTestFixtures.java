package com.seqwawa.seq.chat;



import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.DiscordRank;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import com.seqwawa.seq.managers.DiscordRankService;

/** Ranks, recorded chat lines and settings shared by the chat tests. */
final class ChatTestFixtures {

    private ChatTestFixtures() {}

    static final RankPresentation SAPLING = presentation("rank.sapling", "Sapling", 88, 0x4CB4FA);

    static final RankPresentation DRUID = presentation("rank.druid", "Druid", 92, 0xD7BCEA);

    static final Map<String, RankPresentation> RANKS =
            Map.of("arcleretour", SAPLING, "pat_crafter07", DRUID);

    /** Wynncraft's guild chat aqua. */
    static final int GUILD_AQUA = 0x55FFFF;

    static final int DARK_AQUA = 0x00AAAA;

    // Shapes taken from a real guild line (latest.log): Wynncraft draws the guild
    // icon in one font, the rank badge in another, and the text in the default one.
    // The icon mixes supplementary-plane and BMP glyphs, so only the font tells the
    // two decorations apart.
    static final FontDescription ICON_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("wynncraft", "cp"));

    static final FontDescription BADGE_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("wynncraft", "bp"));

    static final String ICON_GLYPHS = "\uDAFF\uDFFC\uE01E\uDBFF\uDFFF\uE002";

    static final String BADGE_GEOMETRY = "\uE001 \uE002\uE003";

    static final String LEGACY_RED = "\u00A7c";

    static final String LEGACY_RESET = "\u00A7f";

    static void withSettings(boolean ranks, boolean insignia, Runnable body) {
        Setting.BooleanSetting previousRanks = SeqClient.showDiscordRanksSetting;
        Setting.BooleanSetting previousInsignia = SeqClient.showChatInsigniasSetting;
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", ranks);
            SeqClient.showChatInsigniasSetting =
                    new Setting.BooleanSetting("show_chat_insignias", "chat", insignia);
            body.run();
        } finally {
            SeqClient.showDiscordRanksSetting = previousRanks;
            SeqClient.showChatInsigniasSetting = previousInsignia;
        }
    }

    /** A rank with the colours already resolved for the member, as the service returns it. */
    static RankPresentation presentation(String key, String label, int position, int... colors) {
        return new RankPresentation(
                new DiscordRank(key, label, position),
                ColorRamp.of(Arrays.stream(colors).boxed().toList()));
    }

    /** Mirrors {@code DiscordRankService}, which indexes members under lowercase names. */
    static RankPresentation lookup(String username) {
        return RANKS.get(username.toLowerCase(Locale.ROOT));
    }

    /**
     * A guild line shaped like the real thing, per {@code latest.log}: timestamp, the
     * guild icon in its own font, badge geometry and letters in the badge font, then
     * the speaker with the nick reveal appended as a legacy {@code §c} run.
     */
    static Component wynncraftGuildLine(String rank, String nick, String username, String body) {
        return Component.empty()
                .append(Component.literal("[19:25:32] "))
                .append(Component.literal(ICON_GLYPHS).withStyle(Style.EMPTY.withFont(ICON_FONT)))
                .append(Component.literal(" "))
                .append(Component.literal(BADGE_GEOMETRY).withStyle(Style.EMPTY.withFont(BADGE_FONT)))
                .append(Component.literal(WynnPillGlyphs.encodePlainPill(rank))
                        .withStyle(Style.EMPTY.withFont(BADGE_FONT).withColor(0x000000)))
                .append(Component.literal(" "))
                .append(Component.literal(nick + LEGACY_RED + "(" + username + ")" + LEGACY_RESET)
                        .withStyle(Style.EMPTY.withColor(DARK_AQUA).withInsertion(username)))
                .append(Component.literal(":").withStyle(Style.EMPTY.withColor(DARK_AQUA)))
                .append(Component.literal(" " + body).withStyle(Style.EMPTY.withColor(GUILD_AQUA)));
    }

    /** Mirrors a Wynntils-rendered guild line: timestamp, rank pill, speaker, message. */
    static Component guildLine(String rank, String displayedName, String insertion, String body) {
        Style nameStyle = insertion == null ? Style.EMPTY : Style.EMPTY.withInsertion(insertion);
        return Component.empty()
                .append(Component.literal("[09:33:28] "))
                .append(Component.literal(WynnPillGlyphs.encodePlainPill(rank) + " "))
                .append(Component.literal(displayedName).withStyle(nameStyle))
                .append(Component.literal(": " + body));
    }

    static String hoverText(Component component) {
        return ComponentTextEditor.flatten(component).stream()
                .map(fragment -> fragment.style().getHoverEvent())
                .filter(HoverEvent.ShowText.class::isInstance)
                .map(HoverEvent.ShowText.class::cast)
                .map(event -> event.value().getString())
                .findFirst()
                .orElse(null);
    }

    /**
     * Colours of the pill's background blocks, one per glyph, in order. The corners
     * are excluded: they carry the end stops and would mask a flat middle.
     */
    static List<Integer> pillBackgroundColors(Component pill) {
        return ComponentTextEditor.flatten(pill).stream()
                .filter(fragment -> fragment.text().indexOf(WynnPillGlyphs.BACKGROUND) >= 0)
                .map(fragment -> fragment.style().getColor().getValue())
                .toList();
    }

    static List<Integer> renderedPillBackgroundColors(Component pill) {
        return ComponentTextEditor.flatten(pill).stream()
                .filter(fragment -> fragment.text().indexOf(WynnPillGlyphs.BACKGROUND) >= 0)
                .map(fragment -> RankGradientAnimation.animate(fragment.style().getColor()))
                .map(TextColor::getValue)
                .toList();
    }
}
