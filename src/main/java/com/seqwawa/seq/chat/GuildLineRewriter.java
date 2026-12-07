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

/**
 * Swaps the Wynncraft guild rank shown in chat for the member's Sequoia Discord
 * rank, recolours guild message text, and applies the same member colours to
 * party-chat names without adding a badge there.
 * <p>
 * In guild chat Wynncraft draws the in-game rank as a glyph "pill"
 * ({@code RECRUITER}); this replaces that pill in place with the linked Discord
 * progression rank ({@code SAPLING}) and leaves the rest of the line alone,
 * including Wynntils' timestamps, nickname rendering and shift-click
 * insertions. Members with no linked Discord rank keep their Wynncraft rank.
 * Seeing a guild line is also how Wynncraft's chat markers are captured
 * ({@link GuildChatMarkers}), whether or not ranks are shown.
 */
public final class GuildLineRewriter {

    /**
     * Wynncraft guild ranks; every other pill (account ranks, etc.) is left alone.
     * Ordered longest first so {@code recruiter} wins over {@code recruit}.
     */
    private static final List<String> WYNNCRAFT_GUILD_RANKS =
            List.of("strategist", "recruiter", "recruit", "captain", "chief", "owner");

    /** Aqua Wynncraft uses for guild chat; see {@code ChatManager}. */
    static final int GUILD_CHAT_COLOR = 0x55FFFF;

    /** Dark aqua Wynntils uses for the speaker name and trailing separator. */
    private static final int GUILD_SPEAKER_COLOR = 0x00AAAA;

    /** Yellow Wynncraft uses for party chat; see Wynntils' party recipient pattern. */
    private static final int PARTY_CHAT_COLOR = 0xFFFF55;

    /** Complete primary party marker; individual glyphs can also occur inside guild pills. */
    private static final String PARTY_MARKER_GLYPHS =
            "\uDAFF\uDFFC\uE005\uDBFF\uDFFF\uE002\uDBFF\uDFFE";

    /** Legacy formatting marker, which Wynncraft and add-ons embed straight in the text. */
    private static final char LEGACY_FORMATTING_PREFIX = '§';

    private static volatile boolean debug;

    private GuildLineRewriter() {}

    /**
     * Returns {@code message} with its Wynncraft guild rank pill replaced by the
     * speaker's Discord rank, or the untouched {@code message} when the line is not
     * guild chat or the speaker has no linked rank.
     */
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
        // Party markers also contain BMP private-use glyphs, so containsPill() is true
        // for them. Detect the channel independently and give the more specific party
        // shape precedence instead of letting the broad guild pre-check mask it.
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

    /** Channel selection core, parameterised so the private-use overlap stays testable. */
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

    /** Rank alone is insufficient: Discord members and aliases can belong to another game guild. */
    static RankPresentation guildRank(
            String username, Function<String, RankPresentation> rankLookup, Predicate<String> sequoiaMember) {
        return sequoiaMember.test(username) ? rankLookup.apply(username) : null;
    }

    /** Party colouring is independently optional beneath general username colouring. */
    static boolean partyChatColoringEnabled() {
        return SeqClient.getColorPartyChatSetting() == null
                || SeqClient.getColorPartyChatSetting().getValue();
    }

    /** Decoration core, parameterised on the rank lookup so it stays unit-testable. */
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

        // Fail closed when no known Wynncraft guild-rank pill is present. Other
        // channels use the same private-use glyph range, so guessing from a glyph's
        // position can turn system markers into a player's rank pill and insignia.
        return message;
    }

    /**
     * Colours a linked member's party-chat name while leaving the channel marker,
     * separator and message body exactly as Wynncraft supplied them. Party chat has
     * no guild-rank badge to replace, so this deliberately reuses only the existing
     * speaker resolution and name-colouring path.
     */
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

    /**
     * Finds the first visible character after Wynncraft's yellow party marker. The
     * marker check keeps other yellow messages with a colon out, while locating it by
     * style still works when Wynntils has prepended a timestamp.
     */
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

    /** Cheap gate before the party decorator allocates a flattened fragment list. */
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

    /**
     * Captures the arrow or bar ahead of a guild line's rank pill, whoever is speaking
     * and whether or not Discord ranks are shown: bridge lines draw with them either way.
     */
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
        // The resolved username is stamped on as the shift-click insertion too: names
        // are matched from the displayed "Nick(Username)" text rather than from an
        // insertion, so one is not guaranteed to be there, and where Wynncraft does set
        // it a nicked player's carries the nickname rather than the account.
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

    /**
     * Upper bound of the speaker's displayed name, i.e. where Wynncraft's
     * {@code Nickname(RealUsername)} reveal begins.
     * <p>
     * The cut is the first fragment carrying a complete resolved username token.
     * A substring of a nickname, such as reyzhia in reyzhianator, is not a reveal.
     * Token boundaries are checked across the full name region, since styles may
     * split a nickname into several fragments. Colours and brackets are not usable:
     * Wynncraft and Wynntils both build these lines with legacy {@code §} codes
     * inside the text, so a fragment's own colour says nothing about how it renders.
     * When the name and the reveal share one fragment there is no safe cut, and this
     * returns {@code nameStart} so nothing is recoloured: leaving the name plain is
     * harmless, repainting the reveal is not.
     */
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

        // The reveal is appended as a legacy "§c(...)" run inside the text, so the
        // first section sign already marks the end of the name.
        int legacyCode = region.indexOf(LEGACY_FORMATTING_PREFIX);
        if (legacyCode >= 0) {
            return nameStart + legacyCode;
        }

        // Add-ons may expose a nicked speaker as "username/nickname" (or the
        // reverse). Both halves belong to the displayed speaker, so the complete
        // region should receive the role colour. Stopping at the slash used to leave
        // the nickname in Wynncraft's dark-aqua base colour, most noticeably for
        // solid-colour roles that remain a single text fragment.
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
            // A fragment that is exactly the username is the name itself, not a
            // reveal, so recolour it and stop after it.
            return fragment.text().strip().equalsIgnoreCase(username)
                    ? Math.min(colonIndex, cursor)
                    : Math.max(nameStart, fragmentStart);
        }
        return colonIndex;
    }

    /**
     * Where the replacement starts: the later of the two bounds below, so both have
     * to agree before a character is dropped.
     */
    static int decorationStart(List<ComponentTextEditor.Fragment> fragments, String text, int badgeStart) {
        return Math.max(badgeFontRunStart(fragments, badgeStart), glyphRunStart(text, badgeStart));
    }

    /**
     * Walks back over glyphs and spaces, stopping at the first visible character.
     * This is what protects a line whose badge shares the default font with the rest
     * of it: a bridged message, say, where a timestamp added by another mod sits
     * right before the pill and must not be swallowed.
     */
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

    /**
     * Start of the run of fragments sharing the badge's font.
     * <p>
     * Wynncraft draws a guild line with three fonts: one for the guild icon, one for
     * the rank badge, and the default one for the text. The badge's own pieces
     * (background blocks, corners and letters) all sit in the badge font even though
     * they differ in colour, while the icon does not. The font boundary is therefore
     * exactly where the badge begins, and it keeps the icon whole without having to
     * recognise its codepoints.
     */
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

    /**
     * Widens the replaced span forwards to where the speaker's name begins, so no
     * fragment of the original badge survives between the new pill and the name.
     * Spaces are absorbed here because the replacement re-adds one.
     */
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

    /** The style of the fragment holding {@code index}, or {@link Style#EMPTY}. */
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

    /** Guild marker glyphs share aqua with the body but live in Wynncraft's icon font. */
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

    /**
     * The Wynncraft guild rank a decoded pill label denotes, or {@code null} for any
     * other badge. A suffix match tolerates a stray leading glyph decoding into the
     * label, which happens when Wynncraft pads a badge with an extra font character.
     */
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

    /**
     * Identifies the speaker from the name region between the rank pill and the
     * {@code ':'} separator, so player names mentioned inside the message body are
     * never mistaken for the sender.
     */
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

    /**
     * Whether metadata resolved an account name embedded in an otherwise plain,
     * unrevealed nickname. In that shape the username-looking word is part of the
     * nickname itself, not a separately styled reveal to stop before.
     */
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

    /** The player a guild chat line belongs to, and the rank that was matched for them. */
    private record Speaker(String username, RankPresentation rank, boolean wholeDisplayName) {}

    static TextColor inGameGuildChatTextColor() {
        return TextColor.fromRgb(SeqClient.getInGameGuildChatTextColorSetting() == null
                ? GUILD_CHAT_COLOR
                : SeqClient.getInGameGuildChatTextColorSetting().getValue());
    }

    /**
     * When on, every chat line the decorator declines to rewrite is dumped to the log
     * with its codepoints. Wynncraft's rank pill glyphs are invisible in normal
     * output, so this is the only practical way to confirm which codepoints a given
     * server build actually sends. Toggled by {@code /seq rank debug}.
     */
    public static void setDebug(boolean enabled) {
        debug = enabled;
    }

    /** Whether undecorated guild lines are being dumped to the log. */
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

    /** Renders a chat line with every non-ASCII character shown as {@code U+XXXX}. */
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
