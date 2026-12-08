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
}
