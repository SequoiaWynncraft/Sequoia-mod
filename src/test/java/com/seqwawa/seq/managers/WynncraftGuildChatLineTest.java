package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.dev.WynncraftGuildChatLine;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The chat bridge rig's guild chat line is one the mod's guild chat path accepts and reads as Wynncraft's. */
class WynncraftGuildChatLineTest {

    @BeforeEach
    void resetNicknameMappings() {
        NicknameResolverCache.reset();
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
}
