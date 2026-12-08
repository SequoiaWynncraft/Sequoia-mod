package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.chat.ChatLines;
import com.seqwawa.seq.dev.WynncraftGuildChatLine;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The chat bridge rig's guild chat line is one the mod's guild chat path accepts and reads as Wynncraft's. */
class WynncraftGuildChatLineTest {

    @BeforeEach
    void resetNicknameMappings() {
        NicknameResolverCache.reset();
        GuildChatMarkers.reset();
    }

    @Test
    void accountLineIsGuildChatFromThatAccount() {
        Component line = WynncraftGuildChatLine.of("Kablob", null, "hello from the game");

        assertTrue(ChatManager.hasLeadingGuildChatColor(line));
        ChatManager.ParsedMessage parsed = ChatManager.parseGuildMessage(line, true);
        assertNotNull(parsed);
        assertEquals("Kablob", parsed.username());
        assertEquals("hello from the game", parsed.message());
    }

    @Test
    void nicknameLineResolvesToTheAccount() {
        Component line = WynncraftGuildChatLine.of("Kablob", "Blobby", "hello");

        assertTrue(ChatManager.hasLeadingGuildChatColor(line));
        ChatManager.ParsedMessage parsed = ChatManager.parseGuildMessage(line, true);
        assertNotNull(parsed);
        assertEquals("Kablob", parsed.username());
        assertEquals("Blobby", parsed.nickname());
        assertEquals("hello", parsed.message());
    }

    @Test
    void laterLineOfARunIsGuildChatToo() {
        Component line = WynncraftGuildChatLine.of("Kablob", null, "and another thing", true);

        assertTrue(ChatManager.hasLeadingGuildChatColor(line));
        ChatManager.ParsedMessage parsed = ChatManager.parseGuildMessage(line, true);
        assertNotNull(parsed);
        assertEquals("Kablob", parsed.username());
        assertEquals("and another thing", parsed.message());
    }

    /**
     * Wynncraft draws its pill badges without Minecraft's text shadow, as Wynntils' banner builder
     * does: with it, each letter's shadow lands on the black layer and the label smears.
     */
    @Test
    void drawsTheBadgeWithoutTextShadow() {
        Component badge = WynncraftGuildChatLine.of("Kablob", null, "hello").getSiblings().get(2);

        assertEquals(0, badge.getStyle().getShadowColor());
    }

    @Test
    void carriesWynncraftsTwoLayerCaptainBadge() {
        Component line = WynncraftGuildChatLine.of("Kablob", null, "hello");

        assertEquals("captain", WynnPillGlyphs.findPills(line.getString()).getFirst().label());
    }

    @Test
    void theModCapturesTheArrowAndTheBarInWynncraftsPrefixFont() {
        FontDescription prefixFont = new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix"));

        ChatLines.decorate(WynncraftGuildChatLine.of("Kablob", null, "first"));
        ChatLines.decorate(WynncraftGuildChatLine.of("Kablob", null, "second", true));

        assertEquals("\uDAFF\uDFFC\uE006\uDAFF\uDFFF\uE002\uDAFF\uDFFE", GuildChatMarkers.arrow().glyphs());
        assertEquals(prefixFont, GuildChatMarkers.arrow().style().getFont());
        assertEquals("\uDAFF\uDFFC\uE001\uDB00\uDC06", GuildChatMarkers.bar().glyphs());
        assertEquals(prefixFont, GuildChatMarkers.bar().style().getFont());
    }

    /**
     * The tree Wynncraft sends, which parsers written against real lines walk by position: an
     * empty aqua root; the marker, a space, the badge with its black shadow layer as its one
     * child, a space, the speaker in dark aqua with the colon inside, then the message.
     */
    @Test
    void hasTheTreeWynncraftSends() {
        Component line = WynncraftGuildChatLine.of("Kablob", null, "hello");

        assertEquals("", line.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain
                ? plain.text() : null);
        assertEquals(0x55FFFF, line.getStyle().getColor().getValue());
        java.util.List<Component> parts = line.getSiblings();
        assertEquals(6, parts.size());
        assertEquals(" ", parts.get(1).getString());
        assertEquals(1, parts.get(2).getSiblings().size());
        assertEquals(0x000000, parts.get(2).getSiblings().getFirst().getStyle().getColor().getValue());
        assertEquals(" ", parts.get(3).getString());
        assertEquals("Kablob:", parts.get(4).getString());
        assertEquals(0x00AAAA, parts.get(4).getStyle().getColor().getValue());
        assertEquals(" hello", parts.get(5).getString());

        Component nick = WynncraftGuildChatLine.of("Kablob", "Blobby", "hi").getSiblings().get(4);
        assertEquals(2, nick.getSiblings().size());
        assertEquals("Blobby", nick.getSiblings().get(0).getString());
        assertEquals(":", nick.getSiblings().get(1).getString());
    }
}
