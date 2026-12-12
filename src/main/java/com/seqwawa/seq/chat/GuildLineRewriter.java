package com.seqwawa.seq.chat;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.PacketNameResolver;
import com.seqwawa.seq.managers.SequoiaGuildMembership;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.PacketTextNormalizer;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

public final class GuildLineRewriter {

    private static final List<String> WYNNCRAFT_GUILD_RANKS =
            List.of("strategist", "recruiter", "recruit", "captain", "chief", "owner");

    static final int GUILD_CHAT_COLOR = 0x55FFFF;

    private static final int GUILD_SPEAKER_COLOR = 0x00AAAA;

    private static final int PARTY_CHAT_COLOR = 0xFFFF55;

    private static final String PARTY_MARKER_GLYPHS =
            "\uDAFF\uDFFC\uE005\uDBFF\uDFFF\uE002\uDBFF\uDFFE";

    private static final char LEGACY_FORMATTING_PREFIX = '§';

    private static volatile boolean debug;

    private GuildLineRewriter() {}

    static Component decorateGuildChat(Component message) {
        return RankGradientAnimation.batchRegistrations(() -> decorateGuildChatNow(message));
    }

    private static Component decorateGuildChatNow(Component message) {
        if (message == null) {
            return null;
        }

        Component decorated = message;
        boolean guildCandidate = WynnPillGlyphs.containsPill(message.getString());
        boolean knownGuildRank = guildCandidate && hasKnownGuildRankPill(message);
        boolean partyCandidate = isPartyChatCandidate(message);
        if (knownGuildRank && !partyCandidate) {
            observeMarkers(message);
        }
        if (RankPaint.ranksShown() && (guildCandidate || partyCandidate)) {
            DiscordRankService service = DiscordRankService.getInstance();
            if (!service.hasRanks()) {
                logInspection(message, "no linked ranks loaded yet");
            } else {
                try {
                    decorated = decorateSupportedChat(
                            message,
                            service::presentationForVerifiedMinecraftUsername,
                            service::presentationForVerifiedMinecraftUsername,
                            guildCandidate,
                            partyCandidate,
                            SequoiaGuildMembership.getInstance()::isMember);
                    logInspection(
                            message,
                            decorated == message
                                    ? "no supported chat speaker or unlinked speaker"
                                    : "rewritten");
                } catch (RuntimeException exception) {
                    SeqClient.LOGGER.debug("[DiscordRanks] Failed to decorate chat line.", exception);
                }
            }
        }
        return knownGuildRank ? recolourGuildMessageText(decorated, inGameGuildChatTextColor()) : decorated;
    }

    static Component decorateSupportedChat(
            Component message,
            Function<String, RankPresentation> rankLookup,
            boolean guildCandidate,
            boolean partyCandidate) {
        return decorateSupportedChat(message, rankLookup, rankLookup, guildCandidate, partyCandidate, username -> true);
    }

    static Component decorateSupportedChat(
            Component message,
            Function<String, RankPresentation> guildRankLookup,
            Function<String, RankPresentation> partyRankLookup,
            boolean guildCandidate,
            boolean partyCandidate,
            Predicate<String> sequoiaMember) {
        if (partyCandidate) {
            return partyChatColoringEnabled() ? decoratePartyChat(message, partyRankLookup) : message;
        }
        return guildCandidate
                ? decorateGuildChat(message, username -> guildRank(username, guildRankLookup, sequoiaMember))
                : message;
    }

    static RankPresentation guildRank(
            String username, Function<String, RankPresentation> rankLookup, Predicate<String> sequoiaMember) {
        return sequoiaMember.test(username) ? rankLookup.apply(username) : null;
    }

    static boolean partyChatColoringEnabled() {
        return SeqClient.getColorPartyChatSetting() == null
                || SeqClient.getColorPartyChatSetting().getValue();
    }

    static Component decorateGuildChat(Component message, Function<String, RankPresentation> rankLookup) {
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(message);
        String text = ComponentTextEditor.textOf(fragments);

        for (WynnPillGlyphs.Pill pill : WynnPillGlyphs.findPills(text)) {
            String guildRank = guildRankOf(pill.label());
            if (guildRank == null) {
                continue;
            }

            Component rewritten = replaceBadge(message, fragments, text, pill, rankLookup, guildRank);
            if (rewritten != null) {
                return rewritten;
            }
        }

        return message;
    }

    static Component decoratePartyChat(Component message, Function<String, RankPresentation> rankLookup) {
        if (message == null) {
            return null;
        }

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(message);
        String text = ComponentTextEditor.textOf(fragments);
        int nameStart = partySpeakerStart(fragments, text);
        if (nameStart < 0) {
            return message;
        }

        Speaker speaker = resolveSpeaker(message, rankLookup, fragments, text, nameStart);
        if (speaker == null) {
            return message;
        }

        int colonIndex = text.indexOf(':', nameStart);
        int nameEnd = speaker.wholeDisplayName()
                ? colonIndex
                : speakerNameEnd(fragments, text, nameStart, colonIndex, speaker.username());
        List<ComponentTextEditor.Fragment> recoloured =
                RankPaint.recolourName(fragments, nameStart, nameEnd, speaker.rank(), speaker.username());
        return RankPaint.rebuild(recoloured);
    }

    private static int partySpeakerStart(List<ComponentTextEditor.Fragment> fragments, String text) {
        int primaryMarker = text.indexOf(PARTY_MARKER_GLYPHS);
        if (primaryMarker >= 0) {
            int start = decorationEnd(text, primaryMarker, text.length());
            return start < text.length() ? start : -1;
        }

        int cursor = 0;
        for (ComponentTextEditor.Fragment fragment : fragments) {
            TextColor color = fragment.style().getColor();
            int fragmentEnd = cursor + fragment.text().length();
            if (color != null && color.getValue() == PARTY_CHAT_COLOR) {
                for (int index = cursor; index < fragmentEnd; ) {
                    int codePoint = text.codePointAt(index);
                    if (isDecoration(codePoint)) {
                        int start = decorationEnd(text, index, text.length());
                        return start < text.length() ? start : -1;
                    }
                    index += Character.charCount(codePoint);
                }
            }
            cursor = fragmentEnd;
        }
        return -1;
    }

    static boolean isPartyChatCandidate(Component message) {
        if (message.getString().contains(PARTY_MARKER_GLYPHS)) {
            return true;
        }
        return message.visit((style, text) -> {
            TextColor color = style.getColor();
            boolean yellowMarker = color != null
                    && color.getValue() == PARTY_CHAT_COLOR
                    && text.codePoints().anyMatch(GuildLineRewriter::isDecoration);
            return yellowMarker
                    ? Optional.of(true)
                    : Optional.empty();
        }, Style.EMPTY).orElse(false);
    }

    static void observeMarkers(Component message) {
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(message);
        String text = ComponentTextEditor.textOf(fragments);
        for (WynnPillGlyphs.Pill pill : WynnPillGlyphs.findPills(text)) {
            if (guildRankOf(pill.label()) != null && text.indexOf(':', pill.endExclusive()) >= 0) {
                GuildChatMarkers.observe(fragments, decorationStart(fragments, text, pill.start()));
                return;
            }
        }
    }

    private static Component replaceBadge(
            Component message,
            List<ComponentTextEditor.Fragment> fragments,
            String text,
            WynnPillGlyphs.Pill badge,
            Function<String, RankPresentation> rankLookup,
            String replacedGuildRank) {
        int colonIndex = text.indexOf(':', badge.endExclusive());
        if (colonIndex < 0) {
            return null;
        }
        Speaker speaker = resolveSpeaker(message, rankLookup, fragments, text, badge.endExclusive());
        if (speaker == null) {
            return null;
        }
        RankPresentation rank = speaker.rank();

        int start = decorationStart(fragments, text, badge.start());
        int end = decorationEnd(text, badge.endExclusive(), colonIndex);

        int nameEnd = speaker.wholeDisplayName()
                ? colonIndex
                : speakerNameEnd(fragments, text, end, colonIndex, speaker.username());
        String speakerName = speaker.username();
        List<ComponentTextEditor.Fragment> recoloured = RankPaint.recolourName(
                fragments, end, nameEnd, rank, speakerName);

        // The pill keeps the default font on purpose: Wynncraft's badge uses a font of
        // its own in which these glyphs mean nothing, so inheriting it collapses the
        // pill to no width and drags the rest of the line left.
        MutableComponent replacement = Component.empty()
                .append(RankPaint.rankPill(rank, replacedGuildRank, inGameGuildChatTextColor(), speaker.username()))
                .append(Component.literal(" "));
        List<ComponentTextEditor.Fragment> withBadge =
                RankPaint.insertInsignia(recoloured, colonIndex, speaker.username());
        return ComponentTextEditor.replaceRange(withBadge, start, end, replacement);
    }

    static int speakerNameEnd(
            List<ComponentTextEditor.Fragment> fragments,
            String text,
            int nameStart,
            int colonIndex,
            String username) {
        if (username == null || username.isBlank()) {
            return colonIndex;
        }
        String region = text.substring(nameStart, colonIndex);
        if (region.strip().equalsIgnoreCase(username)) {
            return colonIndex;
        }

        int legacyCode = region.indexOf(LEGACY_FORMATTING_PREFIX);
        if (legacyCode >= 0) {
            return nameStart + legacyCode;
        }

        if (region.indexOf('/') >= 0) {
            return colonIndex;
        }

        Matcher accountName = Pattern.compile(
                        "(?<![a-zA-Z0-9_])" + Pattern.quote(username) + "(?![a-zA-Z0-9_])",
                        Pattern.CASE_INSENSITIVE)
                .matcher(region);
        if (!accountName.find()) {
            return colonIndex;
        }
        int accountNameStart = nameStart + accountName.start();

        int cursor = 0;
        for (ComponentTextEditor.Fragment fragment : fragments) {
            int fragmentStart = cursor;
            cursor += fragment.text().length();
            if (cursor <= nameStart || fragmentStart >= colonIndex) {
                continue;
            }
            if (accountNameStart < fragmentStart || accountNameStart >= cursor) {
                continue;
            }
            return fragment.text().strip().equalsIgnoreCase(username)
                    ? Math.min(colonIndex, cursor)
                    : Math.max(nameStart, fragmentStart);
        }
        return colonIndex;
    }

    static int decorationStart(List<ComponentTextEditor.Fragment> fragments, String text, int badgeStart) {
        return Math.max(badgeFontRunStart(fragments, badgeStart), glyphRunStart(text, badgeStart));
    }

    static int glyphRunStart(String text, int badgeStart) {
        int start = badgeStart;
        int index = badgeStart;
        while (index > 0) {
            int codePoint = text.codePointBefore(index);
            if (!isDecoration(codePoint) && codePoint != ' ') {
                break;
            }
            index -= Character.charCount(codePoint);
            if (codePoint != ' ') {
                start = index;
            }
        }
        return start;
    }

    static int badgeFontRunStart(List<ComponentTextEditor.Fragment> fragments, int badgeStart) {
        FontDescription badgeFont = styleAt(fragments, badgeStart).getFont();
        int runStart = 0;
        FontDescription runFont = null;
        int cursor = 0;

        for (ComponentTextEditor.Fragment fragment : fragments) {
            int fragmentStart = cursor;
            cursor += fragment.text().length();

            FontDescription font = fragment.style().getFont();
            if (fragmentStart == 0 || !Objects.equals(font, runFont)) {
                runFont = font;
                runStart = fragmentStart;
            }
            if (cursor > badgeStart) {
                return Objects.equals(font, badgeFont) ? runStart : badgeStart;
            }
        }
        return badgeStart;
    }

    static int decorationEnd(String text, int badgeEnd, int limit) {
        int end = badgeEnd;
        while (end < limit) {
            int codePoint = text.codePointAt(end);
            if (!isDecoration(codePoint) && codePoint != ' ') {
                break;
            }
            end += Character.charCount(codePoint);
        }
        return end;
    }

    /**
     * Wynncraft's chat decoration glyphs. The categories mirror
     * {@link PacketTextNormalizer}: the badge and icon glyphs are spread across
     * private-use <em>and</em> unassigned codepoints, and missing the unassigned ones
     * cuts the walk short, leaving the old pill showing behind the new one.
     * <p>
     * Glyphs this mod draws are excluded. They are private use too, so counting them
     * would let the walk swallow a marker or an insignia this very class had put there.
     */
    private static boolean isDecoration(int codePoint) {
        if (codePoint <= Character.MAX_VALUE && WynnPillGlyphs.isModGlyph((char) codePoint)) {
            return false;
        }
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL,
                    Character.FORMAT,
                    Character.PRIVATE_USE,
                    Character.SURROGATE,
                    Character.UNASSIGNED -> true;
            default -> false;
        };
    }

    private static Style styleAt(List<ComponentTextEditor.Fragment> fragments, int index) {
        int cursor = 0;
        for (ComponentTextEditor.Fragment fragment : fragments) {
            cursor += fragment.text().length();
            if (cursor > index) {
                return fragment.style();
            }
        }
        return Style.EMPTY;
    }

    static Component recolourGuildMessageText(Component message, TextColor textColor) {
        if (message == null || textColor == null || !WynnPillGlyphs.containsPill(message.getString())) {
            return message;
        }

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(message);
        String text = ComponentTextEditor.textOf(fragments);
        int messageStart = guildMessageStart(fragments, text);
        if (messageStart < 0 || messageStart >= text.length()) {
            return message;
        }

        List<ComponentTextEditor.Fragment> recoloured = ComponentTextEditor.restyleRange(
                fragments,
                messageStart,
                text.length(),
                style -> isGuildMessageText(style) ? style.withColor(textColor) : style);
        if (recoloured.equals(fragments)) {
            return message;
        }

        return RankPaint.rebuild(recoloured);
    }

    private static int guildMessageStart(List<ComponentTextEditor.Fragment> fragments, String text) {
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) != ':' || !isGuildSeparatorColor(styleAt(fragments, index).getColor())) {
                continue;
            }
            int start = index + 1;
            while (start < text.length() && text.charAt(start) == ' ') {
                start++;
            }
            return start;
        }
        return -1;
    }

    private static boolean isGuildMessageText(Style style) {
        TextColor color = style.getColor();
        return FontDescription.DEFAULT.equals(style.getFont()) && color != null && color.getValue() == GUILD_CHAT_COLOR;
    }

    private static boolean isGuildSeparatorColor(TextColor color) {
        if (color == null) {
            return false;
        }
        int value = color.getValue();
        return value == GUILD_SPEAKER_COLOR || value == GUILD_CHAT_COLOR;
    }

    static String guildRankOf(String pillLabel) {
        String normalized = pillLabel == null ? "" : pillLabel.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        for (String rank : WYNNCRAFT_GUILD_RANKS) {
            if (normalized.endsWith(rank)) {
                return rank;
            }
        }
        return null;
    }

    private static boolean hasKnownGuildRankPill(Component message) {
        return WynnPillGlyphs.findPills(message.getString()).stream()
                .anyMatch(pill -> guildRankOf(pill.label()) != null);
    }

    private static Speaker resolveSpeaker(
            Component message, Function<String, RankPresentation> rankLookup,
            List<ComponentTextEditor.Fragment> fragments, String text, int pillEnd) {
        int colon = text.indexOf(':', pillEnd);
        if (colon < 0) return null;
        var result = PacketNameResolver.from(message).resolveRaw(text, pillEnd, colon,
                PacketNameResolver.Policy.CHAT, "chat.speaker");
        if (result.username() == null) return null;
        RankPresentation rank = rankLookup.apply(result.username());
        return rank == null ? null : new Speaker(result.username(), rank,
                metadataCoversEmbeddedUsername(fragments, pillEnd, colon, result.username()));
    }

    private static boolean metadataCoversEmbeddedUsername(
            List<ComponentTextEditor.Fragment> fragments, int start, int endExclusive, String username) {
        int cursor = 0;
        for (ComponentTextEditor.Fragment fragment : fragments) {
            int fragmentStart = cursor;
            cursor += fragment.text().length();
            if (cursor <= start || fragmentStart >= endExclusive) {
                continue;
            }

            String insertion = PacketNameResolver.extractInsertionUsername(fragment.style());
            String hovered = PacketNameResolver.extractHoverRealUsername(fragment.style());
            if (!username.equalsIgnoreCase(insertion == null ? "" : insertion)
                    && !username.equalsIgnoreCase(hovered == null ? "" : hovered)) {
                continue;
            }

            String fragmentName = PacketTextNormalizer.normalizeForParsing(fragment.text());
            if (isPlainEmbeddedUsername(fragmentName, username)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPlainEmbeddedUsername(String displayedName, String username) {
        if (displayedName == null
                || displayedName.indexOf(' ') < 0
                || displayedName.indexOf('/') >= 0
                || displayedName.indexOf('(') >= 0
                || displayedName.indexOf('[') >= 0) {
            return false;
        }
        for (String token : displayedName.split("[^a-zA-Z0-9_]+")) {
            if (token.equalsIgnoreCase(username)) {
                return true;
            }
        }
        return false;
    }

    private record Speaker(String username, RankPresentation rank, boolean wholeDisplayName) {}

    static TextColor inGameGuildChatTextColor() {
        return TextColor.fromRgb(SeqClient.getInGameGuildChatTextColorSetting() == null
                ? GUILD_CHAT_COLOR
                : SeqClient.getInGameGuildChatTextColorSetting().getValue());
    }

    public static void setDebug(boolean enabled) {
        debug = enabled;
    }

    public static boolean isDebug() {
        return debug;
    }

    private static void logInspection(Component message, String outcome) {
        if (!debug) {
            return;
        }
        String text = ComponentTextEditor.textOf(ComponentTextEditor.flatten(message));
        if (text.indexOf(':') < 0) {
            return;
        }

        List<WynnPillGlyphs.Pill> pills = WynnPillGlyphs.findPills(text);
        String speakers = pills.stream()
                .map(pill -> pill.label() + "->"
                        + PacketNameResolver.from(message).resolveRaw(text, pill.endExclusive(),
                                Math.max(pill.endExclusive(), indexOfColon(text, pill.endExclusive())),
                                PacketNameResolver.Policy.CHAT, "chat.speaker"))
                .toList()
                .toString();
        SeqClient.LOGGER.info(
                "[DiscordRanks] {} | badges={} | speakers={} | codepoints={}",
                outcome,
                pills.stream().map(WynnPillGlyphs.Pill::label).toList(),
                speakers,
                describeCodepoints(text));
    }

    private static int indexOfColon(String text, int from) {
        int colonIndex = text.indexOf(':', from);
        return colonIndex < 0 ? from : colonIndex;
    }

    static String describeCodepoints(String text) {
        StringBuilder described = new StringBuilder();
        text.codePoints().limit(220).forEach(codePoint -> {
            if (codePoint >= 0x20 && codePoint < 0x7F) {
                described.append((char) codePoint);
            } else {
                described.append(String.format("<U+%04X>", codePoint));
            }
        });
        return described.toString();
    }
}
