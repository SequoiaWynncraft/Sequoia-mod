package com.seqwawa.seq.chat;

import static com.seqwawa.seq.chat.ChatTestFixtures.ICON_FONT;
import static com.seqwawa.seq.chat.ChatTestFixtures.ICON_GLYPHS;
import static com.seqwawa.seq.chat.ChatTestFixtures.SAPLING;
import static com.seqwawa.seq.chat.ChatTestFixtures.lookup;
import static com.seqwawa.seq.chat.ChatTestFixtures.wynncraftGuildLine;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SpaceProvider;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.serialization.JsonOps;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.images.DiscordEmotes;
import com.seqwawa.seq.images.EmoteTokens;
import com.seqwawa.seq.images.ImagePreviewSettings;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.DiscordRank;
import com.seqwawa.seq.model.DiscordReply;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.seqwawa.seq.managers.ChatManager;
import com.wynntils.core.text.StyledText;
import com.wynntils.handlers.chat.type.RecipientType;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.NicknameResolverCache;
import com.seqwawa.seq.managers.WorldSwitchChatDecorator;

class BridgeLinesTest {

    /** Captured markers are global state; clear them so test order cannot matter. */
    @BeforeEach
    void forgetCapturedMarkers() {
        GuildChatMarkers.reset();
        NicknameResolverCache.reset();
    }

    @AfterEach
    void forgetNicknameCache() {
        NicknameResolverCache.reset();
    }

    @Test
    void bridgeColoringRequiresBothTheInGameRankParentAndItsChildSetting() {
        Setting.BooleanSetting previousRanks = SeqClient.showDiscordRanksSetting;
        Setting.BooleanSetting previousBridgeColoring = SeqClient.colorDiscordBridgeSetting;
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", false);
            SeqClient.colorDiscordBridgeSetting = new Setting.BooleanSetting("color_discord_bridge", "chat", true);
            assertFalse(BridgeLines.bridgeColoringEnabled());

            SeqClient.showDiscordRanksSetting.setValue(true);
            SeqClient.colorDiscordBridgeSetting.setValue(false);
            assertFalse(BridgeLines.bridgeColoringEnabled());

            SeqClient.colorDiscordBridgeSetting.setValue(true);
            assertTrue(BridgeLines.bridgeColoringEnabled());
        } finally {
            SeqClient.showDiscordRanksSetting = previousRanks;
            SeqClient.colorDiscordBridgeSetting = previousBridgeColoring;
        }
    }

    @Test
    void usesAnIconThenAnAlignedBarForConsecutiveBridgeMessages() {
        ChatLines.decorate(Component.literal("ordinary chat"));

        Component firstPrefix = BridgeLines.bridgePrefix();
        Component bridgeLine = BridgeLines.bridgeContinuationLine("bridged line");
        BridgeLines.displayUndecorated(bridgeLine, () -> {});
        // Another mod may hand the line back late; it must not close its own block.
        ChatLines.decorate(bridgeLine);
        Component continuationPrefix = BridgeLines.bridgePrefix();

        assertEquals(BridgeLines.BRIDGE_ICON_GLYPH + " ", firstPrefix.getString());
        assertEquals(
                BridgeLines.BRIDGE_CONTINUATION_GLYPH + " ",
                continuationPrefix.getString());
        assertEquals(
                new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "discord_bridge")),
                ComponentTextEditor.flatten(firstPrefix).getFirst().style().getFont());

        ChatLines.decorate(Component.literal("interrupting chat"));
        assertEquals(
                BridgeLines.BRIDGE_ICON_GLYPH + " ",
                BridgeLines.bridgePrefix().getString());
    }

    @Test
    void consecutiveRelayedGuildMessagesUseTheBarAndKeepTheirSender() {
        GuildChatMarkers.reset();
        BridgeLines.resetChatSequences();
        try {
            Component first = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("First", null, "hello"), "hello", null);
            assertTrue(first.getString().startsWith(BridgeLines.RELAY_LINE_MARK + "➜ "));
            BridgeLines.displayGuildLine(first, () -> {});
            // A delayed display or a world-link rewrite must preserve the sequence and wrapping rail.
            Component rewritten = first.copy();
            ChatLines.decorate(rewritten);
            Component next = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("Second", null, "hi"), "hi", null);
            assertTrue(next.getString().startsWith(BridgeLines.RELAY_LINE_MARK + "│ "));
            assertTrue(next.getString().contains("Second: hi"));
            BridgeLines.displayGuildLine(next, () -> {});
            assertEquals(BridgeLines.guildPrefix(true).getString(),
                    BridgeLines.bridgeContinuationPrefixFor(next).getString());
            Component continuation = BridgeLines.guildContinuationLine("another line");
            BridgeLines.displayGuildLine(continuation, () -> {});
            assertEquals("│ ", BridgeLines.guildSenderPrefix().getString());
        } finally {
            BridgeLines.resetChatSequences();
            GuildChatMarkers.reset();
        }
    }

    @Test
    void otherChatAndChatClearingRestartTheRelayedGuildPrefix() {
        GuildChatMarkers.reset();
        BridgeLines.resetChatSequences();
        try {
            Component guild = Component.literal("relayed guild line");
            BridgeLines.displayGuildLine(guild, () -> {});
            assertEquals("│ ", BridgeLines.guildSenderPrefix().getString());
            ChatLines.decorate(Component.literal("ordinary chat"));
            assertEquals("➜ ", BridgeLines.guildSenderPrefix().getString());

            BridgeLines.displayGuildLine(guild, () -> {});
            BridgeLines.displayUndecorated(Component.literal("Discord chat"), () -> {});
            assertEquals("➜ ", BridgeLines.guildSenderPrefix().getString());
            BridgeLines.displayGuildLine(guild, () -> {});
            assertEquals(BridgeLines.BRIDGE_ICON_GLYPH + " ",
                    BridgeLines.bridgePrefix().getString());

            BridgeLines.resetChatSequences();
            assertEquals("➜ ", BridgeLines.guildSenderPrefix().getString());
        } finally {
            BridgeLines.resetChatSequences();
            GuildChatMarkers.reset();
        }
    }

    /** A bridged line stays railed after world links rebuild the component. */
    @Test
    void rewrittenBridgeLineKeepsItsRail() {
        Component bridgeLine = BridgeLines.bridgeContinuationLine("bridged line on EU3");
        BridgeLines.displayUndecorated(bridgeLine, () -> {});
        Component rewritten = WorldSwitchChatDecorator.decorate(bridgeLine, Set.of("EU"), true);

        assertNotSame(bridgeLine, rewritten);
        assertEquals(
                BridgeLines.bridgeContinuationPrefixFor(bridgeLine).getString(),
                BridgeLines.bridgeContinuationPrefixFor(rewritten).getString());
    }

    /**
     * With ranks off, every line of a Discord message keeps the Discord mark or the bar,
     * and the rail, and the message opens a block like a ranked one does.
     */
    @Test
    void aMessageWithoutRankPaintOpensABridgeBlockLikeARankedOne() {
        Setting.BooleanSetting previousRanks = SeqClient.showDiscordRanksSetting;
        BridgeLines.resetChatSequences();
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", false);
            List<Component> shown = new java.util.ArrayList<>();
            BridgeLines.showBridge(new ConnectionManager.DiscordChatMessage(
                    "MrHmar", "hello\nsecond line", "215820027700576258"), shown::add);

            assertEquals(2, shown.size());
            assertTrue(shown.get(0).getString().startsWith(
                    BridgeLines.BRIDGE_LINE_MARK + BridgeLines.BRIDGE_ICON_GLYPH + " "), shown.get(0).getString());
            assertTrue(shown.get(1).getString().startsWith(
                    BridgeLines.BRIDGE_LINE_MARK + BridgeLines.BRIDGE_CONTINUATION_GLYPH + " "), shown.get(1).getString());
            for (Component line : shown) {
                assertTrue(WynnPillGlyphs.findPills(line.getString()).isEmpty(), "no Sequoia pill: " + line.getString());
                assertNotNull(BridgeLines.bridgeContinuationPrefixFor(line), line.getString());
            }
            assertEquals(BridgeLines.BRIDGE_CONTINUATION_GLYPH + " ", BridgeLines.bridgePrefix().getString(),
                    "the next Discord message continues the block");
        } finally {
            SeqClient.showDiscordRanksSetting = previousRanks;
            BridgeLines.resetChatSequences();
        }
    }

    /**
     * Wynncraft's pack draws its guild arrow and bar, so bridge and relayed lines use them
     * before any guild line has gone by, and relayed lines still open with their mark, so
     * Wynntils does not take them for guild chat from the server.
     */
    @Test
    void bridgeAndRelayedLinesUseWynncraftsMarkersBeforeAnyGuildLine() {
        String arrow = "\uDAFF\uDFFC\uE006\uDAFF\uDFFF\uE002\uDAFF\uDFFE";
        String bar = "\uDAFF\uDFFC\uE001\uDB00\uDC06";
        FontDescription chatPrefix = new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix"));
        GuildChatMarkers.reset();
        BridgeLines.resetChatSequences();
        try {
            GuildChatMarkers.fontsLoaded((font, codePoint) -> chatPrefix.equals(font));

            Component discord = BridgeLines.bridgeSenderLine(
                    new ConnectionManager.DiscordChatMessage("Tester", "hello", "1"), "hello", SAPLING);
            BridgeLines.displayUndecorated(discord, () -> {}, true);
            Component discordNext = BridgeLines.bridgeContinuationLine("more");
            BridgeLines.resetChatSequences();
            Component relay = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("First", null, "hello"), "hello", null);
            BridgeLines.displayGuildLine(relay, () -> {});
            Component relayNext = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("Second", null, "hi"), "hi", null);

            assertTrue(discord.getString().startsWith(
                    BridgeLines.BRIDGE_LINE_MARK + "\uDAFF\uDFFC" + BridgeLines.BRIDGE_ICON_GLYPH + " "),
                    discord.getString());
            assertTrue(discordNext.getString().startsWith(BridgeLines.BRIDGE_LINE_MARK + bar), discordNext.getString());
            assertTrue(relay.getString().startsWith(BridgeLines.RELAY_LINE_MARK + arrow + " "), relay.getString());
            assertTrue(relayNext.getString().startsWith(BridgeLines.RELAY_LINE_MARK + bar), relayNext.getString());
            for (Component line : List.of(discord, discordNext, relay, relayNext)) {
                assertFalse(RecipientType.GUILD.matchPattern(StyledText.fromComponent(line)), line.getString());
            }
        } finally {
            BridgeLines.resetChatSequences();
            GuildChatMarkers.reset();
        }
    }

    // ── Rails on lines another mod rebuilt ──
    //
    // Once a Wynncraft bar has been captured, every later line of a bridge block and
    // every relayed guild line starts with that bar, in Wynncraft's font. Mods such as
    // WynnExtras rebuild a line before it reaches the chat (a visit copy for media
    // previews, an append wrapper for duplicate stacking), so the rail has to be read
    // from the line itself.

    /** The second line of a bridge block, copied run by run the way a media previewer does. */
    @Test
    void bridgeBlockLineCopiedByAnotherModKeepsItsRail() {
        withRailState(() -> {
            Component second = displayBridgeBlock().get(1);

            Component copy = copiedByVisit(second);

            assertNotNull(BridgeLines.bridgeContinuationPrefixFor(copy));
            assertEquals(
                    BridgeLines.bridgeContinuationPrefixFor(second).getString(),
                    BridgeLines.bridgeContinuationPrefixFor(copy).getString());
        });
    }

    /** The same line wrapped the way WynnExtras stacks a repeated message. */
    @Test
    void stackedBridgeBlockLineKeepsItsRail() {
        withRailState(() -> {
            Component second = displayBridgeBlock().get(1);

            Component stacked = Component.empty().append(second).append(" §7(2)");
            Component stackedCopy = Component.empty().append(copiedByVisit(second)).append(" §7(2)");

            assertNotNull(BridgeLines.bridgeContinuationPrefixFor(stacked));
            assertNotNull(BridgeLines.bridgeContinuationPrefixFor(stackedCopy));
            assertEquals(
                    BridgeLines.bridgeContinuationPrefixFor(second).getString(),
                    BridgeLines.bridgeContinuationPrefixFor(stacked).getString());
        });
    }

    /** Relayed guild lines, first of a block and later ones, copied by another mod. */
    @Test
    void relayedGuildLinesCopiedByAnotherModKeepTheirRail() {
        withRailState(() -> {
            Component first = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("First", null, "hello"), "hello", null);
            BridgeLines.displayGuildLine(first, () -> {});
            Component second = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("Second", null, "hi"), "hi", null);
            BridgeLines.displayGuildLine(second, () -> {});
            Component third = BridgeLines.guildContinuationLine("another line");
            BridgeLines.displayGuildLine(third, () -> {});

            String rail = BridgeLines.guildPrefix(true).getString();
            for (Component line : List.of(first, second, third)) {
                Component copy = copiedByVisit(line);
                assertNotNull(BridgeLines.bridgeContinuationPrefixFor(copy), line.getString());
                assertEquals(rail, BridgeLines.bridgeContinuationPrefixFor(copy).getString());
                Component stacked = Component.empty().append(copy).append(" §7(2)");
                assertEquals(rail, BridgeLines.bridgeContinuationPrefixFor(stacked).getString());
            }
        });
    }

    /**
     * Relayed lines drawn with Wynncraft's own arrow and bar must not read to Wynntils as
     * guild chat from the server. Its chat tabs would copy them into the guild tab as
     * well, and with WynnExtras' duplicate stacking on, that copy deleted the line from
     * the tab being read.
     */
    @Test
    void wynntilsDoesNotFileRelayedLinesAsGuildChatFromTheServer() {
        String arrow = "\uDAFF\uDFFC\uE006\uDAFF\uDFFF\uE002\uDAFF\uDFFE";
        String bar = "\uDAFF\uDFFC\uE001\uDB00\uDC06";
        Style wynncraft = Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withFont(new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix")));
        GuildChatMarkers.reset();
        BridgeLines.resetChatSequences();
        try {
            GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal(arrow).withStyle(wynncraft)),
                    arrow.length());
            GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal(bar).withStyle(wynncraft)),
                    bar.length());
            Component server = Component.empty()
                    .append(Component.literal(arrow).withStyle(wynncraft))
                    .append(Component.literal(" Kablob: hello").withStyle(ChatFormatting.AQUA));
            assertTrue(RecipientType.GUILD.matchPattern(StyledText.fromComponent(server)));

            Component first = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("First", null, "hello"), "hello", null);
            BridgeLines.displayGuildLine(first, () -> {});
            Component next = BridgeLines.guildSenderLine(
                    new ConnectionManager.GuildChatMessage("Second", null, "hi"), "hi", null);
            BridgeLines.displayGuildLine(next, () -> {});
            Component wrapped = BridgeLines.guildContinuationLine("another line");

            assertTrue(first.getString().contains(arrow));
            assertTrue(next.getString().contains(bar));
            for (Component line : List.of(first, next, wrapped)) {
                assertFalse(RecipientType.GUILD.matchPattern(StyledText.fromComponent(line)), line.getString());
            }
        } finally {
            BridgeLines.resetChatSequences();
            GuildChatMarkers.reset();
        }
    }

    /**
     * A busy bridge whose lines all carry an image link: chat keeps the last 100
     * messages, and a rewrap (window resize, chat width) must still find the rail of
     * the oldest one.
     */
    @Test
    void rewrapOfTheOldestBridgeLineInHistoryKeepsItsRail() {
        com.seqwawa.seq.images.ImagePreviewSettings.setting().setValue(true);
        try {
            withRailState(() -> {
                java.util.ArrayDeque<Component> history = new java.util.ArrayDeque<>();
                for (int index = 0; index < 200; index++) {
                    MutableComponent line = index == 0
                            ? BridgeLines.bridgeSenderLine(new ConnectionManager.DiscordChatMessage(
                                    "Tester", "look https://i.imgur.com/a.png", "1"),
                                    "look https://i.imgur.com/a.png", SAPLING)
                            : BridgeLines.bridgeContinuationLine("look https://i.imgur.com/" + index + ".png");
                    BridgeLines.displayUndecorated(line, () -> {
                        history.addLast(com.seqwawa.seq.images.ImagePreviews.decorate(line));
                        if (history.size() > 100) {
                            history.removeFirst();
                        }
                    }, true);
                }

                Component oldest = history.getFirst();
                assertTrue(oldest.getString().contains("[View Image]"));
                assertNotNull(BridgeLines.bridgeContinuationPrefixFor(oldest));
                assertEquals(
                        BridgeLines.bridgeContinuationPrefixFor(history.getLast()).getString(),
                        BridgeLines.bridgeContinuationPrefixFor(oldest).getString());
            });
        } finally {
            com.seqwawa.seq.images.ImagePreviewSettings.setting().reset();
        }
    }

    /**
     * Wynncraft's own guild lines, as they arrive or under the bar, wrap onto the guild rail
     * relayed lines use. Party chat and lines that only draw glyphs of the bridge font get none.
     */
    @Test
    void wynncraftGuildLinesWrapOntoTheGuildRail() {
        withRailState(() -> {
            Component decorated = GuildLineRewriter.decorateGuildChat(
                    wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "hello https://i.imgur.com/a.png"),
                    ChatTestFixtures::lookup);
            Component guildRail = BridgeLines.bridgeContinuationPrefixFor(
                    BridgeLines.guildContinuationLine("relayed"));
            assertEquals(CAPTURED_BAR, guildRail.getString());
            assertEquals(guildRail, BridgeLines.bridgeContinuationPrefixFor(decorated));
            assertEquals(guildRail, BridgeLines.bridgeContinuationPrefixFor(copiedByVisit(decorated)));
            Component underTheBar = Component.empty()
                    .append(Component.literal("[19:25:33] "))
                    .append(Component.literal(CAPTURED_BAR).withStyle(Style.EMPTY.withFont(ICON_FONT)))
                    .append(Component.literal(" ArcLeRetour: a later line"));
            assertEquals(guildRail, BridgeLines.bridgeContinuationPrefixFor(underTheBar));

            Component party = Component.empty()
                    .append(Component.literal(ICON_GLYPHS).withStyle(Style.EMPTY.withFont(ICON_FONT)
                            .withColor(0xFFFF55)))
                    .append(Component.literal(" Yearnm: party hello"));
            assertNull(BridgeLines.bridgeContinuationPrefixFor(party));
            Style bridgeFont = Style.EMPTY.withFont(
                    new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "discord_bridge")));
            Component ourFont = Component.empty()
                    .append(Component.literal(BridgeLines.BRIDGE_ICON_GLYPH + "")
                            .withStyle(bridgeFont))
                    .append(Component.literal(" ArcLeRetour: hello"));
            assertNull(BridgeLines.bridgeContinuationPrefixFor(ourFont));
            assertNull(BridgeLines.bridgeContinuationPrefixFor(Component.literal("ArcLeRetour: hello")));
        });
    }

    /**
     * The marks are space glyphs of the bridge font with no advance, so a marked line
     * measures exactly as wide as the same line without its mark, bold or not. The
     * font is the bundled {@code discord_bridge.json}, read with Minecraft's own codec.
     */
    @Test
    void theLineMarkAddsNoWidth() throws Exception {
        Map<Integer, Float> advances = new HashMap<>();
        try (var json = new InputStreamReader(
                BridgeLines.class.getResourceAsStream("/assets/seq/font/discord_bridge.json"),
                StandardCharsets.UTF_8)) {
            for (JsonElement provider : JsonParser.parseReader(json).getAsJsonObject().getAsJsonArray("providers")) {
                GlyphProviderDefinition definition = GlyphProviderDefinition.MAP_CODEC.codec()
                        .parse(JsonOps.INSTANCE, provider).getOrThrow();
                if (definition instanceof SpaceProvider.Definition space) {
                    advances.putAll(space.advances());
                }
            }
        }
        assertEquals(0f, advances.get(BridgeLines.BRIDGE_LINE_MARK.codePointAt(0)));
        assertEquals(0f, advances.get(BridgeLines.RELAY_LINE_MARK.codePointAt(0)));

        SpaceProvider spaces = new SpaceProvider(advances);
        GlyphSource bridgeGlyphs = glyphSource(codepoint -> {
            UnbakedGlyph space = spaces.getGlyph(codepoint);
            return space == null ? fixedGlyph(9) : space.bake(null);
        });
        GlyphSource text = glyphSource(codepoint -> fixedGlyph(6));
        FontDescription bridgeFont =
                new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "discord_bridge"));
        Font font = new Font(new Font.Provider() {
            @Override
            public GlyphSource glyphs(FontDescription description) {
                return bridgeFont.equals(description) ? bridgeGlyphs : text;
            }

            @Override
            public EffectGlyph effect() {
                return null;
            }
        });

        withRailState(() -> {
            displayBridgeBlock();
            List<Component> lines = List.of(
                    BridgeLines.bridgeSenderLine(
                            new ConnectionManager.DiscordChatMessage("Tester", "hello", "1"), "hello", SAPLING),
                    BridgeLines.bridgeContinuationLine("more"),
                    BridgeLines.guildSenderLine(new ConnectionManager.GuildChatMessage("First", null, "hi"), "hi", null),
                    BridgeLines.guildContinuationLine("more"));
            for (Component line : lines) {
                Component unmarked = withoutLineMarks(line);
                assertNotEquals(line.getString(), unmarked.getString(), "the line must carry a mark");
                assertEquals(font.width(unmarked), font.width(line), line.getString());
                assertEquals(
                        font.width(Component.empty().withStyle(ChatFormatting.BOLD).append(unmarked)),
                        font.width(Component.empty().withStyle(ChatFormatting.BOLD).append(line)),
                        line.getString());
            }
        });
    }

    /** {@code line} copied run by run with its marks taken out. */
    private static Component withoutLineMarks(Component line) {
        MutableComponent copy = Component.empty();
        line.visit((style, run) -> {
            String text = run.replace(BridgeLines.BRIDGE_LINE_MARK, "")
                    .replace(BridgeLines.RELAY_LINE_MARK, "");
            if (!text.isEmpty()) {
                copy.append(Component.literal(text).withStyle(style));
            }
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return copy;
    }

    /**
     * A coloured two-line Discord message, displayed the way {@code BridgeLines}
     * displays one, after Wynncraft's arrow and bar have been captured.
     */
    private static List<Component> displayBridgeBlock() {
        MutableComponent first = BridgeLines.bridgeSenderLine(
                new ConnectionManager.DiscordChatMessage("Tester", "hello\nsee https://example.com", "1"),
                "hello",
                SAPLING);
        BridgeLines.displayUndecorated(first, () -> {}, true);
        MutableComponent second = BridgeLines.bridgeContinuationLine("see https://example.com");
        BridgeLines.displayUndecorated(second, () -> {}, true);
        assertTrue(second.getString().startsWith(BridgeLines.BRIDGE_LINE_MARK + CAPTURED_BAR),
                "the second line must open with its mark, then the captured bar");
        return List.of(first, second);
    }

    @Test
    void guildStylingIsIndependentOfDiscordSettingsAndHonorsGuildDecorationGate() {
        var previousRanks = SeqClient.showDiscordRanksSetting;
        var previousChat = SeqClient.showDiscordChatSetting;
        var previousBridge = SeqClient.colorDiscordBridgeSetting;
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", false);
            SeqClient.showDiscordChatSetting = new Setting.BooleanSetting("show_discord_chat", "chat", false);
            SeqClient.colorDiscordBridgeSetting = new Setting.BooleanSetting("color_discord_bridge", "chat", false);
            assertNull(BridgeLines.guildRank("RealName"));
            assertNull(RankPaint.guildInsignia("RealName"));
            var line = BridgeLines.guildSenderLine(new ConnectionManager.GuildChatMessage("RealName", null, "hello"), "hello", null);
            assertTrue(line.getString().contains("RealName: hello"));
            assertFragmentColor(line, "hello", 0x55FFFF);
        } finally {
            SeqClient.showDiscordRanksSetting = previousRanks;
            SeqClient.showDiscordChatSetting = previousChat;
            SeqClient.colorDiscordBridgeSetting = previousBridge;
        }
    }

    @Test
    void guildPrefixesPreserveCapturedFontAndStyle() {
        GuildChatMarkers.reset();
        try {
            var style = Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("test", "guild")))
                    .withColor(ChatFormatting.AQUA);
            GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("abcd").withStyle(style)), 4);
            GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("x").withStyle(style)), 1);
            assertEquals("abcd ", BridgeLines.guildPrefix(false).getString());
            assertEquals("x", BridgeLines.guildPrefix(true).getString());
            assertEquals(style, ComponentTextEditor.flatten(BridgeLines.guildPrefix(false)).getFirst().style());
        } finally {
            GuildChatMarkers.reset();
        }
    }

    @Test
    void backendNicknameRevealsAreAppliedBeforeColouringWithoutChangingAttribution() {
        RankPresentation gradient = new RankPresentation(new DiscordRank("rank.druid", "Druid", 92),
                ColorRamp.of(List.of(0xFF0000, 0x0000FF)));
        for (boolean ranked : List.of(false, true)) for (String mode : List.of("disabled", "prepend", "replace", "keep-own")) {
            var line = BridgeLines.guildSenderLine(new ConnectionManager.GuildChatMessage("catsfield", "cat", "test"),
                    "test", ranked ? gradient : null, (name, account) -> {
                        assertEquals("cat", name.getString());
                        assertTrue(name.getSiblings().isEmpty(), "Reveal must see the complete nickname before gradient splitting");
                        assertEquals("catsfield", account);
                        return switch (mode) {
                            case "prepend" -> Component.empty()
                                    .append(Component.literal(account + "/").withStyle(name.getStyle().withItalic(false)))
                                    .append(name);
                            case "replace" -> Component.literal(account).withStyle(name.getStyle().withItalic(false));
                            default -> name; // Disabled reveal and Wynntils' keep-own-nickname exemption.
                        };
                    });
            String expected = switch (mode) { case "prepend" -> "catsfield/cat"; case "replace" -> "catsfield"; default -> "cat"; };
            assertTrue(line.getString().endsWith(expected + ": test"));
            var identity = ComponentTextEditor.flatten(line).stream()
                    .filter(fragment -> "catsfield".equals(fragment.style().getInsertion())).toList();
            assertEquals(expected, identity.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
            if (mode.equals("prepend")) assertFalse(identity.getFirst().style().isItalic());
            if (mode.equals("prepend") || mode.equals("disabled") || mode.equals("keep-own"))
                assertTrue(identity.getLast().style().isItalic());
        }
    }

    @Test
    void forwardedGuildChatUsesGuildColorAndRealNicknameIdentity() {
        var previous = SeqClient.inGameGuildChatTextColorSetting;
        try {
            SeqClient.inGameGuildChatTextColorSetting = new Setting.ColorSetting("in_game_guild_chat_text_color", "chat", 0xA1B2C3);
            var line = BridgeLines.guildSenderLine(new ConnectionManager.GuildChatMessage("RealName", "Nickname", "hello"), "hello", null);
            assertTrue(line.getString().contains("Nickname: hello"));
            assertTrue(WynnPillGlyphs.findPills(line.getString()).isEmpty());
            var identity = ComponentTextEditor.flatten(line).stream().filter(f -> f.text().equals("Nickname")).findFirst().orElseThrow().style();
            assertEquals("RealName", identity.getInsertion());
            assertEquals("RealName's nickname is Nickname",
                    ((HoverEvent.ShowText) identity.getHoverEvent()).value().getString());
            assertFragmentColor(line, "hello", 0xA1B2C3);
            assertFragmentColor(BridgeLines.guildContinuationLine("continued"), "continued", 0xA1B2C3);
        } finally {
            SeqClient.inGameGuildChatTextColorSetting = previous;
        }
    }

    @Test
    void guildContinuationSpacingMatchesTheFullPrefixAndPreservesTheMarkerFont() {
        GuildChatMarkers.reset();
        java.util.function.ToIntFunction<Component> width = component -> component.getString().codePoints()
                .map(glyph -> switch (glyph) {
                    case '➜', ' ' -> 4;
                    case '\uF8FE' -> -1;
                    default -> 1;
                }).sum();
        try {
            Component fallbackArrow = BridgeLines.guildPrefix(false);
            var fallbackBar = BridgeLines.alignPrefixToReference(
                    BridgeLines.guildPrefix(true), fallbackArrow, width);
            assertEquals(width.applyAsInt(fallbackArrow), width.applyAsInt(fallbackBar));
            assertEquals("│ " + "\uF8FD".repeat(3), fallbackBar.getString());

            var style = Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("test", "guild")))
                    .withColor(ChatFormatting.AQUA);
            GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("abcd").withStyle(style)), 4);
            GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("x").withStyle(style)), 1);
            Component arrow = BridgeLines.guildPrefix(false);
            var bar = BridgeLines.alignPrefixToReference(
                    BridgeLines.guildPrefix(true), arrow, width);
            assertEquals(width.applyAsInt(arrow), width.applyAsInt(bar));
            assertEquals("x" + "\uF8FD".repeat(7), bar.getString());
            var fragments = ComponentTextEditor.flatten(bar);
            assertEquals(style, fragments.getFirst().style());
            assertEquals(new net.minecraft.network.chat.FontDescription.Resource(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("seq", "discord_bridge")),
                    fragments.getLast().style().getFont());
        } finally {
            GuildChatMarkers.reset();
        }
    }

    @Test
    void forwardedGuildChatUsesRankAndBlankNicknameFallsBackToUsername() {
        RankPresentation rank = new RankPresentation(new DiscordRank("rank.sapling", "Sapling", 88), ColorRamp.of(0x4CB4FA));
        var line = BridgeLines.guildSenderLine(new ConnectionManager.GuildChatMessage("RealName", " ", "hello"), "hello", rank);
        assertEquals("sapling", WynnPillGlyphs.findPills(line.getString()).getFirst().label());
        assertTrue(line.getString().contains("RealName: hello"));
        assertTrue(ComponentTextEditor.flatten(line).stream().anyMatch(f -> "RealName".equals(f.style().getInsertion())));
    }

    @Test
    void forwardedGuildLineKeepsWrappingPrefixWithoutDiscordSequenceOrRedecoration() {
        var line = BridgeLines.guildSenderLine(new ConnectionManager.GuildChatMessage("RealName", null, "hello"), "hello", null);
        BridgeLines.displayGuildLine(line, () -> {
            assertTrue(line == ChatLines.decorate(line));
        });
        assertEquals(BridgeLines.guildPrefix(true).getString(),
                BridgeLines.bridgeContinuationPrefixFor(line).getString());
        var expected = BridgeLines.bridgePrefix().getString();
        BridgeLines.displayUndecorated(Component.literal("neutral"), () -> {}, false);
        assertEquals(expected, BridgeLines.bridgePrefix().getString());
    }

    @Test
    void splitsABridgedMessageIntoOneLinePerNewline() {
        // Minecraft draws an embedded break flush against the left margin, which loses
        // the marker column, so each line is displayed on its own instead.
        assertEquals(
                List.of("multi", "line", "message?"),
                BridgeLines.splitMessageLines("multi\nline\nmessage?"));
        assertEquals(List.of("a", "b"), BridgeLines.splitMessageLines("a\r\nb"));
    }

    @Test
    void dropsTrailingBlankLinesButKeepsInnerOnes() {
        // A rail drawn under nothing looks like a rendering fault; a deliberate blank
        // line inside a message does not.
        assertEquals(List.of("only"), BridgeLines.splitMessageLines("only\n\n"));
        assertEquals(List.of("top", "", "bottom"), BridgeLines.splitMessageLines("top\n\nbottom"));
        assertEquals(List.of(""), BridgeLines.splitMessageLines(""));
        assertEquals(List.of(""), BridgeLines.splitMessageLines(null));
    }

    /**
     * The later lines of a multi-line message start with the block's rail and the text right
     * after it: only the small space Wynncraft's bar leaves, no padded column, no extra space.
     */
    @Test
    void laterLinesOfAMessageStartRightAfterTheRail() {
        withRailState(() -> {
            BridgeLines.displayUndecorated(BridgeLines.bridgeLinePrefix().append("first"), () -> {});
            assertEquals(BridgeLines.BRIDGE_LINE_MARK + CAPTURED_BAR + "more",
                    BridgeLines.bridgeContinuationLine("more").getString());
            assertEquals(BridgeLines.RELAY_LINE_MARK + CAPTURED_BAR + "more",
                    BridgeLines.guildContinuationLine("more").getString());
        });
    }

    /**
     * A sender without rank paint (ranks off, bridge colouring off, or no rank) keeps the
     * Discord mark and the line mark, and is named as Wynncraft names a guild speaker.
     */
    @Test
    void bridgeLineWithoutRankPaintKeepsTheDiscordMarkAndNamesTheSenderAsGuildChatDoes() {
        BridgeLines.resetChatSequences();
        MutableComponent line = BridgeLines.bridgeSenderLine(
                new ConnectionManager.DiscordChatMessage("MrHmar", "hello", "215820027700576258"),
                "hello",
                null);

        assertEquals(BridgeLines.LineKind.BRIDGE, BridgeLines.lineKind(line));
        assertTrue(line.getString().startsWith(
                BridgeLines.BRIDGE_LINE_MARK + BridgeLines.BRIDGE_ICON_GLYPH + " "), line.getString());
        assertTrue(WynnPillGlyphs.findPills(line.getString()).isEmpty(), "no Sequoia pill");
        assertFragmentColor(line, "MrHmar", 0x00AAAA);
        assertEquals("MrHmar", ComponentTextEditor.flatten(line).stream()
                .filter(fragment -> fragment.text().equals("MrHmar")).findFirst().orElseThrow()
                .style().getInsertion());
        assertFragmentColor(line, ": ", 0x00AAAA);
        assertFragmentColor(line, "hello", 0x55FFFF);
    }

    @Test
    void colouredBridgeSenderUsesTheCompleteAnimatedGradientRamp() {
        RankPresentation gradient = new RankPresentation(
                new DiscordRank("rank.yggdrasil", "Yggdrasil", 120),
                ColorRamp.of(List.of(0x123456, 0xFFFFFF)));

        MutableComponent line = BridgeLines.bridgeSenderLine(
                new ConnectionManager.DiscordChatMessage("Name", "hello", "215820027700576258"),
                "hello",
                gradient);
        List<ComponentTextEditor.Fragment> name = ComponentTextEditor.flatten(line).stream()
                .filter(fragment -> "Name".equals(fragment.style().getInsertion()))
                .toList();

        assertEquals("Name", name.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
        assertEquals(0x123456, name.getFirst().style().getColor().getValue());
        assertEquals(0xFFFFFF, name.getLast().style().getColor().getValue());
    }

    @Test
    void rankedBridgeSenderOmitsTheRoleLabelAlreadyShownInThePill() {
        RankPresentation treant = new RankPresentation(
                new DiscordRank("rank.treant", "Treant", 80), ColorRamp.of(0x55AA55));

        MutableComponent line = BridgeLines.bridgeSenderLine(
                new ConnectionManager.DiscordChatMessage("Treant OwORawr", "wharffff"),
                "Replying to a3pki/rice field worker: wharffff",
                treant);

        assertTrue(line.getString().endsWith(" OwORawr: Replying to a3pki/rice field worker: wharffff"));
        assertFalse(line.getString().contains(" Treant OwORawr:"));
        assertEquals(
                "OwORawr",
                ComponentTextEditor.flatten(line).stream()
                        .filter(fragment -> "OwORawr".equals(fragment.text()))
                        .findFirst()
                        .orElseThrow()
                        .style()
                        .getInsertion());
    }

    @Test
    void bridgeDisplayNameOnlyRemovesACompleteMatchingRankPrefix() {
        RankPresentation treant = new RankPresentation(
                new DiscordRank("rank.treant", "Treant", 80), ColorRamp.of(0x55AA55));

        assertEquals("OwORawr", BridgeLines.bridgeDisplayName("treant OwORawr", treant));
        assertEquals("Treantor", BridgeLines.bridgeDisplayName("Treantor", treant));
        assertEquals("Treant", BridgeLines.bridgeDisplayName("Treant", treant));
    }

    @Test
    void rankedBridgeUsernameReturnsToWhiteWhenRoleColoringIsDisabled() {
        Setting.BooleanSetting previous = SeqClient.colorUsernamesSetting;
        try {
            SeqClient.colorUsernamesSetting = new Setting.BooleanSetting("color_usernames", "chat", false);
            RankPresentation rank = new RankPresentation(
                    new DiscordRank("rank.sapling", "Sapling", 88), ColorRamp.of(0x4CB4FA));

            MutableComponent line = BridgeLines.bridgeSenderLine(
                    new ConnectionManager.DiscordChatMessage("Name", "hello", "215820027700576258"),
                    "hello",
                    rank);
            TextColor stored = ComponentTextEditor.flatten(line).stream()
                    .filter(fragment -> "Name".equals(fragment.text()))
                    .findFirst()
                    .orElseThrow()
                    .style()
                    .getColor();

            assertEquals(0x4CB4FA, stored.getValue());
            assertEquals(ChatFormatting.WHITE.getColor(), RankGradientAnimation.animate(stored).getValue());
        } finally {
            SeqClient.colorUsernamesSetting = previous;
        }
    }

    @Test
    void rankedBridgePillReturnsToConfiguredDiscordChatColor() {
        Setting.BooleanSetting previousPills = SeqClient.colorRankPillsSetting;
        Setting.ColorSetting previousTextColor = SeqClient.discordChatTextColorSetting;
        try {
            SeqClient.colorRankPillsSetting = new Setting.BooleanSetting("color_rank_pills", "chat", false);
            SeqClient.discordChatTextColorSetting =
                    new Setting.ColorSetting("discord_chat_text_color", "chat", 0xA1B2C3);
            RankPresentation rank = new RankPresentation(
                    new DiscordRank("rank.sapling", "Sapling", 88), ColorRamp.of(0x4CB4FA));

            MutableComponent line = BridgeLines.bridgeSenderLine(
                    new ConnectionManager.DiscordChatMessage("Name", "hello", "215820027700576258"),
                    "hello",
                    rank);
            TextColor stored = ComponentTextEditor.flatten(line).stream()
                    .filter(fragment -> fragment.text().indexOf(WynnPillGlyphs.BACKGROUND) >= 0)
                    .findFirst()
                    .orElseThrow()
                    .style()
                    .getColor();

            assertEquals(0x4CB4FA, stored.getValue());
            assertEquals(0xA1B2C3, RankGradientAnimation.animate(stored).getValue());
        } finally {
            SeqClient.colorRankPillsSetting = previousPills;
            SeqClient.discordChatTextColorSetting = previousTextColor;
        }
    }

    @Test
    void bridgedEmoteTokensKeepTheirTextAndGetEmoteFonts() {
        var happy = new DiscordEmoji("steamhappy", 1221539839619633363L, false);
        var hype = new DiscordEmoji("seqHype", 1134143577438564402L, true);
        var msg = new ConnectionManager.DiscordChatMessage(
                "MrHmar", "gg :steamhappy: :seqHype:\nthen :seqHype: :nope:", "215820027700576258",
                List.of(happy, hype, hype));
        RankPresentation rank = new RankPresentation(
                new DiscordRank("rank.sapling", "Sapling", 88), ColorRamp.of(0x4CB4FA));

        // One walk for the message, so the second line carries on with the third entry.
        var walk = new EmoteTokens.Walk(msg.message(), msg.emojis());
        MutableComponent sender = BridgeLines.bridgeSenderLine(msg, "gg :steamhappy: :seqHype:", rank, walk);
        MutableComponent continuation = BridgeLines.bridgeContinuationLine("then :seqHype: :nope:", walk);

        assertTrue(sender.getString().endsWith(": gg :steamhappy: :seqHype:"), sender.getString());
        assertTrue(continuation.getString().endsWith("then :seqHype: :nope:"), continuation.getString());
        assertEquals(List.of(":", "steamhappy:", ":", "seqHype:"), emoteFragments(sender));
        assertEquals(List.of(":", "seqHype:"), emoteFragments(continuation));
        assertFragmentColor(continuation, " :nope:", 0x55FFFF);
    }

    @Test
    void legacyBridgeLinesWithoutEmojisAreUnchanged() {
        MutableComponent line = BridgeLines.bridgeSenderLine(
                new ConnectionManager.DiscordChatMessage("MrHmar", "gg :steamhappy:"), "gg :steamhappy:", null);
        assertEquals(List.of(), emoteFragments(line));
        assertFragmentColor(line, "gg :steamhappy:", 0x55FFFF);
    }

    private static List<String> emoteFragments(Component line) {
        return ComponentTextEditor.flatten(line).stream()
                .filter(fragment -> fragment.style().getFont() instanceof FontDescription.Resource font
                        && DiscordEmotes.claims(font.id()))
                .map(ComponentTextEditor.Fragment::text)
                .toList();
    }

    @Test
    void bridgeContinuationWithoutRankPaintKeepsTheRail() {
        MutableComponent line = BridgeLines.bridgeContinuationLine("continued");

        assertEquals(BridgeLines.LineKind.BRIDGE, BridgeLines.lineKind(line));
        assertTrue(WynnPillGlyphs.findPills(line.getString()).isEmpty(), "no Sequoia pill");
        assertFragmentColor(line, "continued", 0x55FFFF);
    }

    @Test
    void bridgeMessagesUseConfiguredDiscordTextColor() {
        Setting.ColorSetting previous = SeqClient.discordChatTextColorSetting;
        try {
            SeqClient.discordChatTextColorSetting =
                    new Setting.ColorSetting("discord_chat_text_color", "chat", 0xA1B2C3);

            MutableComponent sender = BridgeLines.bridgeSenderLine(
                    new ConnectionManager.DiscordChatMessage("MrHmar", "hello", "215820027700576258"),
                    "hello",
                    null);
            MutableComponent continuation = BridgeLines.bridgeContinuationLine("continued");

            assertFragmentColor(sender, "hello", 0xA1B2C3);
            assertFragmentColor(continuation, "continued", 0xA1B2C3);
        } finally {
            SeqClient.discordChatTextColorSetting = previous;
        }
    }

    private static void assertFragmentColor(Component component, String text, ChatFormatting expected) {
        Style style = ComponentTextEditor.flatten(component).stream()
                .filter(fragment -> fragment.text().equals(text))
                .findFirst()
                .orElseThrow()
                .style();
        assertNotNull(style.getColor());
        assertEquals(expected.getColor(), style.getColor().getValue());
    }

    private static void assertFragmentColor(Component component, String text, int expectedRgb) {
        Style style = ComponentTextEditor.flatten(component).stream()
                .filter(fragment -> fragment.text().equals(text))
                .findFirst()
                .orElseThrow()
                .style();
        assertNotNull(style.getColor());
        assertEquals(expectedRgb, style.getColor().getValue());
    }

    private static GlyphSource glyphSource(java.util.function.IntFunction<BakedGlyph> glyphs) {
        return new GlyphSource() {
            @Override
            public BakedGlyph getGlyph(int codepoint) {
                return glyphs.apply(codepoint);
            }

            @Override
            public BakedGlyph getRandomGlyph(RandomSource random, int width) {
                return fixedGlyph(width);
            }
        };
    }

    private static BakedGlyph fixedGlyph(float advance) {
        GlyphInfo info = GlyphInfo.simple(advance);
        return new BakedGlyph() {
            @Override
            public GlyphInfo info() {
                return info;
            }

            @Override
            public TextRenderable.Styled createGlyph(
                    float x, float y, int color, int shadow, Style style, float bold, float shadowOffset) {
                return null;
            }
        };
    }

    /** A Wynncraft-font continuation bar, short enough to be recognised as the bar. */
    private static final String CAPTURED_BAR = "󏿼";

    /** Runs {@code body} with Wynncraft's arrow and bar captured and a fresh chat. */
    private static void withRailState(Runnable body) {
        GuildChatMarkers.reset();
        BridgeLines.resetChatSequences();
        try {
            Style wynncraft = Style.EMPTY.withFont(ICON_FONT);
            GuildChatMarkers.observe(
                    ComponentTextEditor.flatten(Component.literal(ICON_GLYPHS).withStyle(wynncraft)),
                    ICON_GLYPHS.length());
            GuildChatMarkers.observe(
                    ComponentTextEditor.flatten(Component.literal(CAPTURED_BAR).withStyle(wynncraft)),
                    CAPTURED_BAR.length());
            assertNotNull(GuildChatMarkers.arrow());
            assertNotNull(GuildChatMarkers.bar());
            body.run();
        } finally {
            BridgeLines.resetChatSequences();
            GuildChatMarkers.reset();
        }
    }

    /** Rebuilds {@code line} run by run, keeping each run's style, as WynnExtras' media preview does. */
    private static Component copiedByVisit(Component line) {
        MutableComponent copy = Component.empty();
        line.visit((style, text) -> {
            copy.append(Component.literal(text).withStyle(style));
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return copy;
    }

    // ── Replies ──

    private static final DiscordEmoji HYPE = new DiscordEmoji("seqHype", 1134143577438564402L, true);

    private static ConnectionManager.DiscordChatMessage replyFrom(String sender, String text) {
        return new ConnectionManager.DiscordChatMessage(sender, text, null, List.of(),
                new DiscordReply("Kablob", "gg :seqHype: anyone up", List.of(HYPE)));
    }

    /**
     * What a player reads on a line: its text without the private-use marks and glyphs the mod
     * and Wynncraft draw as art, with spaces collapsed.
     */
    private static String readsAs(Component line) {
        StringBuilder bmp = new StringBuilder();
        line.getString().replaceAll("[\uE000-\uF8FF]", "").codePoints()
                .filter(codePoint -> codePoint < 0x10000).forEach(bmp::appendCodePoint);
        return bmp.toString().replaceAll("(?U)\\s+", " ").trim();
    }

    private static List<Component> shown(ConnectionManager.DiscordChatMessage msg) {
        List<Component> lines = new java.util.ArrayList<>();
        BridgeLines.showBridge(msg, lines::add);
        return lines;
    }

    @Test
    void aReplyOpensTheBlockWithAMutedExcerptAboveItsSender() {
        withRailState(() -> {
            ChatLines.decorate(Component.literal("ordinary chat"));
            List<Component> lines = shown(replyFrom("Alice", "same here"));

            assertEquals(2, lines.size());
            Component row = lines.get(0);
            Component sender = lines.get(1);
            assertEquals(BridgeLines.LineKind.BRIDGE, BridgeLines.lineKind(row), "the row is a bridge line");
            assertTrue(BridgeLines.isReplyRow(row));
            assertFalse(BridgeLines.isReplyRow(sender));
            assertTrue(row.getString().contains(BridgeLines.BRIDGE_ICON_GLYPH), "the row opens the block");
            assertFalse(sender.getString().contains(BridgeLines.BRIDGE_ICON_GLYPH), "the sender continues it");
            assertTrue(sender.getString().contains(CAPTURED_BAR), sender.getString());
            assertEquals("\u21B1 Kablob · gg :seqHype: anyone up", readsAs(row));
            assertTrue(sender.getString().endsWith("Alice: same here"), sender.getString());
            boolean text = false;
            for (ComponentTextEditor.Fragment fragment : ComponentTextEditor.flatten(row)) {
                text |= fragment.text().contains(BridgeLines.REPLY_ARROW);
                if (!text) continue;
                assertNotNull(fragment.style().getColor(), fragment.text());
                assertFalse(fragment.style().isBold(), "not bold: " + fragment.text());
            }
            assertEquals(List.of(":", "seqHype:"), emoteFragments(row), "emotes as messages show them");
        });
    }

    @Test
    void aSignedPictureOnlyExcerptUsesTheSameCompactLinkAndFilenameFallback() {
        String url = "https://cdn.discordapp.com/attachments/1/2/loot.png?ex=ab&is=cd&hm=ef&";
        var reply = new DiscordReply("Kablob", url, List.of());
        var message = new ConnectionManager.DiscordChatMessage("Alice", "nice", null, List.of(), reply);
        try {
            ImagePreviewSettings.mediaSetting().setValue(true);
            ImagePreviewSettings.setting().setValue(true);
            var row = shown(message).getFirst();
            assertEquals("↱ Kablob ▧ Image", readsAs(row));
            assertTrue(ComponentTextEditor.flatten(row).stream()
                    .anyMatch(f -> f.text().equals("Image") && ("seqimg:" + url).equals(f.style().getInsertion())));
            ImagePreviewSettings.mediaSetting().setValue(false);
            assertEquals("↱ Kablob · loot.png", readsAs(shown(message).getFirst()));
        } finally {
            ImagePreviewSettings.mediaSetting().reset();
            ImagePreviewSettings.setting().reset();
        }
    }

    @Test
    void quotedUploadsPreviewOnDemandWithoutPuttingSignedUrlsInChat() {
        var reply = DiscordReply.parse(JsonParser.parseString("""
                {"name":"Kablob","excerpt":"loot.png",
                 "media_urls":[null, "https://example.org/a.png", "https://cdn.discordapp.com/attachments/1/2/loot.png?ex=ab"]}
                """));
        var message = new ConnectionManager.DiscordChatMessage("Alice", "nice", null, List.of(), reply);
        try {
            ImagePreviewSettings.mediaSetting().setValue(true);
            ImagePreviewSettings.setting().setValue(true);
            Component row = shown(message).getFirst();
            assertEquals("↱ Kablob ▧ Image", readsAs(row));
            var fragments = ComponentTextEditor.flatten(row);
            var label = fragments.stream().filter(f -> f.text().equals("Image")).findFirst().orElseThrow().style();
            var icon = fragments.stream().filter(f -> f.text().equals("▧")).findFirst().orElseThrow().style();
            assertEquals(label.getInsertion(), icon.getInsertion());
            assertEquals(label.getClickEvent(), icon.getClickEvent());
            var detail = fragments.stream().filter(f -> f.text().contains("Kablob"))
                    .findFirst().orElseThrow().style().getHoverEvent();
            assertTrue(((HoverEvent.ShowText) detail).value().getString().endsWith("loot.png"));
            assertEquals("seqimg:https://cdn.discordapp.com/attachments/1/2/loot.png?ex=ab", label.getInsertion());
            assertNotNull(label.getClickEvent());
            var caption = new DiscordReply("Kablob", "look at this drop!", List.of(), reply.mediaUrls());
            Component captioned = shown(new ConnectionManager.DiscordChatMessage(
                    "Alice", "nice", null, List.of(), caption)).getFirst();
            assertEquals("↱ Kablob ▧ Image · look at this drop!", readsAs(captioned));
            ImagePreviewSettings.setting().setValue(false);
            assertEquals("↱ Kablob · loot.png", readsAs(shown(message).getFirst()));
            ImagePreviewSettings.setting().setValue(true);
            ImagePreviewSettings.mediaSetting().setValue(false);
            assertEquals("↱ Kablob · loot.png", readsAs(shown(message).getFirst()));
        } finally {
            ImagePreviewSettings.mediaSetting().reset();
            ImagePreviewSettings.setting().reset();
        }
    }

    @Test
    void hoveringAReplyRowShowsTheWholeExcerpt() {
        Component row = shown(replyFrom("Alice", "same here")).getFirst();
        HoverEvent hover = ComponentTextEditor.flatten(row).stream()
                .filter(fragment -> fragment.text().contains("Kablob"))
                .findFirst().orElseThrow().style().getHoverEvent();
        assertTrue(hover instanceof HoverEvent.ShowText, String.valueOf(hover));
        Component detail = ((HoverEvent.ShowText) hover).value();
        assertEquals("Kablob\ngg :seqHype: anyone up", detail.getString());
        assertEquals(emoteFragments(row), emoteFragments(detail));
    }

    /**
     * A reply row holds what it shows and nothing else, so a copy reads as it looks. Two people
     * answering one message get the same row, as Discord shows them; when a player turns on
     * WynnExtras' duplicate stacking, it may fold those rows like any other repeated line.
     */
    @Test
    void aReplyRowHoldsOnlyWhatItShows() {
        Component first = shown(replyFrom("Alice", "same here")).getFirst();
        Component second = shown(replyFrom("Bob", "same here")).getFirst();

        assertEquals("\u21B1 Kablob · gg :seqHype: anyone up", readsAs(first));
        assertEquals(readsAs(first), readsAs(second));
        assertFalse(first.getString().chars().anyMatch(c -> c == 0x200B || c == 0x200C), "no hidden characters");
    }

    @Test
    void aReplyRowLooksTheSameWithRanksOnAndOff() {
        Setting.BooleanSetting previousRanks = SeqClient.showDiscordRanksSetting;
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", true);
            BridgeLines.resetChatSequences();
            Component withRanks = shown(replyFrom("Alice", "same here")).getFirst();
            SeqClient.showDiscordRanksSetting.setValue(false);
            BridgeLines.resetChatSequences();
            Component withoutRanks = shown(replyFrom("Alice", "same here")).getFirst();
            assertEquals(ComponentTextEditor.flatten(withRanks), ComponentTextEditor.flatten(withoutRanks));
        } finally {
            SeqClient.showDiscordRanksSetting = previousRanks;
            BridgeLines.resetChatSequences();
        }
    }

    @Test
    void aReplyRowHonoursTheEmoteSwitch() {
        boolean previous = DiscordEmotes.setting().getValue();
        try {
            DiscordEmotes.setting().setValue(false);
            Component row = shown(replyFrom("Alice", "same here")).getFirst();
            assertEquals(List.of(), emoteFragments(row));
            assertEquals("\u21B1 Kablob · gg :seqHype: anyone up", readsAs(row));
        } finally {
            DiscordEmotes.setting().setValue(previous);
        }
    }

    @Test
    void aReplyToAMessageWithNoTextNamesItsAuthorOnly() {
        Component row = shown(new ConnectionManager.DiscordChatMessage(
                "Alice", "nice", null, List.of(), new DiscordReply("Kablob", "", List.of()))).getFirst();
        assertEquals("\u21B1 Kablob", readsAs(row));
    }

    @Test
    void aMessageWithoutAReplyShowsNoRow() {
        List<Component> lines = shown(new ConnectionManager.DiscordChatMessage("Alice", "hi", null, List.of()));
        assertEquals(1, lines.size());
        assertFalse(BridgeLines.isReplyRow(lines.getFirst()));
    }

    @Test
    void aStackedOrCopiedReplyRowIsStillAReplyRow() {
        Component row = shown(replyFrom("Alice", "same here")).getFirst();
        assertTrue(BridgeLines.isReplyRow(Component.empty().append(row).append(" §7(2)")));
        assertTrue(BridgeLines.isReplyRow(copiedByVisit(row)));
    }

    /**
     * The curve is the row's own {@code ↱}, drawn by the bridge font. Only that character: the
     * bridge font has no space glyph, so the space after it stays in the default font.
     */
    @Test
    void aReplyRowDrawsItsArrowAsTheCurve() {
        List<ComponentTextEditor.Fragment> fragments =
                ComponentTextEditor.flatten(shown(replyFrom("Alice", "same here")).getFirst());
        int at = fragments.indexOf(fragments.stream()
                .filter(fragment -> fragment.text().contains(BridgeLines.REPLY_ARROW)).findFirst().orElseThrow());

        assertEquals(BridgeLines.REPLY_ARROW, fragments.get(at).text());
        Style curve = fragments.get(at).style();
        assertEquals(BRIDGE_FONT, curve.getFont());
        assertEquals(fragments.stream().filter(f -> f.text().contains("gg ")).findFirst().orElseThrow()
                .style().getColor(), curve.getColor(), "the connector uses the quote colour");
        assertFalse(curve.applyTo(Style.EMPTY.withBold(true)).isBold(), "bold off, even under a bold line");
        assertNotNull(curve.getHoverEvent(), "hovering the curve shows the excerpt too");
        assertTrue(fragments.get(at + 1).text().startsWith(" Kablob"), fragments.get(at + 1).text());
        assertNotEquals(BRIDGE_FONT, fragments.get(at + 1).style().getFont());
    }

    /** Copying a reply row gives the same text as before the curve: only the font changed. */
    @Test
    void aReplyRowCopiesAsItsText() {
        BridgeLines.resetChatSequences();
        assertEquals(" ↱ Kablob · gg :seqHype: anyone up",
                shown(replyFrom("Alice", "same here")).getFirst().getString());
    }

    /** The thread and image glyphs share the same nine-pixel chat baseline. */
    @Test
    void theBridgeFontDrawsTheReplyArrowAsTheCurve() throws Exception {
        BitmapProvider.Definition curve = null;
        try (var json = new InputStreamReader(
                BridgeLines.class.getResourceAsStream("/assets/seq/font/discord_bridge.json"),
                StandardCharsets.UTF_8)) {
            for (JsonElement provider : JsonParser.parseReader(json).getAsJsonObject().getAsJsonArray("providers")) {
                if (GlyphProviderDefinition.MAP_CODEC.codec().parse(JsonOps.INSTANCE, provider).getOrThrow()
                                instanceof BitmapProvider.Definition bitmap
                        && Arrays.stream(bitmap.codepointGrid()).flatMapToInt(Arrays::stream)
                                .anyMatch(codePoint -> codePoint == BridgeLines.REPLY_ARROW.codePointAt(0))) {
                    curve = bitmap;
                }
            }
        }
        assertNotNull(curve, "no bitmap in the bridge font draws U+21B1");
        assertEquals(Identifier.fromNamespaceAndPath("seq", "font/reply.png"), curve.file());
        assertEquals(8, curve.ascent());
        assertEquals(9, curve.height());
        BufferedImage image = ImageIO.read(Objects.requireNonNull(
                BridgeLines.class.getResourceAsStream("/assets/seq/textures/font/reply.png")));
        assertEquals(18, image.getWidth());
        assertEquals(9, image.getHeight());
    }

    private static final FontDescription BRIDGE_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "discord_bridge"));

    @Test
    void aLineThatFailsToShowDoesNotReachTheSocketListener() {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> BridgeLines.showSafely("Discord", () -> {
            throw new IllegalStateException("another mod's chat hook failed");
        }));
    }
}
