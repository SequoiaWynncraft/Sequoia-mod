package com.seqwawa.seq.chat;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.images.BridgeMedia;
import com.seqwawa.seq.images.DiscordEmotes;
import com.seqwawa.seq.images.EmoteTokens;
import com.seqwawa.seq.images.ImagePreviews;
import com.seqwawa.seq.integrations.WynntilsChatAccess;
import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.SequoiaGuildMembership;
import com.seqwawa.seq.model.DiscordReply;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.SeqPalette;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

import static com.seqwawa.seq.client.SeqClient.mc;

/**
 * Builds the chat lines this mod shows itself: Discord bridge messages and guild
 * lines the backend relays while you wait in the server queue. A line of either kind
 * starts with the guild marker, or with the bar while the lines before it belong to
 * the same block, and carries a zero-advance mark saying which kind it is, so the
 * rail on its wrapped lines ({@link #bridgeContinuationPrefixFor}) survives another
 * mod copying it.
 */
public final class BridgeLines {

    /** Bar drawn down the left of a bridge block, used until a real one is captured. */
    static final String BRIDGE_CONTINUATION_GLYPH = "\uF8F1";

    /** Discord mark dropped into the middle of Wynncraft's arrow. */
    static final String BRIDGE_ICON_GLYPH = "\uF8F2";

    /** Zero-advance mark carried by every bridge line, so its rail survives a copy. */
    static final String BRIDGE_LINE_MARK = "\uF8F3";

    /** Zero-advance mark carried by every relayed guild line, for the same reason. */
    static final String RELAY_LINE_MARK = "\uF8F4";

    /** Zero-advance mark on a reply row, which stays one row: cut to the chat's width, never wrapped. */
    static final String REPLY_ROW_MARK = "\uF8F5";

    /** A thin connector to the response below. The copied text still uses a reply arrow. */
    static final String REPLY_ARROW = "\u21B1";

    private static final int REPLY_ACCENT = 0xA8B4FF;
    private static final int QUOTE_TEXT = 0xABB4C8;

    /** One pixel of positive advance, repeated to widen a prefix. */
    private static final char BRIDGE_ADVANCE_PAD = '\uF8FD';

    /** One pixel of negative advance, repeated to narrow one. */
    private static final char BRIDGE_ADVANCE_TRIM = '\uF8FE';

    /** Discord blurple, so a bridged line reads as Discord at a glance. */
    private static final TextColor DISCORD_ACCENT = SeqPalette.text(SeqPalette.DISCORD_MARK);

    private static final FontDescription BRIDGE_PREFIX_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("seq", "discord_bridge"));

    /** The style of a zero-advance mark. Bold would add a pixel to any glyph's advance. */
    private static final Style MARK_STYLE =
            Style.EMPTY.withFont(BRIDGE_PREFIX_FONT).withBold(false).withObfuscated(false);

    /** What a line this mod built is, as read from the mark it carries. */
    enum LineKind implements ChatBlock { BRIDGE, RELAY }

    /**
     * Where chat stands: which block is open, if any (a bridge, a relay or a notice
     * topic), so the next line of it continues with the bar. One per chat history,
     * reset when the chat is cleared.
     */
    private static final class Block {
        /** True while this class displays a line it built, so decoration leaves it alone. */
        boolean displaying;
        ChatBlock open;

        void reset() {
            open = null;
        }
    }

    private static final Block block = new Block();

    private BridgeLines() {}

    // ── Incoming ──

    /**
     * Shows relayed guild chat and Discord bridge messages as the backend sends them.
     * Listeners run on the game thread ({@code ConnectionManager.step}), so lines are
     * shown at once.
     */
    public static void listen() {
        ConnectionManager.listen(ConnectionManager.Inbound.GUILD_CHAT, msg -> {
            ClientThread.check("BridgeLines");
            if (mc.player != null) {
                showSafely("relayed guild", () -> showRelay(msg, line -> mc.player.displayClientMessage(line, false)));
            }
        });
        ConnectionManager.listen(ConnectionManager.Inbound.DISCORD_CHAT, msg -> {
            ClientThread.check("BridgeLines");
            if (SeqClient.getShowDiscordChatSetting().getValue() && mc.player != null) {
                showSafely("Discord", () -> showBridge(msg, line -> mc.player.displayClientMessage(line, false)));
            }
        });
    }

    /**
     * Logs a failure to show a line, without the line itself. Another mod's chat hook
     * throwing here would otherwise reach the socket listener, which logs the whole
     * frame, other players' messages included, to a log players share for support.
     */
    static void showSafely(String kind, Runnable show) {
        try {
            show.run();
        } catch (RuntimeException failure) {
            SeqClient.LOGGER.error("[Chat] Could not show a {} line", kind, failure);
        }
    }

    /**
     * Renders a bridged Discord message. Every line keeps the bridge's shape: the
     * Discord mark, then the bar and rail while the block lasts. A reply first shows
     * what it answers, in a single row of its own ({@link #replyRow}). A ranked sender gets
     * the rank pill and colours when bridge colouring is on; any other sender is named
     * as Wynncraft names a guild speaker.
     * <p>
     * A message carrying newlines becomes one chat line per line rather than one line
     * with breaks embedded in it. Minecraft draws an embedded break flush against the
     * left margin, which loses the marker column and detaches the rest of the message
     * from its sender; separate lines each receive the appropriate bridge prefix.
     */
    static void showBridge(ConnectionManager.DiscordChatMessage msg, Consumer<Component> chat) {
        if (msg.reply() != null) {
            // The reply row opens the block, so the sender line under it continues with the bar.
            MutableComponent row = replyRow(msg);
            displayUndecorated(row, () -> chat.accept(row));
        }
        List<String> lines = splitMessageLines(msg.message());
        RankPresentation rank = bridgeRank(msg.username(), msg.discordId());
        // One walk for the whole message: its emojis are listed in the order its lines show
        // them. With emotes off none is matched, so none of the emote code runs.
        EmoteTokens.Walk emotes = DiscordEmotes.setting().getValue()
                ? new EmoteTokens.Walk(msg.message(), msg.emojis())
                : EmoteTokens.Walk.none();

        int cursor = 0;
        for (int index = 0; index < lines.size(); index++) {
            String text = lines.get(index);
            Component line = index == 0
                    ? bridgeSenderLine(msg, text, rank, emotes)
                    : bridgeContinuationLine(text, emotes);
            if (!msg.mentions().isEmpty()) {
                int start = msg.message().indexOf(text, cursor);
                String player = mc == null || mc.getUser() == null ? null : mc.getUser().getName();
                line = MentionStyle.decorate(line, start, text.length(), msg.mentions(), player);
                cursor = start + text.length();
            }
            Component shown = line;
            displayUndecorated(shown, () -> chat.accept(shown));
        }
    }

    /**
     * Shows a guild message relayed by the backend, one chat line per line. It is
     * displayed on the client only, so it bypasses the packet hook that relays server
     * guild chat.
     */
    static void showRelay(ConnectionManager.GuildChatMessage msg, Consumer<Component> chat) {
        RankPresentation rank = guildRank(msg.username());
        List<String> lines = splitMessageLines(msg.message());
        for (int index = 0; index < lines.size(); index++) {
            MutableComponent line = index == 0
                    ? guildSenderLine(msg, lines.get(index), rank)
                    : guildContinuationLine(lines.get(index));
            displayGuildLine(line, () -> chat.accept(line));
        }
    }

    /**
     * Splits a bridged message on any newline, dropping trailing blank lines: Discord
     * messages often end with one, and it would draw a rail under nothing.
     */
    static List<String> splitMessageLines(String message) {
        if (message == null || message.isEmpty()) {
            return List.of("");
        }
        List<String> lines = new ArrayList<>(Arrays.asList(message.split("\\R", -1)));
        while (lines.size() > 1 && lines.getLast().isBlank()) {
            lines.removeLast();
        }
        return List.copyOf(lines);
    }

    // ── Relayed guild lines ──

    static RankPresentation guildRank(String username) {
        return RankPaint.ranksShown()
                ? GuildLineRewriter.guildRank(username, DiscordRankService.getInstance()::presentationForVerifiedMinecraftUsername,
                        SequoiaGuildMembership.getInstance()::isMember)
                : null;
    }

    static MutableComponent guildSenderLine(
            ConnectionManager.GuildChatMessage msg, String text, RankPresentation rank) {
        return guildSenderLine(msg, text, rank, WynntilsChatAccess::revealNickname);
    }

    static MutableComponent guildSenderLine(ConnectionManager.GuildChatMessage msg, String text, RankPresentation rank,
                                            BiFunction<Component, String, Component> reveal) {
        return RankGradientAnimation.batchRegistrations(() -> {
            MutableComponent line = withLineMark(
                    guildSenderPrefix(), LineKind.RELAY);
            TextColor textColor = GuildLineRewriter.inGameGuildChatTextColor();
            if (rank != null) {
                line.append(RankPaint.rankPill(rank, null, textColor, msg.username()))
                        .append(Component.literal(" "));
            }
            boolean hasNickname = msg.nickname() != null && !msg.nickname().isBlank();
            String name = hasNickname ? msg.nickname() : msg.username();
            Style identity = Style.EMPTY.withColor(ChatFormatting.DARK_AQUA)
                    .withInsertion(msg.username()).withItalic(hasNickname);
            if (!name.equals(msg.username())) {
                identity = identity.withHoverEvent(new HoverEvent.ShowText(
                        Component.empty()
                                .append(Component.literal(msg.username() + "'s ").withStyle(ChatFormatting.WHITE))
                                .append(Component.literal("nickname is ").withStyle(ChatFormatting.GRAY))
                                .append(Component.literal(name).withStyle(ChatFormatting.WHITE))));
            }
            Component sender = Component.literal(name).withStyle(identity);
            if (hasNickname) sender = reveal.apply(sender, msg.username());
            line.append(rank == null ? sender : RankPaint.colouredName(sender, rank, msg.username()));
            MutableComponent insignia = RankPaint.guildInsignia(msg.username());
            if (insignia != null) line.append(insignia);
            return line.append(Component.literal(": ").withStyle(ChatFormatting.DARK_AQUA))
                    .append(Component.literal(text).withStyle(style -> style.withColor(textColor)));
        });
    }

    /** A later line of a relayed message: the guild rail, then the text, as wrapped rows are. */
    static MutableComponent guildContinuationLine(String text) {
        return withLineMark(guildRail(), LineKind.RELAY)
                .append(Component.literal(text).withStyle(style ->
                        style.withColor(GuildLineRewriter.inGameGuildChatTextColor())));
    }

    /** The guild arrow, or for a later message of a block the bar aligned to the guild column. */
    static MutableComponent guildPrefix(boolean continuation) {
        if (continuation) {
            return alignToGuildColumn(guildRail(), true);
        }
        GuildChatMarkers.Marker marker = GuildChatMarkers.arrow();
        return marker == null
                ? Component.literal("➜ ").withStyle(ChatFormatting.AQUA)
                : Component.empty().append(Component.literal(marker.glyphs()).withStyle(marker.style()))
                        .append(Component.literal(" "));
    }

    /**
     * The guild rail down the left of a guild block's rows: Wynncraft's bar as it draws it,
     * ending in the small space it leaves before the text.
     */
    static MutableComponent guildRail() {
        GuildChatMarkers.Marker bar = GuildChatMarkers.bar();
        return bar == null
                ? Component.literal("│ ").withStyle(ChatFormatting.AQUA)
                : Component.empty().append(Component.literal(bar.glyphs()).withStyle(bar.style()));
    }

    /** Uses the guild arrow for a new block, then the bar for consecutive relayed messages. */
    static MutableComponent guildSenderPrefix() {
        return guildPrefix(block.open == LineKind.RELAY);
    }

    /** Bypasses re-decoration without opening a Discord block; the line's mark gives its rail. */
    static void displayGuildLine(Component line, Runnable display) {
        displayUndecorated(line, display, LineKind.RELAY);
    }

    // ── Discord bridge lines ──

    /**
     * Rank of a bridge message sender, or {@code null} when they have none. Callers
     * use it for both the badge and the sender name colour.
     */
    static RankPresentation bridgeRank(String senderName, String discordId) {
        return bridgeColoringEnabled()
                ? DiscordRankService.getInstance().presentationForBridgeSender(senderName, discordId)
                : null;
    }

    /** Bridge colours are a child of in-game Discord rank decoration. */
    static boolean bridgeColoringEnabled() {
        return RankPaint.ranksShown()
                && SeqClient.getColorDiscordBridgeSetting() != null
                && SeqClient.getColorDiscordBridgeSetting().getValue();
    }

    static TextColor discordChatTextColor() {
        return TextColor.fromRgb(SeqClient.getDiscordChatTextColorSetting() == null
                ? GuildLineRewriter.GUILD_CHAT_COLOR
                : SeqClient.getDiscordChatTextColorSetting().getValue());
    }

    static MutableComponent bridgeSenderLine(
            ConnectionManager.DiscordChatMessage msg, String text, RankPresentation rank) {
        return bridgeSenderLine(msg, text, rank, new EmoteTokens.Walk(msg.message(), msg.emojis()));
    }

    static MutableComponent bridgeSenderLine(
            ConnectionManager.DiscordChatMessage msg, String text, RankPresentation rank, EmoteTokens.Walk emotes) {
        return RankGradientAnimation.batchRegistrations(() -> bridgeSenderLineNow(msg, text, rank, emotes));
    }

    private static MutableComponent bridgeSenderLineNow(
            ConnectionManager.DiscordChatMessage msg, String text, RankPresentation rank, EmoteTokens.Walk emotes) {
        MutableComponent line = bridgeLinePrefix();
        TextColor textColor = discordChatTextColor();
        if (rank == null) {
            // Named as Wynncraft names a guild speaker, with the same shift-click insertion.
            return line.append(Component.literal(msg.username()).withStyle(style -> style
                            .withColor(ChatFormatting.DARK_AQUA)
                            .withInsertion(msg.username())))
                    .append(Component.literal(": ").withStyle(ChatFormatting.DARK_AQUA))
                    .append(DiscordEmotes.text(text, emotes, Style.EMPTY.withColor(textColor)));
        }

        line.append(RankPaint.rankPill(
                        rank, null, discordChatTextColor()))
                .append(Component.literal(" "));
        String displayName = bridgeDisplayName(msg.username(), rank);
        // Same shift-click insertion Wynncraft puts on in-game names, so a bridged
        // sender links to their profile just like a guild one.
        line.append(RankPaint.colouredName(
                displayName,
                rank,
                Style.EMPTY.withColor(ChatFormatting.WHITE).withInsertion(displayName)));
        MutableComponent insignia = RankPaint.bridgeInsignia(msg.username(), msg.discordId());
        if (insignia != null) {
            line.append(insignia);
        }
        return line.append(Component.literal(": ").withStyle(style -> style.withColor(textColor)))
                .append(DiscordEmotes.text(text, emotes, Style.EMPTY.withColor(textColor)));
    }

    /** Keep the context to one row. The rank badge and full excerpt only appear on hover. */
    static MutableComponent replyRow(ConnectionManager.DiscordChatMessage msg) {
        DiscordReply reply = BridgeMedia.normalizeQuotedUpload(msg.reply());
        RankPresentation rank = bridgeRank(reply.name(), null);
        int accent = rank == null ? REPLY_ACCENT
                : ColorRamp.blend(RankPaint.colorFor(rank).getValue(), 0xFFFFFF, 0.34);
        int nameColor = ColorRamp.blend(accent, 0xFFFFFF, 0.42);

        EmoteTokens.Walk emotes = DiscordEmotes.setting().getValue()
                ? new EmoteTokens.Walk(reply.excerpt(), reply.emojis())
                : EmoteTokens.Walk.none();
        // Reuse the same glyphs in the tooltip and row. The parent's hover only applies in chat.
        Component excerpt = DiscordEmotes.text(reply.excerpt(), emotes, Style.EMPTY.withColor(QUOTE_TEXT));
        MutableComponent detail = Component.empty();
        if (rank != null) detail.append(RankPaint.rankPill(rank, null)).append(" ");
        detail.append(Component.literal(reply.name()).withColor(nameColor));
        if (!reply.excerpt().isEmpty()) detail.append("\n").append(excerpt);
        Style context = Style.EMPTY.withHoverEvent(new HoverEvent.ShowText(detail));

        MutableComponent row = bridgeLinePrefix()
                .append(Component.literal(REPLY_ROW_MARK).withStyle(MARK_STYLE))
                .append(Component.literal(REPLY_ARROW)
                        .withStyle(context.withFont(BRIDGE_PREFIX_FONT).withBold(false).withColor(QUOTE_TEXT)))
                .append(Component.literal(" " + reply.name()).withStyle(context.withColor(nameColor)));

        var images = reply.mediaUrls().stream().map(ImagePreviews::quotedLink).flatMap(Optional::stream).toList();
        for (var image : images) {
            row.append(" ").append(Component.literal("▧").withStyle(image.label().getStyle()
                    .withFont(BRIDGE_PREFIX_FONT).withUnderlined(false))).append(" ").append(image.label());
        }
        // An upload with no caption gets its filename as the excerpt. Keep it in the tooltip
        // instead of repeating it beside the image link. Always retain a caption or fallback.
        boolean filenameOnly = images.size() == 1 && images.getFirst().filename().equals(reply.excerpt());
        if (!filenameOnly && !reply.excerpt().isEmpty()) {
            row.append(Component.literal(" · ").withStyle(context.withColor(accent)))
                    .append(Component.empty().withStyle(context).append(excerpt));
        }
        return row;
    }

    /** Whether {@code message} is a reply row, read from its mark, so a copy of one is one too. */
    static boolean isReplyRow(Component message) {
        return message != null && message.<Boolean>visit((style, text) ->
                BRIDGE_PREFIX_FONT.equals(style.getFont()) && text.contains(REPLY_ROW_MARK)
                        ? Optional.of(true)
                        : Optional.empty(), Style.EMPTY).orElse(false);
    }

    /**
     * A reply row too wide for the chat, cut to {@code width} and ended with an ellipsis. Each
     * run keeps its style, so the marks, the hover and any emote stay as they were.
     */
    static Component cutReplyRow(Component row, Font font, int width) {
        // The ellipsis is the natural hover target for a clipped quote. Keep it separate
        // from the last visible run, which might itself be a clickable image or an emote.
        HoverEvent detail = row.<HoverEvent>visit((style, text) ->
                text.equals(REPLY_ARROW) ? Optional.ofNullable(style.getHoverEvent()) : Optional.empty(),
                Style.EMPTY).orElse(null);
        Component ellipsis = Component.literal("\u2026")
                .withStyle(Style.EMPTY.withColor(QUOTE_TEXT).withHoverEvent(detail));
        List<Component> runs = new ArrayList<>();
        font.substrByWidth(row, Math.max(0, width - font.width(ellipsis))).visit((style, text) -> {
            runs.add(Component.literal(text).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        // The ellipsis follows the last word, not the space after it.
        while (!runs.isEmpty() && runs.getLast().getString().isBlank()) runs.removeLast();
        if (!runs.isEmpty()) {
            Component last = runs.removeLast();
            runs.add(Component.literal(last.getString().stripTrailing()).withStyle(last.getStyle()));
        }
        MutableComponent cut = Component.empty();
        runs.forEach(cut::append);
        return cut.append(ellipsis);
    }

    /**
     * Discord nicknames may include the member's progression role, for example
     * {@code Treant OwORawr}. The bridge already draws that role in the pill, so omit
     * the matching leading label from the visible sender name.
     */
    static String bridgeDisplayName(String senderName, RankPresentation rank) {
        if (senderName == null || rank == null) {
            return senderName;
        }

        String trimmedName = senderName.strip();
        String rankLabel = rank.label().strip();
        if (trimmedName.length() <= rankLabel.length()
                || !trimmedName.regionMatches(true, 0, rankLabel, 0, rankLabel.length())
                || !Character.isWhitespace(trimmedName.charAt(rankLabel.length()))) {
            return senderName;
        }

        String withoutRank = trimmedName.substring(rankLabel.length()).stripLeading();
        return withoutRank.isBlank() ? senderName : withoutRank;
    }

    static MutableComponent bridgeContinuationLine(String text) {
        return bridgeContinuationLine(text, EmoteTokens.Walk.none());
    }

    /** A later line of a Discord message: the bridge rail, then the text, as wrapped rows are. */
    static MutableComponent bridgeContinuationLine(String text, EmoteTokens.Walk emotes) {
        return withLineMark(continuationBar(), LineKind.BRIDGE)
                .append(DiscordEmotes.text(text, emotes, Style.EMPTY.withColor(discordChatTextColor())));
    }

    /**
     * Prefix for the next Discord bridge line: the Discord arrow at the start of a
     * block, then an aligned vertical bar while bridge messages remain consecutive.
     */
    static MutableComponent bridgePrefix() {
        return alignToGuildColumn(block.open == LineKind.BRIDGE ? continuationBar() : discordMark());
    }

    /** Start of a bridge line: the bridge mark, then {@link #bridgePrefix()}. */
    public static MutableComponent bridgeLinePrefix() {
        return withLineMark(bridgePrefix(), LineKind.BRIDGE);
    }

    /**
     * Opens a bridge block with Wynncraft's own guild chat marker, its icon swapped
     * for the Discord logo. The arrow is not redrawn: the captured glyph is re-emitted
     * unchanged and only the icon slot, which Wynncraft itself varies between the
     * guild shield, the bomb and the raid icons, carries the Discord mark instead.
     */
    private static MutableComponent discordMark() {
        // The Discord mark: its own font, blurple, keeping Minecraft's text shadow so it
        // sits under the logo the way Wynncraft's chat icons do.
        return pinnedMark(Component.literal(BRIDGE_ICON_GLYPH)
                .withStyle(Style.EMPTY.withFont(BRIDGE_PREFIX_FONT).withColor(DISCORD_ACCENT)), DISCORD_ACCENT);
    }

    /**
     * {@code icon} after the glyph that pins Wynncraft's markers to the left margin, in
     * {@code accent}, then a space: how the Discord mark and the notice tree open a block.
     */
    static MutableComponent pinnedMark(Component icon, TextColor accent) {
        GuildChatMarkers.Marker marker = GuildChatMarkers.arrow();
        MutableComponent mark = Component.empty();
        if (marker != null) {
            // Only the glyph that pins Wynncraft's markers to the left margin, so the
            // logo lines up with the bar drawn under it. The rest of the frame is left
            // out: it is fixed-size art, and forcing a wider logo through it detaches
            // its right-hand piece into what looks like a second arrow.
            int[] codePoints = marker.glyphs().codePoints().toArray();
            mark.append(Component.literal(new String(codePoints, 0, 1))
                    .withStyle(marker.style().withColor(accent).withoutShadow()));
        }
        // Width is not corrected here: the caller aligns the finished prefix to the
        // guild column, which is the single target every form answers to.
        return withSeparator(mark.append(icon));
    }

    /**
     * Continues a bridge block with the bar Wynncraft draws down the left of a wrapped
     * guild line, captured from a real line so width and spacing match exactly. Falls
     * back to this mod's own glyph until one has been seen.
     */
    private static MutableComponent continuationBar() {
        MutableComponent captured = capturedBar(DISCORD_ACCENT);
        if (captured == null) {
            // Unlike discord_mark.png, the bundled continuation glyph is already
            // painted in Discord blurple. Draw it white so Minecraft does not
            // multiply the blurple by itself a second time, and retain the same text
            // shadow as the Discord mark above it.
            return withSeparator(Component.literal(BRIDGE_CONTINUATION_GLYPH)
                    .withStyle(style -> style.withFont(BRIDGE_PREFIX_FONT).withColor(ChatFormatting.WHITE)));
        }
        return captured;
    }

    /** Wynncraft's bar in {@code accent}, as captured from a real line, or null before one has been seen. */
    static MutableComponent capturedBar(TextColor accent) {
        GuildChatMarkers.Marker bar = GuildChatMarkers.bar();
        if (bar == null) {
            return null;
        }
        // Wynncraft's bar ends with its own spacer glyph. Adding a separator on top of
        // it would push the line right of the one above.
        return Component.empty()
                .append(Component.literal(bar.glyphs())
                        .withStyle(bar.style().withColor(accent)));
    }

    // ── Marks and rails ──

    /**
     * Opens a line with the zero-advance mark of its kind, ahead of its prefix. The mark
     * is a glyph of the bridge font, so it takes nothing from the line's width or its
     * text beyond another private-use character next to the ones the prefix holds, and,
     * unlike the line object, it survives another mod copying or wrapping the line.
     * Bold would add a pixel to any glyph's advance, so the mark turns it off.
     * <p>
     * It goes first because a relayed line's prefix can be Wynncraft's own guild arrow
     * or bar. A line opening with those reads to Wynntils as guild chat from the server,
     * which its chat tabs copy into the guild tab as well; with WynnExtras' duplicate
     * stacking on, that extra copy deleted the line from the tab being read.
     */
    static MutableComponent withLineMark(Component prefix, LineKind kind) {
        String mark = kind == LineKind.BRIDGE ? BRIDGE_LINE_MARK : RELAY_LINE_MARK;
        return Component.empty()
                .append(Component.literal(mark).withStyle(MARK_STYLE))
                .append(prefix);
    }

    /** The kind of line {@code message} is, read from its mark, or {@code null} for other chat. */
    static LineKind lineKind(Component message) {
        if (message == null) {
            return null;
        }
        return message.<LineKind>visit((style, text) -> {
            if (!BRIDGE_PREFIX_FONT.equals(style.getFont())) {
                return Optional.empty();
            }
            if (text.contains(BRIDGE_LINE_MARK)) {
                return Optional.of(LineKind.BRIDGE);
            }
            return text.contains(RELAY_LINE_MARK) ? Optional.of(LineKind.RELAY) : Optional.empty();
        }, Style.EMPTY).orElse(null);
    }

    /**
     * Rail for the rows Minecraft wraps off {@code message}, or {@code null} for chat
     * outside a block: the bridge rail for a Discord line, the guild rail for a relayed
     * line or Wynncraft's own guild line, a notice's rail ({@link NoticeLines#railFor})
     * for a notice. The row's text follows it directly. It depends only on the line and
     * the markers captured now, so a copied line, or one rewrapped long after it arrived,
     * gets the same rail.
     */
    public static Component bridgeContinuationPrefixFor(Component message) {
        LineKind kind = lineKind(message);
        if (kind == LineKind.BRIDGE) {
            return continuationBar();
        }
        if (kind == LineKind.RELAY) {
            return guildRail();
        }
        Component noticeRail = NoticeLines.railFor(message);
        if (noticeRail != null) {
            return noticeRail;
        }
        return GuildChatMarkers.opensGuildLine(message) ? guildRail() : null;
    }

    /**
     * Brings a bridge prefix to the column Wynncraft starts its guild badges on, so
     * bridged lines, their continuations and real guild lines all line up.
     * <p>
     * There is deliberately one target rather than two. Sizing the logo against the
     * guild marker and then sizing the two bridge forms against each other gives two
     * answers that disagree, and which of them wins depends on whether a bar has been
     * captured yet — which is what made the alignment come and go.
     */
    static MutableComponent alignToGuildColumn(MutableComponent prefix) {
        return alignToGuildColumn(prefix, false);
    }

    private static MutableComponent alignToGuildColumn(MutableComponent prefix, boolean useFallbackGuildArrow) {
        if (GuildChatMarkers.arrow() == null && !useFallbackGuildArrow) {
            return prefix;
        }
        try {
            Font font = Minecraft.getInstance().font;
            return alignPrefixToReference(prefix, guildPrefix(false), font::width);
        } catch (RuntimeException | LinkageError ignored) {
            // No client available (unit tests); the prefix keeps its natural width.
            return prefix;
        }
    }

    /** Shares the same invisible spacing for guild and Discord prefixes, using their rendered font widths. */
    static MutableComponent alignPrefixToReference(
            MutableComponent prefix, Component reference, ToIntFunction<Component> width) {
        return appendAdvance(prefix, width.applyAsInt(reference) - width.applyAsInt(prefix));
    }

    /**
     * Appends {@code pixels} of pure advance, positive or negative, so a prefix can be
     * widened or narrowed without drawing anything.
     */
    private static MutableComponent appendAdvance(MutableComponent target, int pixels) {
        if (pixels == 0) {
            return target;
        }
        char glyph = pixels < 0 ? BRIDGE_ADVANCE_TRIM : BRIDGE_ADVANCE_PAD;
        return target.append(Component.literal(String.valueOf(glyph).repeat(Math.abs(pixels)))
                .withStyle(style -> style.withFont(BRIDGE_PREFIX_FONT)));
    }

    /**
     * A separating space on an unstyled root. It must not be a sibling of the marker,
     * or it inherits the marker's font, which has no space glyph and would draw
     * Minecraft's missing-character box.
     */
    static MutableComponent withSeparator(MutableComponent marker) {
        return Component.empty().append(marker).append(Component.literal(" "));
    }

    // ── Blocks ──

    /**
     * Whether {@code message} is a line this class built, coming back for decoration.
     * It is recognised by its mark as well as by the display flag: another mod may
     * queue the message, or copy it, and deliver it after {@link #displayUndecorated}
     * has returned, and closing the block then would close the very block it opened.
     */
    static boolean isOwnLine(Component message) {
        return block.displaying || lineKind(message) != null || NoticeLines.topicOf(message) != null;
    }

    /** Every ordinary chat line ends the open block. */
    static void endBlocks() {
        block.open = null;
    }

    /** The block open now, so its next line continues with the bar; null when none is. */
    static ChatBlock openBlock() {
        return block.open;
    }

    /**
     * Runs {@code display} with decoration turned off, for lines this mod builds
     * itself. A bridged message already carries its rank pill, and re-processing it
     * would only risk clipping whatever another mod prepended, such as a timestamp.
     * Chat is displayed on the render thread and {@code addMessage} runs
     * synchronously, so a plain flag is enough.
     */
    public static void displayUndecorated(Component line, Runnable display) {
        displayUndecorated(line, display, true);
    }

    /** Variant for a line that must not open a Discord block. */
    static void displayUndecorated(Component line, Runnable display, boolean opensBridgeSequence) {
        displayUndecorated(line, display, opensBridgeSequence ? LineKind.BRIDGE : null);
    }

    /** Variant for a line that opens {@code opens} instead, or no block when it is null. */
    static void displayUndecorated(Component line, Runnable display, ChatBlock opens) {
        block.displaying = true;
        try {
            display.run();
            block.open = opens;
        } finally {
            block.displaying = false;
        }
    }

    /** Chat clearing and disconnects must start the next relayed message with a full prefix. */
    public static void resetChatSequences() {
        block.reset();
    }
}
