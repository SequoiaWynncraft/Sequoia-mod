package com.seqwawa.seq.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import com.seqwawa.seq.images.EmoteLineView;
import com.seqwawa.seq.images.ImagePreviewSettings;
import com.seqwawa.seq.managers.ChatServicesFixture;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.NicknameResolverCache;
import com.seqwawa.seq.managers.PrivateMessageGuildTagView;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.DiscordReply;
import com.seqwawa.seq.model.RankProfilesResponse;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.utils.TextRuns;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class ChatLinesTest {

    private static final Path RECORD = Path.of("src/test/resources/chat/chat-lines.txt");
    private static final int[] WIDTHS = {320, 120};
    private static final FormattedCharSequence CONTINUATION_INDENT = FormattedCharSequence.codepoint(32, Style.EMPTY);

    private static final FontDescription ICON_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("wynncraft", "cp"));
    private static final FontDescription BADGE_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("wynncraft", "bp"));
    private static final FontDescription BRIDGE_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "discord_bridge"));
    private static final FontDescription NOTICE_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("seq", "notice"));
    private static final FontDescription CHAT_PREFIX_FONT =
            new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix"));
    private static final String ARROW_GLYPHS = "󏿼􏿿";
    private static final String BAR_GLYPHS = "󟿼";
    private static final String BADGE_GEOMETRY = " ";
    private static final String PARTY_GLYPHS = "󏿼􏿿􏿾";
    private static final int GUILD_AQUA = 0x55FFFF;
    private static final int DARK_AQUA = 0x00AAAA;
    private static final int PARTY_YELLOW = 0xFFFF55;
    private static final int PARTY_GOLD = 0xFFAA00;

    private final List<String> record = new ArrayList<>();
    private final Font font = testFont();
    private final PrivateMessageGuildTagView guildTags = new PrivateMessageGuildTagView(() -> {});
    private final EmoteLineView emoteLines = new EmoteLineView(() -> {});

    @Test
    void everyKindOfLineLooksAsRecorded() throws IOException {
        withClientLanguage(() -> withChatSettings(true, () -> {
            try (var services = ChatServicesFixture.install(ranks(), "ArcLeRetour", "pat_crafter07", "Yearnm")) {
                playChat();
            }
        }));

        String actual = String.join("\n", record) + "\n";
        String expected = Files.exists(RECORD) ? Files.readString(RECORD, StandardCharsets.UTF_8) : "";
        if (!expected.equals(actual)) {
            Path written = Path.of("build/chat-lines.actual.txt");
            Files.createDirectories(written.getParent());
            Files.writeString(written, actual, StandardCharsets.UTF_8);
        }
        assertEquals(expected, actual, "chat changed; the new output is in build/chat-lines.actual.txt");
    }

    @Test
    void revealOnlyChangesLayoutAndCanBeToggledOnStoredMessages() {
        withClientLanguage(() -> withChatSettings(false, () -> {
            var setting = SeqClient.revealNicknamesSetting;
            assertFalse(setting.getDefaultValue());
            Style nick = Style.EMPTY.withColor(0xFFFFFF).withItalic(true)
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("Red Fox’s real name is PinePilot")))
                    .withClickEvent(new ClickEvent.SuggestCommand("/msg PinePilot "));
            var packet = new ClientboundSystemChatPacket(Component.empty()
                    .append(Component.literal("Red Fox").withStyle(nick)).append(": hello"), false);
            String original = styledFragments(packet.content());
            setting.setValue(false);
            Component added = ChatLines.decorate(packet.content());
            var stored = TestChatMessages.message(0, added, null);
            assertEquals("Red Fox: hello", visible(layout(stored)));
            setting.setValue(true);
            assertEquals(original, styledFragments(ChatLines.decorate(packet.content())));
            var line = layout(stored);
            assertEquals("Red Fox PinePilot: hello", visible(line));
            line.accept((index, style, point) -> {
                if (point == 'R') assertEquals(nick, style);
                if (point == 'P') {
                    assertFalse(style.isItalic());
                    assertEquals(nick.getHoverEvent(), style.getHoverEvent());
                    assertEquals(nick.getClickEvent(), style.getClickEvent());
                    int color = style.getColor().getValue();
                    assertTrue(color > 0x888888 && color < 0xDDDDDD);
                }
                return true;
            });
            assertEquals(original, styledFragments(packet.content()));
            assertSame(added, stored.content());
            assertEquals(original, styledFragments(stored.content()));
            setting.setValue(false);
            assertEquals("Red Fox: hello", visible(layout(stored)));
        }));
    }

    private FormattedCharSequence layout(GuiMessage stored) {
        return ChatLines.split(stored, font, 320, guildTags, emoteLines, this::vanillaSplit).getFirst();
    }

    @Test
    void theRevealedNameWrapsUnderTheGuildRail() {
        withClientLanguage(() -> withChatSettings(false, () -> {
            SeqClient.revealNicknamesSetting.setValue(true);
            GuildChatMarkers.fontsLoaded((font, point) -> true);
            var nick = Component.literal("Bee").withStyle(Style.EMPTY.withItalic(true).withInsertion("PinePilot"));
            var content = BridgeLines.guildPrefix(false).append(nick).append(": ready at the gate?");
            var stored = TestChatMessages.message(0, content, null);
            var lines = ChatLines.split(stored, font, 80, guildTags, emoteLines, this::vanillaSplit);
            assertTrue(lines.size() > 1);
            assertTrue(lines.stream().map(ChatLinesTest::visible).anyMatch(text -> text.contains("PinePilot")));
            for (var row : lines.subList(1, lines.size())) {
                assertTrue(visible(row).startsWith(GuildChatMarkers.bar().glyphs()));
            }
        }));
    }

    @Test
    void serverAndClientWrapsShareOneGuildBar() {
        withClientLanguage(() -> withChatSettings(false, () -> {
            GuildChatMarkers.fontsLoaded((font, point) -> true);
            var bar = GuildChatMarkers.bar();
            var content = BridgeLines.guildPrefix(false).append("Defense is Very\n")
                    .append(Component.literal(bar.glyphs()).withStyle(bar.style()))
                    .append(" Low and the next line also wraps in narrow chat");
            var stored = TestChatMessages.message(0, content, null);
            for (int width : List.of(320, 100)) {
                var lines = ChatLines.split(stored, font, width, guildTags, emoteLines, this::vanillaSplit);
                assertTrue(lines.stream().map(ChatLinesTest::visible).anyMatch(t -> t.startsWith(bar.glyphs() + "Low")));
                for (var row : lines.subList(1, lines.size())) {
                    String text = visible(row);
                    assertTrue(text.startsWith(bar.glyphs()), text);
                    assertEquals(0, text.lastIndexOf(bar.glyphs()), text);
                }
            }
        }));
    }

    @Test
    void relayedBlocksUseWynncraftsMarkersWhetherOrNotRanksAreShown() {
        List<String> withRanks = relayMarkersAfterGuildLines(true).stream().distinct().toList();
        List<String> withoutRanks = relayMarkersAfterGuildLines(false).stream().distinct().toList();

        String markerFont = " " + Style.EMPTY.withFont(ICON_FONT);
        assertEquals(List.of(
                        "arrow " + quote(ARROW_GLYPHS) + markerFont,
                        "rail " + quote(BAR_GLYPHS) + markerFont,
                        "bar " + quote(BAR_GLYPHS) + markerFont),
                withRanks,
                "a relayed block takes the arrow, rails and bar from the guild lines above it");
        assertEquals(withRanks, withoutRanks);
    }

    @Test
    void guildLinesStayUntouchedWhileRanksAreHidden() {
        Component line = wynncraftGuildLine(ARROW_GLYPHS, "RECRUITER", "ArcLeRetour", "ArcLeRetour", "hello");
        Component[] decorated = new Component[1];
        withClientLanguage(() -> withChatSettings(false, () -> {
            try (var services = ChatServicesFixture.install(ranks(), "ArcLeRetour")) {
                decorated[0] = ChatLines.decorate(line);
            }
        }));

        assertEquals(styledFragments(line), styledFragments(decorated[0]));
    }

    private List<String> relayMarkersAfterGuildLines(boolean ranks) {
        List<String> markers = new ArrayList<>();
        withClientLanguage(() -> withChatSettings(ranks, () -> {
            try (var services = ChatServicesFixture.install(ranks(), "ArcLeRetour", "pat_crafter07", "Yearnm")) {
                ChatLines.decorate(wynncraftGuildLine(
                        ARROW_GLYPHS, "RECRUITER", "EightySix", "ArcLeRetour", "anyone on EU3?"));
                ChatLines.decorate(wynncraftGuildLine(
                        BAR_GLYPHS, "CAPTAIN", "pat_crafter07", "pat_crafter07", "me"));
                BridgeLines.showRelay(new ConnectionManager.GuildChatMessage(
                        "Yearnm", null,
                        "a first line long enough that the narrow chat has to wrap it onto a rail\nsecond"),
                        relayed -> {
                            GuiMessage stored = TestChatMessages.message(0, ChatLines.decorate(relayed), null);
                            List<FormattedCharSequence> wrapped =
                                    ChatLines.split(stored, font, 120, guildTags, emoteLines, this::vanillaSplit);
                            for (int index = 0; index < wrapped.size(); index++) {
                                String kind = index > 0 ? "rail" : markers.isEmpty() ? "arrow" : "bar";
                                StringBuilder glyphs = new StringBuilder();
                                Style[] style = {null};
                                wrapped.get(index).accept((position, runStyle, codePoint) -> {
                                    if (ICON_FONT.equals(runStyle.getFont())) {
                                        glyphs.appendCodePoint(codePoint);
                                        style[0] = runStyle;
                                    }
                                    return true;
                                });
                                markers.add(kind + " " + quote(glyphs.toString()) + " " + style[0]);
                            }
                        });
            }
        }));
        return markers;
    }

    private static String styledFragments(Component component) {
        return runs(Language.getInstance().getVisualOrder(component));
    }

    private void playChat() {
        bridge("before markers", new ConnectionManager.DiscordChatMessage(
                "Tester", "first block before any guild line\nits second line", "111"));
        show("guild line with timestamp and nick reveal", wynncraftGuildLine(
                ARROW_GLYPHS, "RECRUITER", "EightySix", "ArcLeRetour", "anyone on EU3? https://i.imgur.com/a.png"));
        show("guild line under the bar", wynncraftGuildLine(
                BAR_GLYPHS, "CAPTAIN", "pat_crafter07", "pat_crafter07", "me, on NA12 now"));
        show("party line", partyLine("pat_crafter07", "ready when you are"));
        show("private message", Component.empty()
                .append(Component.literal("[19:26:01] "))
                .append(Component.literal("Yearnm  You: ").withStyle(Style.EMPTY.withColor(0xDDCC99)))
                .append(Component.literal("see you on AS2").withStyle(Style.EMPTY.withColor(0xDDCC99))));
        bridge("bridge block of three", new ConnectionManager.DiscordChatMessage(
                "Treant Tester",
                "hello from NA2 :wave:\nsee https://i.imgur.com/b.png\n"
                        + "and a third line long enough that the narrow chat has to wrap it twice over",
                "111",
                List.of(new DiscordEmoji("wave", 1234567890L, false))));
        show("ordinary system line", Component.literal("Your guild captured Detlas")
                .withStyle(Style.EMPTY.withColor(0xFF5555)));
        relay("relay block", new ConnectionManager.GuildChatMessage(
                "Yearnm", "Nunot", "first relayed line\nsecond relayed line"));
        relay("relay, next sender", new ConnectionManager.GuildChatMessage(
                "ArcLeRetour", null, "and a reply long enough that the narrow chat wraps it onto a rail"));
        bridge("bridge after relay", new ConnectionManager.DiscordChatMessage(
                "Tester", "back on the bridge with a line long enough to wrap at the narrow width", "111"));
        bridge("neutral bridge sender", new ConnectionManager.DiscordChatMessage(
                "Stranger", "hi there\nfrom someone without a rank", "999"));
        show("system line after a neutral sender", Component.literal("Party finder: 3 open"));
        bridge("bridge after a system line", new ConnectionManager.DiscordChatMessage(
                "Tester", "starts a new block", "111"));

        GuildChatMarkers.fontsLoaded((font, codePoint) -> CHAT_PREFIX_FONT.equals(font));
        BridgeLines.resetChatSequences();
        bridge("with Wynncraft's pack, before any guild line", new ConnectionManager.DiscordChatMessage(
                "Stranger", "hi there\nfrom someone without a rank", "999"));
        relay("with Wynncraft's pack, relay", new ConnectionManager.GuildChatMessage(
                "Yearnm", null, "relayed before any guild line\nand its second line"));

        DiscordReply reply = new DiscordReply(
                "Stranger", "hi there :wave: who is up for a raid tonight?", List.of(WAVE));
        bridge("reply", new ConnectionManager.DiscordChatMessage("Tester", "me", "111", List.of(), reply));
        bridge("second reply to the same message",
                new ConnectionManager.DiscordChatMessage("Yearnm", "me too", "222", List.of(), reply));

        notice("notice opens a block", NoticeTopic.CONNECTION.normal("Already connected/connecting."));
        notice("notice of the same topic", NoticeTopic.CONNECTION.normal("Connected as Tester"));
        notice("error notice", NoticeTopic.CONNECTION.error(
                "Could not reconnect automatically. Run /seq connect manually."));
        notice("notice of another topic", NoticeTopic.PARTY.error("Role must be one of: DPS, Healer, Tank, Other."));
        bridge("bridge after a notice", new ConnectionManager.DiscordChatMessage("Tester", "between notices", "111"));
        notice("notice after a bridge line", NoticeTopic.PARTY.normal("Dismissed party invite for #7."));
        show("guild line between notices", wynncraftGuildLine(
                ARROW_GLYPHS, "RECRUITER", "ArcLeRetour", "ArcLeRetour", "and a guild line"));
        notice("long notice after a guild line", NoticeTopic.UPDATE.normal(
                "Sequoia is outdated. Some guild war tracking may not work until you update to 1.18.0."));
        notice("prompt and its buttons", NoticeTopic.WORLD.normal("Share Loot bombs with Tester?")
                .then(Component.literal("[Share]").withStyle(Style.EMPTY.withColor(0x55FF55)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand(
                                "/seq bomb _share abc")))));
        notice("notice on several lines", NoticeTopic.PARTY.normal("Open Sequoia parties (1):\nNOTG 1/4 | Tester"));
    }

    private static final DiscordEmoji WAVE = new DiscordEmoji("wave", 1234567890L, false);

    @Test
    void aReplyRowStaysOneRowCutToTheChatsWidth() {
        DiscordReply reply = new DiscordReply("Stranger", "abcdef ".repeat(20).strip(), List.of());
        List<Component> lines = new ArrayList<>();
        withClientLanguage(() -> withChatSettings(true, () -> {
            try (var services = ChatServicesFixture.install(ranks(), "ArcLeRetour")) {
                BridgeLines.showBridge(
                        new ConnectionManager.DiscordChatMessage("Tester", "me", "111", List.of(), reply), lines::add);
                GuiMessage row = TestChatMessages.message(0, ChatLines.decorate(lines.getFirst()), null);
                List<Integer> widths = new ArrayList<>(List.of(1000, 320, 60));
                for (int width = 120; width < 160; width++) widths.add(width);
                for (int width : widths) {
                    List<FormattedCharSequence> laidOut =
                            ChatLines.split(row, font, width, guildTags, emoteLines, this::vanillaSplit);
                    assertEquals(1, laidOut.size(), "one row at " + width);
                    String text = visible(laidOut.getFirst());
                    assertTrue(font.width(laidOut.getFirst()) <= width, "fits " + width + ": " + text);
                    assertEquals(width < 1000, text.endsWith("\u2026"), "cut at " + width + ": " + text);
                    assertTrue(!text.endsWith(" \u2026"), "the ellipsis follows a word: " + text);
                    laidOut.getFirst().accept((index, style, point) -> {
                        if (point == 0x2026) {
                            assertTrue(style.getHoverEvent() instanceof HoverEvent.ShowText detail
                                    && detail.value().getString().contains(reply.excerpt()));
                        }
                        return true;
                    });
                    assertTrue(text.contains(width > 60 ? "\u21B1 Stranger" : "\u21B1 "), text);
                }
            }
        }));
    }

    private static String visible(FormattedCharSequence line) {
        StringBuilder text = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            text.appendCodePoint(codePoint);
            return true;
        });
        return text.toString();
    }

    private List<FormattedCharSequence> vanillaSplit(GuiMessage message, Font font, int width) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        font.getSplitter().splitLines(message.content(), width, Style.EMPTY, (text, continuation) -> {
            FormattedCharSequence line = Language.getInstance().getVisualOrder(text);
            lines.add(continuation ? FormattedCharSequence.composite(CONTINUATION_INDENT, line) : line);
        });
        return lines.isEmpty() ? new ArrayList<>(List.of(FormattedCharSequence.EMPTY)) : lines;
    }

    private void bridge(String label, ConnectionManager.DiscordChatMessage msg) {
        BridgeLines.showBridge(msg, numbered(label));
    }

    private void notice(String label, Notice notice) {
        NoticeLines.display(notice, numbered(label));
    }

    private void relay(String label, ConnectionManager.GuildChatMessage msg) {
        BridgeLines.showRelay(msg, numbered(label));
    }

    private Consumer<Component> numbered(String label) {
        int[] index = {0};
        return line -> show(label + " #" + ++index[0], line);
    }

    private void show(String label, Component message) {
        Component decorated = ChatLines.decorate(message);
        record.add("== " + label);
        record.add("text: " + decorated.getString());
        record.add("styled:");
        TextRuns.forEach(decorated, (style, text) -> {
            record.add("  " + quote(text) + " " + style);
        });
        GuiMessage stored = TestChatMessages.message(0, decorated, null);
        for (int width : WIDTHS) {
            record.add("wrapped at " + width + ":");
            for (FormattedCharSequence line
                    : ChatLines.split(stored, font, width, guildTags, emoteLines, this::vanillaSplit)) {
                record.add("  | " + runs(line));
            }
        }
    }

    private static Component wynncraftGuildLine(
            String marker, String rank, String nick, String username, String body) {
        String name = nick.equals(username) ? nick : nick + "§c(" + username + ")§f";
        return Component.empty()
                .append(Component.literal("[19:25:32] "))
                .append(Component.literal(marker).withStyle(Style.EMPTY.withFont(ICON_FONT)))
                .append(Component.literal(" "))
                .append(Component.literal(BADGE_GEOMETRY).withStyle(Style.EMPTY.withFont(BADGE_FONT)))
                .append(Component.literal(WynnPillGlyphs.encodePlainPill(rank))
                        .withStyle(Style.EMPTY.withFont(BADGE_FONT).withColor(0x000000)))
                .append(Component.literal(" "))
                .append(Component.literal(name).withStyle(Style.EMPTY.withColor(DARK_AQUA).withInsertion(username)))
                .append(Component.literal(":").withStyle(Style.EMPTY.withColor(DARK_AQUA)))
                .append(Component.literal(" " + body).withStyle(Style.EMPTY.withColor(GUILD_AQUA)));
    }

    private static Component partyLine(String name, String body) {
        return Component.empty()
                .append(Component.literal("[19:25:40] "))
                .append(Component.literal(PARTY_GLYPHS).withStyle(Style.EMPTY.withFont(ICON_FONT).withColor(PARTY_YELLOW)))
                .append(Component.literal(" ").withStyle(Style.EMPTY.withColor(PARTY_YELLOW)))
                .append(Component.literal(name).withStyle(Style.EMPTY.withColor(PARTY_GOLD).withInsertion(name)))
                .append(Component.literal(":").withStyle(Style.EMPTY.withColor(PARTY_GOLD)))
                .append(Component.literal(" " + body).withStyle(Style.EMPTY.withColor(PARTY_YELLOW)));
    }

    private static RankProfilesResponse ranks() {
        var catalog = new RankProfilesResponse.Catalog(
                List.of(
                        role("rank.sapling", "Sapling", 88, new RankProfilesResponse.RoleColors("#4CB4FA", null, null)),
                        role("rank.druid", "Druid", 92,
                                new RankProfilesResponse.RoleColors("#D7BCEA", "#8E44AD", null)),
                        role("rank.treant", "Treant", 104,
                                new RankProfilesResponse.RoleColors("#1B9056", null, null))),
                List.of(),
                List.of());
        return new RankProfilesResponse(1, catalog, List.of(
                profile(null, "ArcLeRetour", "rank.sapling"),
                profile(null, "pat_crafter07", "rank.druid"),
                profile(null, "Yearnm", "rank.sapling"),
                profile(new RankProfilesResponse.DiscordIdentity("111", "tester", "Tester", null),
                        "TesterMC", "rank.treant")));
    }

    private static RankProfilesResponse.RoleDefinition role(
            String key, String label, int position, RankProfilesResponse.RoleColors colors) {
        return new RankProfilesResponse.RoleDefinition(key, label, "progression_rank", null, null, position, colors);
    }

    private static RankProfilesResponse.Profile profile(
            RankProfilesResponse.DiscordIdentity discord, String minecraft, String rank) {
        String uuid = java.util.UUID.nameUUIDFromBytes(minecraft.getBytes(StandardCharsets.UTF_8)).toString();
        return new RankProfilesResponse.Profile(
                discord,
                new RankProfilesResponse.MinecraftIdentity(uuid, minecraft),
                List.of(rank),
                List.of(),
                new RankProfilesResponse.Summary(rank, null, null, null, null));
    }

    private static void withClientLanguage(Runnable body) {
        Language previous = Language.getInstance();
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String fallback) {
                return previous.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return previous.has(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return FormattedBidiReorder.reorder(text, false);
            }
        });
        try {
            body.run();
        } finally {
            Language.inject(previous);
        }
    }

    private static void withChatSettings(boolean ranks, Runnable body) {
        Map<String, Setting.BooleanSetting> previous = new HashMap<>();
        previous.put("ranks", SeqClient.showDiscordRanksSetting);
        previous.put("insignia", SeqClient.showChatInsigniasSetting);
        previous.put("bridge", SeqClient.colorDiscordBridgeSetting);
        previous.put("party", SeqClient.colorPartyChatSetting);
        previous.put("worlds", SeqClient.linkWorldNamesSetting);
        boolean reveal = SeqClient.revealNicknamesSetting.getValue();
        boolean previews = ImagePreviewSettings.setting().getValue();
        boolean emotes = DiscordEmotes.setting().getValue();
        GuildChatMarkers.reset();
        NicknameResolverCache.reset();
        BridgeLines.resetChatSequences();
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", ranks);
            SeqClient.showChatInsigniasSetting = new Setting.BooleanSetting("show_chat_insignias", "chat", true);
            SeqClient.colorDiscordBridgeSetting = new Setting.BooleanSetting("color_discord_bridge", "chat", true);
            SeqClient.colorPartyChatSetting = new Setting.BooleanSetting("color_party_chat", "chat", true);
            SeqClient.linkWorldNamesSetting = new Setting.BooleanSetting("link_world_names", "chat", true);
            ImagePreviewSettings.setting().setValue(true);
            DiscordEmotes.setting().setValue(true);
            body.run();
        } finally {
            SeqClient.revealNicknamesSetting.setValue(reveal);
            SeqClient.showDiscordRanksSetting = previous.get("ranks");
            SeqClient.showChatInsigniasSetting = previous.get("insignia");
            SeqClient.colorDiscordBridgeSetting = previous.get("bridge");
            SeqClient.colorPartyChatSetting = previous.get("party");
            SeqClient.linkWorldNamesSetting = previous.get("worlds");
            ImagePreviewSettings.setting().setValue(previews);
            DiscordEmotes.setting().setValue(emotes);
            GuildChatMarkers.reset();
            NicknameResolverCache.reset();
            BridgeLines.resetChatSequences();
        }
    }

    private static String runs(FormattedCharSequence line) {
        StringBuilder out = new StringBuilder();
        StringBuilder run = new StringBuilder();
        Style[] current = {null};
        Consumer<Style> flush = next -> {
            if (current[0] != null && !run.isEmpty()) {
                out.append(quote(run.toString())).append(' ').append(current[0]).append(" ");
            }
            run.setLength(0);
            current[0] = next;
        };
        line.accept((index, style, codePoint) -> {
            if (!Objects.equals(style, current[0])) {
                flush.accept(style);
            }
            run.appendCodePoint(codePoint);
            return true;
        });
        flush.accept(null);
        return out.toString().stripTrailing();
    }

    private static String quote(String text) {
        StringBuilder quoted = new StringBuilder("\"");
        text.codePoints().forEach(codePoint -> {
            if (codePoint >= 0x20 && codePoint < 0x7F && codePoint != '"' && codePoint != '\\') {
                quoted.append((char) codePoint);
            } else {
                quoted.append(String.format("\\u{%X}", codePoint));
            }
        });
        return quoted.append('"').toString();
    }

    private static Font testFont() {
        GlyphSource bridgeGlyphs = bundledFontGlyphs("/assets/seq/font/discord_bridge.json");
        GlyphSource noticeGlyphs = bundledFontGlyphs("/assets/seq/font/notice.json");
        GlyphSource text = glyphSource(codePoint -> fixedGlyph(codePoint == ' ' ? 4 : 6));
        return new Font(new Font.Provider() {
            @Override
            public GlyphSource glyphs(FontDescription description) {
                return BRIDGE_FONT.equals(description) ? bridgeGlyphs : NOTICE_FONT.equals(description) ? noticeGlyphs : text;
            }

            @Override
            public EffectGlyph effect() {
                return null;
            }
        });
    }

    private static GlyphSource bundledFontGlyphs(String file) {
        Map<Integer, Float> advances = new HashMap<>();
        try (InputStream stream = ChatLinesTest.class.getResourceAsStream(file);
                var json = new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
            for (JsonElement provider : JsonParser.parseReader(json).getAsJsonObject().getAsJsonArray("providers")) {
                GlyphProviderDefinition definition = GlyphProviderDefinition.MAP_CODEC.codec()
                        .parse(JsonOps.INSTANCE, provider).getOrThrow();
                if (definition instanceof SpaceProvider.Definition space) {
                    advances.putAll(space.advances());
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        SpaceProvider spaces = new SpaceProvider(advances);
        return glyphSource(codePoint -> {
            UnbakedGlyph space = spaces.getGlyph(codePoint);
            return space == null ? fixedGlyph(9) : space.bake(null);
        });
    }

    private static GlyphSource glyphSource(java.util.function.IntFunction<BakedGlyph> glyphs) {
        return new GlyphSource() {
            @Override
            public BakedGlyph getGlyph(int codePoint) {
                return glyphs.apply(codePoint);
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
}
