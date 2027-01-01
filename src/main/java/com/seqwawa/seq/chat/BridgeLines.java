package com.seqwawa.seq.chat;

import static com.seqwawa.seq.client.SeqClient.mc;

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
import com.seqwawa.seq.utils.TextRuns;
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

public final class BridgeLines {

    static final String BRIDGE_CONTINUATION_GLYPH = "\uF8F1";

    static final String BRIDGE_ICON_GLYPH = "\uF8F2";

    static final String BRIDGE_LINE_MARK = "\uF8F3";

    static final String RELAY_LINE_MARK = "\uF8F4";

    static final String REPLY_ROW_MARK = "\uF8F5";

    static final String REPLY_ARROW = "\u21B1";

    private static final int REPLY_ACCENT = 0xA8B4FF;
    private static final int QUOTE_TEXT = 0xABB4C8;

    private static final char BRIDGE_ADVANCE_PAD = '\uF8FD';

    private static final char BRIDGE_ADVANCE_TRIM = '\uF8FE';

    private static final TextColor DISCORD_ACCENT = SeqPalette.text(SeqPalette.DISCORD_MARK);

    private static final FontDescription BRIDGE_PREFIX_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("seq", "discord_bridge"));

    private static final Style MARK_STYLE =
            Style.EMPTY.withFont(BRIDGE_PREFIX_FONT).withBold(false).withObfuscated(false);

    enum LineKind implements ChatBlock { BRIDGE, RELAY }

    private static final class Block {
        boolean displaying;
        ChatBlock open;

        void reset() {
            open = null;
        }
    }

    private static final Block block = new Block();

    private BridgeLines() {}

    public static void listen() {
        ConnectionManager.listen(ConnectionManager.Inbound.GUILD_CHAT, msg -> {
            ClientThread.check("BridgeLines");
            if (mc.player != null) {
                showSafely("relayed guild", () -> showRelay(msg, line -> ChatMessages.show(mc.player, line)));
            }
        });
        ConnectionManager.listen(ConnectionManager.Inbound.DISCORD_CHAT, msg -> {
            ClientThread.check("BridgeLines");
            if (SeqClient.showDiscordChatSetting.getValue() && mc.player != null) {
                showSafely("Discord", () -> showBridge(msg, line -> ChatMessages.show(mc.player, line)));
            }
        });
    }

    static void showSafely(String kind, Runnable show) {
        try {
            show.run();
        } catch (RuntimeException failure) {
            SeqClient.LOGGER.error("[Chat] Could not show a {} line", kind, failure);
        }
    }

    static void showBridge(ConnectionManager.DiscordChatMessage msg, Consumer<Component> chat) {
        if (msg.reply() != null) {
            MutableComponent row = replyRow(msg);
            displayUndecorated(row, () -> chat.accept(row));
        }
        List<String> lines = splitMessageLines(msg.message());
        RankPresentation rank = bridgeRank(msg.username(), msg.discordId());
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
            if (index == lines.size() - 1 && !msg.stickers().isEmpty()) {
                var withStickers = line.copy();
                boolean first = text.isBlank();
                for (var sticker : msg.stickers()) {
                    if (!first || sticker.picture() != null) withStickers.append("\n");
                    withStickers.append(DiscordEmotes.sticker(sticker, false));
                    first = false;
                }
                line = withStickers;
            }
            Component shown = line;
            displayUndecorated(shown, () -> chat.accept(shown));
        }
    }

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

    static MutableComponent guildContinuationLine(String text) {
        return withLineMark(guildRail(), LineKind.RELAY)
                .append(Component.literal(text).withStyle(style ->
                        style.withColor(GuildLineRewriter.inGameGuildChatTextColor())));
    }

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

    static MutableComponent guildRail() {
        GuildChatMarkers.Marker bar = GuildChatMarkers.bar();
        return bar == null
                ? Component.literal("│ ").withStyle(ChatFormatting.AQUA)
                : Component.empty().append(Component.literal(bar.glyphs()).withStyle(bar.style()));
    }

    static MutableComponent guildSenderPrefix() {
        return guildPrefix(block.open == LineKind.RELAY);
    }

    static void displayGuildLine(Component line, Runnable display) {
        displayUndecorated(line, display, LineKind.RELAY);
    }

    static RankPresentation bridgeRank(String senderName, String discordId) {
        return bridgeColoringEnabled()
                ? DiscordRankService.getInstance().presentationForBridgeSender(senderName, discordId)
                : null;
    }

    static boolean bridgeColoringEnabled() {
        return RankPaint.ranksShown()
                && SeqClient.colorDiscordBridgeSetting != null
                && SeqClient.colorDiscordBridgeSetting.getValue();
    }

    static TextColor discordChatTextColor() {
        return TextColor.fromRgb(SeqClient.discordChatTextColorSetting == null
                ? GuildLineRewriter.GUILD_CHAT_COLOR
                : SeqClient.discordChatTextColorSetting.getValue());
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

    static MutableComponent replyRow(ConnectionManager.DiscordChatMessage msg) {
        DiscordReply reply = BridgeMedia.normalizeQuotedUpload(msg.reply());
        RankPresentation rank = bridgeRank(reply.name(), null);
        int accent = rank == null ? REPLY_ACCENT
                : ColorRamp.blend(RankPaint.colorFor(rank).getValue(), 0xFFFFFF, 0.34);
        int nameColor = ColorRamp.blend(accent, 0xFFFFFF, 0.42);

        EmoteTokens.Walk emotes = DiscordEmotes.setting().getValue()
                ? new EmoteTokens.Walk(reply.excerpt(), reply.emojis())
                : EmoteTokens.Walk.none();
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
        boolean filenameOnly = images.size() == 1 && images.getFirst().filename().equals(reply.excerpt());
        if (!filenameOnly && !reply.excerpt().isEmpty()) {
            row.append(Component.literal(" · ").withStyle(context.withColor(accent)))
                    .append(Component.empty().withStyle(context).append(excerpt));
        }
        for (var sticker : reply.stickers()) {
            row.append(" ").append(DiscordEmotes.sticker(sticker, true));
        }
        return row;
    }

    static boolean isReplyRow(Component message) {
        return message != null && TextRuns.<Boolean>find(message, (style, text) ->
                BRIDGE_PREFIX_FONT.equals(style.getFont()) && text.contains(REPLY_ROW_MARK)
                        ? Optional.of(true)
                        : Optional.empty()).orElse(false);
    }

    static Component cutReplyRow(Component row, Font font, int width) {
        HoverEvent detail = TextRuns.<HoverEvent>find(row, (style, text) ->
                text.equals(REPLY_ARROW) ? Optional.ofNullable(style.getHoverEvent()) : Optional.empty()).orElse(null);
        Component ellipsis = Component.literal("\u2026")
                .withStyle(Style.EMPTY.withColor(QUOTE_TEXT).withHoverEvent(detail));
        List<Component> runs = new ArrayList<>();
        TextRuns.forEach(font.substrByWidth(row, Math.max(0, width - font.width(ellipsis))),
                (style, text) -> runs.add(Component.literal(text).withStyle(style)));
        while (!runs.isEmpty() && runs.getLast().getString().isBlank()) runs.removeLast();
        if (!runs.isEmpty()) {
            Component last = runs.removeLast();
            runs.add(Component.literal(last.getString().stripTrailing()).withStyle(last.getStyle()));
        }
        MutableComponent cut = Component.empty();
        runs.forEach(cut::append);
        return cut.append(ellipsis);
    }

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

    static MutableComponent bridgeContinuationLine(String text, EmoteTokens.Walk emotes) {
        return withLineMark(continuationBar(), LineKind.BRIDGE)
                .append(DiscordEmotes.text(text, emotes, Style.EMPTY.withColor(discordChatTextColor())));
    }

    static MutableComponent bridgePrefix() {
        return alignToGuildColumn(block.open == LineKind.BRIDGE ? continuationBar() : discordMark());
    }

    public static MutableComponent bridgeLinePrefix() {
        return withLineMark(bridgePrefix(), LineKind.BRIDGE);
    }

    private static MutableComponent discordMark() {
        return pinnedMark(Component.literal(BRIDGE_ICON_GLYPH)
                .withStyle(Style.EMPTY.withFont(BRIDGE_PREFIX_FONT).withColor(DISCORD_ACCENT)), DISCORD_ACCENT);
    }

    static MutableComponent pinnedMark(Component icon, TextColor accent) {
        GuildChatMarkers.Marker marker = GuildChatMarkers.arrow();
        MutableComponent mark = Component.empty();
        if (marker != null) {
            int[] codePoints = marker.glyphs().codePoints().toArray();
            mark.append(Component.literal(new String(codePoints, 0, 1))
                    .withStyle(marker.style().withColor(accent).withoutShadow()));
        }
        return withSeparator(mark.append(icon));
    }

    private static MutableComponent continuationBar() {
        MutableComponent captured = capturedBar(DISCORD_ACCENT);
        if (captured == null) {
            return withSeparator(Component.literal(BRIDGE_CONTINUATION_GLYPH)
                    .withStyle(style -> style.withFont(BRIDGE_PREFIX_FONT).withColor(ChatFormatting.WHITE)));
        }
        return captured;
    }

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

    static MutableComponent withLineMark(Component prefix, LineKind kind) {
        String mark = kind == LineKind.BRIDGE ? BRIDGE_LINE_MARK : RELAY_LINE_MARK;
        return Component.empty()
                .append(Component.literal(mark).withStyle(MARK_STYLE))
                .append(prefix);
    }

    static LineKind lineKind(Component message) {
        if (message == null) {
            return null;
        }
        return TextRuns.<LineKind>find(message, (style, text) -> {
            if (!BRIDGE_PREFIX_FONT.equals(style.getFont())) {
                return Optional.empty();
            }
            if (text.contains(BRIDGE_LINE_MARK)) {
                return Optional.of(LineKind.BRIDGE);
            }
            return text.contains(RELAY_LINE_MARK) ? Optional.of(LineKind.RELAY) : Optional.empty();
        }).orElse(null);
    }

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
            return prefix;
        }
    }

    static MutableComponent alignPrefixToReference(
            MutableComponent prefix, Component reference, ToIntFunction<Component> width) {
        return appendAdvance(prefix, width.applyAsInt(reference) - width.applyAsInt(prefix));
    }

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

    static boolean isOwnLine(Component message) {
        return block.displaying || lineKind(message) != null || NoticeLines.topicOf(message) != null;
    }

    static void endBlocks() {
        block.open = null;
    }

    static ChatBlock openBlock() {
        return block.open;
    }

    public static void displayUndecorated(Component line, Runnable display) {
        displayUndecorated(line, display, true);
    }

    static void displayUndecorated(Component line, Runnable display, boolean opensBridgeSequence) {
        displayUndecorated(line, display, opensBridgeSequence ? LineKind.BRIDGE : null);
    }

    static void displayUndecorated(Component line, Runnable display, ChatBlock opens) {
        block.displaying = true;
        try {
            display.run();
            block.open = opens;
        } finally {
            block.displaying = false;
        }
    }

    public static void resetChatSequences() {
        block.reset();
    }
}
