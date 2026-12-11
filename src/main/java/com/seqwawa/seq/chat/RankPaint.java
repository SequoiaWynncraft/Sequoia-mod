package com.seqwawa.seq.chat;

import com.seqwawa.seq.accessors.NotificationAccessor;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.integrations.WynntilsGuildRankAccess;
import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.managers.PrincessRankEasterEgg;
import com.seqwawa.seq.managers.SequoiaGuildMembership;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.model.SeqBadgeTier;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.SeqPalette;
import com.seqwawa.seq.utils.WynncraftTextShaderColor;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

/**
 * How a Sequoia rank looks: the glyph pill and its tooltip, names painted in the
 * member's colours, and insignia. Shared by guild chat, the bridge and nametags.
 */
public final class RankPaint {

    /** Used when the backend publishes no colour for a rank, e.g. Upper Strategist. */
    private static final TextColor FALLBACK_RANK_COLOR = SeqPalette.text(SeqPalette.RANK_FALLBACK);

    /**
     * The one colour every pill label is drawn in.
     * <p>
     * Labels used to be tinted with their own pill's colour and flipped between a light
     * and a dark grey depending on it, which left the palest and the most saturated
     * roles with a label barely separable from its background, and made one rank read
     * differently from one member to the next. A single dark tone, untinted, holds its
     * contrast across the pastels and mid brights Discord roles are actually set to.
     * It is deliberately short of pure black, which looks like a hole punched in the
     * pill at chat's glyph size.
     */
    static final TextColor PILL_LABEL_COLOR =
            RankGradientAnimation.markDecorationColor(SeqPalette.text(SeqPalette.PILL_LABEL));

    /** Insignia glyphs, in tier order; see {@code assets/seq/font/insignia.json}. */
    private static final FontDescription INSIGNIA_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "insignia"));

    private static final Map<SeqBadgeTier, String> INSIGNIA_GLYPHS = Map.of(
            SeqBadgeTier.BRONZE, "\uF8E0",
            SeqBadgeTier.SILVER, "\uF8E1",
            SeqBadgeTier.GOLD, "\uF8E2",
            SeqBadgeTier.DIAMOND, "\uF8E3");

    private static final Map<SeqBadgeTier, ChatFormatting> INSIGNIA_COLORS = Map.of(
            SeqBadgeTier.BRONZE, ChatFormatting.GOLD,
            SeqBadgeTier.SILVER, ChatFormatting.GRAY,
            SeqBadgeTier.GOLD, ChatFormatting.YELLOW,
            SeqBadgeTier.DIAMOND, ChatFormatting.AQUA);

    private RankPaint() {}

    /** Builds the glyph pill for {@code rank}, tooltipped with the rank it replaces. */
    static MutableComponent rankPill(RankPresentation rank, String replacedWynncraftRank) {
        return rankPill(rank, replacedWynncraftRank, FALLBACK_RANK_COLOR);
    }

    /** Rank pill whose role colour can return to the supplied source/default background. */
    static MutableComponent rankPill(
            RankPresentation rank, String replacedWynncraftRank, TextColor baseBackgroundColor) {
        MutableComponent pill = buildRankPill(rank, rank.pillLabel(), baseBackgroundColor);
        TextColor primary = colorFor(rank);
        MutableComponent tooltip = Component.literal("Sequoia rank: ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(rank.label()).withStyle(style -> style.withColor(primary)));
        if (replacedWynncraftRank != null && !replacedWynncraftRank.isBlank()) {
            tooltip.append(Component.literal("\nGuild rank: " + capitalize(replacedWynncraftRank))
                    .withStyle(style -> style.withColor(SeqPalette.TOOLTIP_DIM)));
        }
        return withTooltip(pill, tooltip);
    }

    /** In-game pill using either the Discord or Wynncraft rank label. */
    static MutableComponent rankPill(
            RankPresentation rank,
            String replacedWynncraftRank,
            TextColor baseBackgroundColor,
            String speakerUsername) {
        String inGameRank = replacedWynncraftRank == null || replacedWynncraftRank.isBlank()
                ? null
                : capitalize(replacedWynncraftRank);
        if (inGameRank == null && PrincessRankEasterEgg.isLocalSpeaker(speakerUsername)) {
            inGameRank = WynntilsGuildRankAccess.currentRankLabel();
        }
        boolean showDiscordRank = SeqClient.getShowDiscordRankPillsSetting() == null
                || SeqClient.getShowDiscordRankPillsSetting().getValue()
                || inGameRank == null;
        String pillLabel = showDiscordRank
                ? PrincessRankEasterEgg.pillLabel(rank.pillLabel(), speakerUsername)
                : inGameRank.toUpperCase(Locale.ROOT);
        MutableComponent pill = buildRankPill(rank, pillLabel, baseBackgroundColor);
        MutableComponent tooltip = showDiscordRank
                ? Component.literal("In-game rank: ")
                        .withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(inGameRank == null ? "Unknown" : inGameRank)
                                .withStyle(ChatFormatting.WHITE))
                : Component.literal("Sequoia rank: ")
                        .withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(rank.label()).withStyle(style -> style.withColor(colorFor(rank))));
        return withTooltip(pill, tooltip);
    }

    /** The bare glyph pill reading {@code pillLabel}, in the rank's colours; nametags use it too. */
    public static MutableComponent buildRankPill(
            RankPresentation rank, String pillLabel, TextColor baseBackgroundColor) {
        return NotificationAccessor.wynnPill(
                pillLabel,
                rampFor(rank),
                roleRampFor(rank),
                PILL_LABEL_COLOR,
                null,
                baseBackgroundColor);
    }

    private static MutableComponent withTooltip(MutableComponent pill, Component tooltip) {
        return pill.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(tooltip)));
    }

    /**
     * The member's colour stops, falling back to a neutral single colour when neither
     * they nor their role publishes any, so an uncoloured rank still renders a
     * readable pill.
     */
    static ColorRamp rampFor(RankPresentation rank) {
        return rank.colors().isEmpty() ? ColorRamp.of(FALLBACK_RANK_COLOR.getValue()) : rank.colors();
    }

    /** Shared progression-rank palette used while per-user colouring is disabled. */
    static ColorRamp roleRampFor(RankPresentation rank) {
        return rank.roleColors().isEmpty()
                ? ColorRamp.of(FALLBACK_RANK_COLOR.getValue())
                : rank.roleColors();
    }

    /**
     * A name painted across the member's complete role palette. Gradient colours are
     * minted through {@link RankGradientAnimation}, so the same render hook that moves
     * a rank pill moves the name with it. Solid names stay one component.
     */
    static MutableComponent colouredName(String name, RankPresentation rank, Style style) {
        return RankGradientAnimation.batchRegistrations(() -> colouredNameNow(name, rank, style));
    }

    private static MutableComponent colouredNameNow(String name, RankPresentation rank, Style style) {
        String text = name == null ? "" : name;
        Style baseStyle = style == null ? Style.EMPTY : style;
        ColorRamp displayRamp = rampFor(rank);
        ColorRamp roleRamp = roleRampFor(rank);
        if ((!displayRamp.isGradient() && !roleRamp.isGradient())
                || text.codePointCount(0, text.length()) <= 1) {
            TextColor color = RankGradientAnimation.colorAt(
                    displayRamp, roleRamp, 0d, RankGradientAnimation.Target.USERNAME, baseStyle.getColor());
            return Component.literal(text).withStyle(withRegisteredColor(baseStyle, color));
        }

        MutableComponent coloured = Component.empty();
        int codePointCount = text.codePointCount(0, text.length());
        int index = 0;
        for (int offset = 0; offset < text.length(); ) {
            int codePoint = text.codePointAt(offset);
            double position = (double) index / (codePointCount - 1);
            TextColor color = RankGradientAnimation.colorAt(
                    displayRamp,
                    roleRamp,
                    position,
                    RankGradientAnimation.Target.USERNAME,
                    baseStyle.getColor());
            coloured.append(Component.literal(new String(Character.toChars(codePoint)))
                    .withStyle(withRegisteredColor(baseStyle, color)));
            offset += Character.charCount(codePoint);
            index++;
        }
        return coloured;
    }

    static Component colouredName(Component name, RankPresentation rank, String username) {
        var fragments = ComponentTextEditor.flatten(name);
        return rebuild(recolourName(fragments, 0, ComponentTextEditor.textOf(fragments).length(), rank, username));
    }

    /** {@link #paintName} with the speaker's account stamped on as the shift-click insertion. */
    static List<ComponentTextEditor.Fragment> recolourName(
            List<ComponentTextEditor.Fragment> fragments,
            int start,
            int endExclusive,
            RankPresentation rank,
            String insertion) {
        return RankGradientAnimation.batchRegistrations(
                () -> paintName(fragments, start, endExclusive, rank, style -> style.withInsertion(insertion)));
    }

    /**
     * Paints {@code [start, endExclusive)} in the rank's name colours; {@code finish}
     * adds whatever else each painted style needs. A gradient is painted a code point
     * at a time, since a component leaf carries one colour; a solid rank keeps each
     * fragment whole.
     */
    public static List<ComponentTextEditor.Fragment> paintName(
            List<ComponentTextEditor.Fragment> fragments,
            int start,
            int endExclusive,
            RankPresentation rank,
            UnaryOperator<Style> finish) {
        ColorRamp displayRamp = rampFor(rank);
        ColorRamp roleRamp = roleRampFor(rank);
        if (!displayRamp.isGradient() && !roleRamp.isGradient()) {
            return ComponentTextEditor.restyleRange(
                    fragments,
                    start,
                    endExclusive,
                    style -> finish.apply(withRegisteredColor(
                            style,
                            RankGradientAnimation.colorAt(
                                    displayRamp, roleRamp, 0d, RankGradientAnimation.Target.USERNAME, style.getColor()))));
        }
        return ComponentTextEditor.restyleRangeByPosition(
                fragments,
                start,
                endExclusive,
                (style, position) -> finish.apply(withRegisteredColor(
                        style,
                        RankGradientAnimation.colorAt(
                                displayRamp,
                                roleRamp,
                                position,
                                RankGradientAnimation.Target.USERNAME,
                                style.getColor()))));
    }

    /**
     * Keeps the freshly registered colour instance even when its RGB value matches
     * the source style. {@link Style#withColor(TextColor)} otherwise returns the
     * source style unchanged, which drops the identity used to animate that glyph.
     */
    static Style withRegisteredColor(Style style, TextColor color) {
        return style.withColor((TextColor) null).withColor(color);
    }

    /**
     * The primary colour for a rank, used by solid names and places such as tooltips
     * where splitting the text into independently coloured glyphs would be distracting.
     */
    static TextColor colorFor(RankPresentation rank) {
        return WynncraftTextShaderColor.safeTextColor(rampFor(rank).first());
    }

    /** Reassembles edited fragments without dropping any non-colour style metadata. */
    static MutableComponent rebuild(List<ComponentTextEditor.Fragment> fragments) {
        MutableComponent result = Component.empty();
        for (ComponentTextEditor.Fragment fragment : fragments) {
            result.append(Component.literal(fragment.text()).withStyle(fragment.style()));
        }
        return result;
    }

    /**
     * Inserts the member's insignia just behind their name, after the nick reveal and
     * before the {@code ':'}, or returns the fragments unchanged when they hold none.
     * The caller passes the separator index it already resolved: searching for one
     * here would have to skip the rank badge, and any glyph inside the message body
     * would throw that search off.
     */
    static List<ComponentTextEditor.Fragment> insertInsignia(
            List<ComponentTextEditor.Fragment> fragments, int colonIndex, String username) {
        if (!insigniaShown() || colonIndex < 0) {
            return fragments;
        }
        SeqBadgeTier tier = insigniaOf(username);
        if (tier == null || !INSIGNIA_GLYPHS.containsKey(tier)) {
            return fragments;
        }

        return ComponentTextEditor.insertAt(fragments, colonIndex, insigniaBadge(tier));
    }

    /** A spaced insignia glyph with its tooltip, shared by guild chat and the bridge. */
    static MutableComponent insigniaBadge(SeqBadgeTier tier) {
        MutableComponent tooltip = Component.literal("Sequoia insignia: ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(insigniaName(tier)).withStyle(INSIGNIA_COLORS.get(tier)));
        return Component.empty()
                .append(Component.literal(" "))
                .append(Component.literal(INSIGNIA_GLYPHS.get(tier))
                        .withStyle(style ->
                                style.withFont(INSIGNIA_FONT).withHoverEvent(new HoverEvent.ShowText(tooltip))));
    }

    static MutableComponent guildInsignia(String username) {
        SeqBadgeTier tier = insigniaShown() && SequoiaGuildMembership.getInstance().isMember(username)
                ? insigniaOf(username) : null;
        return tier == null ? null : insigniaBadge(tier);
    }

    /**
     * Insignia of a bridge sender, or {@code null} when they hold none or the setting
     * is off. Guild chat gets the same check from {@link GuildLineRewriter#decorateGuildChat(Component)},
     * which returns early; the bridge builds its line itself and so must check here.
     */
    static MutableComponent bridgeInsignia(String senderName, String discordId) {
        try {
            // The lookup is a lambda so the roster is not even touched when the
            // setting is off; the gate lives in the overload below.
            return bridgeInsignia(
                    senderName, name -> DiscordRankService.getInstance().insigniaForBridgeSender(name, discordId));
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    /** Insignia core, parameterised on the lookup so the setting gate stays testable. */
    static MutableComponent bridgeInsignia(String senderName, Function<String, SeqBadgeTier> insigniaLookup) {
        if (!insigniaShown()) {
            return null;
        }
        SeqBadgeTier tier = insigniaLookup.apply(senderName);
        return tier == null ? null : insigniaBadge(tier);
    }

    /** Title case, so the tooltip reads "Diamond" rather than the enum name. */
    private static String insigniaName(SeqBadgeTier tier) {
        String name = tier.name();
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    /** The member's insignia tier, or {@code null} when the service is unavailable. */
    private static SeqBadgeTier insigniaOf(String username) {
        try {
            return DiscordRankService.getInstance().insigniaForMinecraftUsername(username);
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    static boolean ranksShown() {
        return SeqClient.getShowDiscordRanksSetting() != null
                && SeqClient.getShowDiscordRanksSetting().getValue();
    }

    /** Chat insignias are independently optional beneath Discord rank decoration. */
    static boolean insigniaShown() {
        return ranksShown()
                && (SeqClient.getShowChatInsigniasSetting() == null
                        || SeqClient.getShowChatInsigniasSetting().getValue());
    }

    private static String capitalize(String value) {
        return value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1).toLowerCase(Locale.ROOT);
    }
}
