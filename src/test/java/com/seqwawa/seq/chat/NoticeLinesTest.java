package com.seqwawa.seq.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.ComponentTextEditor.Fragment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NoticeLinesTest {

    private static final String PARTY_MARK = "";
    private static final String GUILD_MARK = "";

    private final List<Component> chat = new ArrayList<>();

    @BeforeEach
    void startClean() {
        GuildChatMarkers.reset();
        BridgeLines.resetChatSequences();
    }

    @AfterEach
    void endClean() {
        BridgeLines.resetChatSequences();
    }

    @Test
    void aBlockOpensWithTheTreeThenTheTopicWordThenGreyText() {
        show(NoticeTopic.PARTY.normal("Joined party #7 as Tank."));

        Component line = chat.getFirst();
        assertEquals(PARTY_MARK + NoticeLines.TREE_GLYPH + " Party Joined party #7 as Tank.", line.getString());
        List<Fragment> runs = ComponentTextEditor.flatten(line);
        assertEquals(PARTY_MARK, runs.getFirst().text(), "the line starts with its topic's mark, not a guild marker");
        assertEquals(NoticeLines.NOTICE_FONT, runs.getFirst().style().getFont());

        Fragment tree = run(line, NoticeLines.TREE_GLYPH);
        assertEquals(NoticeTopic.PARTY.colour(), tree.style().getColor());
        assertEquals(NoticeLines.NOTICE_FONT, tree.style().getFont());
        assertEquals("Sequoia · Party", hoverText(tree.style()));

        Fragment label = run(line, "Party");
        assertEquals(NoticeTopic.PARTY.colour(), label.style().getColor());
        assertEquals("Sequoia · Party", hoverText(label.style()));

        Fragment text = run(line, "Joined party #7 as Tank.");
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), text.style().getColor());
        assertNull(text.style().getHoverEvent(), "only the mark and the label say what the notice is");
    }

    @Test
    void everyRowUnderTheTreeStartsRightAfterTheRail() {
        show(NoticeTopic.CONNECTION.normal("Already connected/connecting."));
        show(NoticeTopic.CONNECTION.normal("Connected users (2):"));
        show(NoticeTopic.CONNECTION.normal("Online:").then(Component.literal("SeqRig")));

        String mark = NoticeTopic.CONNECTION.lineMark();
        String rail = mark + NoticeLines.BAR_GLYPH + " ";
        assertEquals(mark + NoticeLines.TREE_GLYPH + " Connection Already connected/connecting.",
                chat.getFirst().getString());
        assertEquals(rail + "Connected users (2):", chat.get(1).getString());
        assertEquals(rail + "Online:", chat.get(2).getString());
        assertEquals(rail + "SeqRig", chat.get(3).getString());
        assertEquals(NoticeTopic.CONNECTION.colour(), run(chat.get(1), NoticeLines.BAR_GLYPH).style().getColor());
    }

    @Test
    void anErrorIsRedAndStillOneBlockWithTheTopicsOtherNotices() {
        show(NoticeTopic.PARTY.normal("Party listings (1):"));
        show(NoticeTopic.PARTY.error("You cannot kick the party leader."));

        Component error = chat.get(1);
        assertTrue(error.getString().startsWith(PARTY_MARK + NoticeLines.BAR_GLYPH), error.getString());
        assertEquals(Notice.Tone.ERROR.colour(),
                run(error, "You cannot kick the party leader.").style().getColor());
    }

    @Test
    void anotherTopicEndsTheBlock() {
        show(NoticeTopic.PARTY.normal("Opened party #7."));
        show(NoticeTopic.GUILD.normal("Opening guild manage menu for Tester..."));
        show(NoticeTopic.PARTY.normal("Closed party #7."));

        assertEquals(GUILD_MARK + NoticeLines.TREE_GLYPH + " Guild Opening guild manage menu for Tester...",
                chat.get(1).getString());
        assertEquals(PARTY_MARK + NoticeLines.TREE_GLYPH + " Party Closed party #7.", chat.get(2).getString());
    }

    @Test
    void aDiscordLineEndsTheBlockAndANoticeEndsTheDiscordBlock() {
        show(NoticeTopic.CHAT.normal("Ignoring Discord bridge messages from Kablob."));
        Component discord = BridgeLines.bridgeContinuationLine("from Discord");
        BridgeLines.displayUndecorated(discord, () -> {});
        assertEquals(BridgeLines.BRIDGE_CONTINUATION_GLYPH + " ", BridgeLines.bridgePrefix().getString(),
                "the Discord block is open");

        show(NoticeTopic.CHAT.normal("No Discord bridge users are ignored."));

        assertEquals("" + NoticeLines.TREE_GLYPH + " Chat No Discord bridge users are ignored.",
                chat.get(1).getString());
        assertEquals(BridgeLines.BRIDGE_ICON_GLYPH + " ", BridgeLines.bridgePrefix().getString(),
                "the next Discord line opens a block of its own");
    }

    @Test
    void aRelayedGuildLineEndsTheBlock() {
        show(NoticeTopic.GUILD.normal("Treasury OUT recorded."));
        Component relayed = BridgeLines.guildContinuationLine("relayed");
        BridgeLines.displayGuildLine(relayed, () -> {});
        show(NoticeTopic.GUILD.normal("Completed reward queue request #3."));

        assertTrue(chat.get(1).getString().startsWith(GUILD_MARK + NoticeLines.TREE_GLYPH), chat.get(1).getString());
    }

    @Test
    void plainChatEndsTheBlockButTheNoticeComingBackDoesNot() {
        show(NoticeTopic.WORLD.normal("Requesting shared Loot bomb worlds..."));
        ChatLines.decorate(copyOf(chat.getFirst()));
        show(NoticeTopic.WORLD.normal("Shared Loot bomb worlds: WC1"));
        ChatLines.decorate(Component.literal("[Info] A guild line from the server"));
        show(NoticeTopic.WORLD.normal("Shared Loot bomb worlds: WC2"));

        assertTrue(chat.get(1).getString().startsWith("" + NoticeLines.BAR_GLYPH), chat.get(1).getString());
        assertTrue(chat.get(2).getString().startsWith("" + NoticeLines.TREE_GLYPH), chat.get(2).getString());
    }

    @Test
    void textOnSeveralLinesBecomesOneChatLinePerLine() {
        show(NoticeTopic.PARTY.normal("Open Sequoia parties (2):\nNOTG 1/4 | Tester\nTCC 2/4 | Other\n"));

        assertEquals(List.of(
                        PARTY_MARK + NoticeLines.TREE_GLYPH + " Party Open Sequoia parties (2):",
                        PARTY_MARK + NoticeLines.BAR_GLYPH + " NOTG 1/4 | Tester",
                        PARTY_MARK + NoticeLines.BAR_GLYPH + " TCC 2/4 | Other"),
                chat.stream().map(Component::getString).toList(),
                "no embedded break, later lines right after the rail, and no rail under a trailing blank line");
    }

    @Test
    void aPromptsButtonsAreTheBlocksNextLine() {
        ClickEvent join = new ClickEvent.RunCommand("/seq p join 7 DPS token abc");
        Component buttons = Component.literal("[join]").withStyle(style -> style.withClickEvent(join));
        show(NoticeTopic.PARTY.normal("Party Finder invite from Tester.").then(buttons));

        assertEquals(2, chat.size());
        assertEquals(PARTY_MARK + NoticeLines.BAR_GLYPH + " [join]", chat.get(1).getString());
        assertEquals(join, run(chat.get(1), "[join]").style().getClickEvent());
    }

    @Test
    void wrappedRowsGetTheTopicsRailFromTheMarkAloneSoACopyGetsItToo() {
        show(NoticeTopic.UPDATE.error("Sequoia is outdated. Some guild war tracking may not work until you update."));
        Component copy = copyOf(chat.getFirst());

        Component rail = BridgeLines.bridgeContinuationPrefixFor(copy);
        assertEquals(NoticeLines.BAR_GLYPH + " ", rail.getString());
        assertEquals(NoticeTopic.UPDATE.colour(), run(rail, NoticeLines.BAR_GLYPH).style().getColor());
        assertNull(BridgeLines.bridgeContinuationPrefixFor(Component.literal("ordinary chat")));
    }

    @Test
    void noTopicMarkIsAlsoADrawnGlyph() throws Exception {
        var font = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/assets/seq/font/notice.json"))).getAsJsonObject();
        Set<String> drawn = new HashSet<>();
        Set<String> spaces = new HashSet<>();
        for (var provider : font.getAsJsonArray("providers")) {
            var entry = provider.getAsJsonObject();
            if (entry.has("chars")) entry.getAsJsonArray("chars").forEach(row -> row.getAsString().codePoints()
                    .forEach(point -> drawn.add(Character.toString(point))));
            if (entry.has("advances")) {
                entry.getAsJsonObject("advances").entrySet().forEach(advance -> {
                    assertEquals(0, advance.getValue().getAsInt(), "a topic mark takes no room");
                    spaces.add(advance.getKey());
                });
            }
        }
        assertTrue(drawn.contains(NoticeLines.BAR_GLYPH) && drawn.contains(NoticeLines.TREE_GLYPH));
        for (NoticeTopic topic : NoticeTopic.values()) {
            assertTrue(spaces.contains(topic.lineMark()), topic + " has a zero-width mark in the font");
            assertTrue(!drawn.contains(topic.lineMark()), topic + "'s mark is not a drawn glyph");
        }
        assertEquals(NoticeTopic.values().length, spaces.size());
    }

    @Test
    void everyTopicHasItsOwnMarkColourAndLabel() {
        Set<String> marks = new HashSet<>();
        Set<TextColor> colours = new HashSet<>();
        Set<String> labels = new HashSet<>();
        for (NoticeTopic topic : NoticeTopic.values()) {
            marks.add(topic.lineMark());
            colours.add(topic.colour());
            labels.add(topic.label());
            BridgeLines.resetChatSequences();
            chat.clear();
            show(topic.normal("x"));
            assertEquals(topic, NoticeLines.topicOf(copyOf(chat.getFirst())), "the mark reads back as its topic");
        }
        int topics = NoticeTopic.values().length;
        assertEquals(topics, marks.size());
        assertEquals(topics, colours.size());
        assertEquals(topics, labels.size());
        assertEquals(List.of("Connection", "Update", "Party", "Guild", "World", "Chat", "Debug", "Events"),
                Arrays.stream(NoticeTopic.values()).map(NoticeTopic::label).toList());
    }

    private void show(Notice notice) {
        NoticeLines.display(notice, chat::add);
    }

    private static Component copyOf(Component line) {
        return ComponentTextEditor.toComponent(ComponentTextEditor.flatten(line));
    }

    private static Fragment run(Component line, String text) {
        return ComponentTextEditor.flatten(line).stream()
                .filter(fragment -> fragment.text().equals(text))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no run \"" + text + "\" in " + line.getString()));
    }

    private static String hoverText(Style style) {
        return style.getHoverEvent() instanceof HoverEvent.ShowText show ? show.value().getString() : null;
    }
}
