package com.seqwawa.seq.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PacketTextNormalizerTest {

    @Test
    void normalizesMultilineGuildBankPacketText() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "󏿼󐀆 a3pki deposited 1x MR dagger [100%] to the Guild Bank (\n󏿼󐀆 Everyone)");

        assertEquals("a3pki deposited 1x MR dagger [100%] to the Guild Bank (Everyone)", normalized);
    }

    @Test
    void normalizesSplitRaidRewardComma() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "󏿼󏿿󏿾 bubblebouncy, xmattypazox, death by choking, and divvy\n"
                        + "󏿼󐀆 lunne finished The Nameless Anomaly and claimed 2x Aspects\n"
                        + "󏿼󐀆 , 2048x Emeralds, and +10367m Guild Experience");

        assertEquals(
                "bubblebouncy, xmattypazox, death by choking, and divvy lunne finished The Nameless Anomaly and claimed 2x Aspects, 2048x Emeralds, and +10367m Guild Experience",
                normalized);
    }

    @Test
    void normalizesSplitRaidNameAndFinishedBoundary() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "󏿼󏿿󏿾 Tannslee, JeongSooMin, wisedrag, and D4MIT finished Nest\n"
                        + "󏿼󐀆 of the Grootslangs and claimed 2x Aspects, 2048x Emeralds\n"
                        + "󏿼󐀆 , and +10367m Guild Experience");

        assertEquals(
                "Tannslee, JeongSooMin, wisedrag, and D4MIT finished Nest of the Grootslangs and claimed 2x Aspects, 2048x Emeralds, and +10367m Guild Experience",
                normalized);
    }

    @Test
    void normalizesSplitGuildBankActionBoundary() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "󏿼󏿿󏿾 Purprated withdrew 1x Gelibord Teleportation Scroll [3/3]\n"
                        + "󏿼󐀆 from the Guild Bank (Everyone)");

        assertEquals(
                "Purprated withdrew 1x Gelibord Teleportation Scroll [3/3] from the Guild Bank (Everyone)",
                normalized);
    }

    @Test
    void stripsPacketGarbageButPreservesGuildChatContent() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "󏿼󐀆 Emanant Force: r u trying to pind kaia\u0000\u200B");

        assertEquals("Emanant Force: r u trying to pind kaia", normalized);
    }

    @Test
    void rejoinsUrlSplitByGuildChatPacketDecoration() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "Purprated: https://wynnbuilder.github.io/builder/#CW0R3\n"
                        + "󏿼󐀆 FvSpicp9HS4xaJbHgCI15MFoupRwBzpB+rKNFq0");

        assertEquals(
                "Purprated: https://wynnbuilder.github.io/builder/#CW0R3"
                        + "FvSpicp9HS4xaJbHgCI15MFoupRwBzpB+rKNFq0",
                normalized);
    }

    @Test
    void preservesRealSpaceFollowingUrl() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "Purprated: https://example.com/build check this");

        assertEquals("Purprated: https://example.com/build check this", normalized);
    }

    @Test
    void preservesUrlBoundaryAfterUnrecognizedIgnorableCharacter() {
        String normalized = PacketTextNormalizer.normalizeForParsing(
                "Purprated: https://example.com/build\n\u200Bcheck this");

        assertEquals("Purprated: https://example.com/build check this", normalized);
    }

    @Test
    void chatMessageKeepsSpaceBeforeEmote() {
        assertEquals("gg :steamhappy:", PacketTextNormalizer.normalizeChatMessage("gg :steamhappy:"));
        assertEquals("a :sob: b", PacketTextNormalizer.normalizeChatMessage("a :sob: b"));
        assertEquals("99922 send recipe and mats :steamhappy:",
                PacketTextNormalizer.normalizeChatMessage("99922 send recipe and mats :steamhappy:"));
        assertEquals(":a1: :b2:", PacketTextNormalizer.normalizeChatMessage(":a1: :b2:"));
        assertEquals("hype :seqHype:", PacketTextNormalizer.normalizeChatMessage("hype\n󏿼󐀆 :seqHype:"));
    }

    @Test
    void chatMessageStillJoinsOrdinaryColons() {
        assertEquals("time 12:30", PacketTextNormalizer.normalizeChatMessage("time 12 :30"));
        assertEquals("Note: hello", PacketTextNormalizer.normalizeChatMessage("Note : hello"));
        assertEquals("word: x", PacketTextNormalizer.normalizeChatMessage("word\n󏿼󐀆 : x"));
        assertEquals("too short:a: x", PacketTextNormalizer.normalizeChatMessage("too short :a: x"));
        assertEquals("hi, there!", PacketTextNormalizer.normalizeChatMessage("hi , there !"));
    }

    @Test
    void parsingStillJoinsSpaceBeforeEmoteColon() {
        assertEquals("gg:steamhappy:", PacketTextNormalizer.normalizeForParsing("gg :steamhappy:"));
        assertEquals("Note: hello", PacketTextNormalizer.normalizeForParsing("Note : hello"));
    }
}
