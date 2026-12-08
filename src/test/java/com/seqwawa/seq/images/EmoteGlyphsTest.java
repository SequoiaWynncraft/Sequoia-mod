package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** An emote's texture holds one texel for each screen pixel it covers, at every GUI and chat scale. */
class EmoteGlyphsTest {
    private static final EmoteGlyphs.Size SQUARE = EmoteGlyphs.size(48, 48, 64);
    private static final EmoteGlyphs.Size WIDE = EmoteGlyphs.size(96, 24, 64);
    /** Sizes Discord's CDN serves an emoji at; it answers 400 to any other. */
    private static final List<Integer> CDN_SIZES =
            List.of(16, 20, 22, 24, 28, 32, 40, 44, 48, 56, 60, 64, 80, 96, 100, 128, 160, 240, 256, 300);

    private static EmoteGlyphs.Texels texels(EmoteGlyphs.Size size, int guiScale, double chatScale) {
        return EmoteGlyphs.texels(size, EmoteGlyphs.density(guiScale, chatScale));
    }

    @Test
    void atFullChatSizeAnEmoteIsEightTexelsTallPerGuiScale() {
        for (int gui = 1; gui <= 6; gui++)
            assertEquals(new EmoteGlyphs.Texels(8 * gui, 8 * gui), texels(SQUARE, gui, 1.0), "GUI " + gui);
    }

    @Test
    void aSmallerChatRoundsToWholeScreenPixels() {
        int[] seventy = {6, 11, 17, 22, 28, 34}; // 8 × GUI × 0.7, rounded
        int[] half = {4, 8, 12, 16, 20, 24};
        for (int gui = 1; gui <= 6; gui++) {
            assertEquals(new EmoteGlyphs.Texels(seventy[gui - 1], seventy[gui - 1]), texels(SQUARE, gui, 0.7),
                    "GUI " + gui + ", chat 0.7");
            assertEquals(new EmoteGlyphs.Texels(half[gui - 1], half[gui - 1]), texels(SQUARE, gui, 0.5),
                    "GUI " + gui + ", chat 0.5");
        }
    }

    @Test
    void wideAndShortEmotesScaleBothSidesTheSameWay() {
        assertEquals(new EmoteGlyphs.Size(24, 6, 25), WIDE);
        assertEquals(new EmoteGlyphs.Texels(24, 6), texels(WIDE, 1, 1.0));
        assertEquals(new EmoteGlyphs.Texels(48, 12), texels(WIDE, 2, 1.0));
        assertEquals(new EmoteGlyphs.Texels(144, 36), texels(WIDE, 6, 1.0));
        assertEquals(new EmoteGlyphs.Texels(50, 13), texels(WIDE, 3, 0.7), "24 × 2.1 and 6 × 2.1, rounded");
        assertEquals(new EmoteGlyphs.Texels(12, 3), texels(WIDE, 1, 0.5));
        var aLittleWide = EmoteGlyphs.size(48, 44, 64);
        assertEquals(new EmoteGlyphs.Texels(18, 16), texels(aLittleWide, 2, 1.0));
        assertEquals(new EmoteGlyphs.Texels(19, 17), texels(aLittleWide, 3, 0.7));
    }

    @Test
    void aTinyChatStillGetsATexel() {
        assertEquals(new EmoteGlyphs.Texels(1, 1), texels(EmoteGlyphs.size(8, 48, 64), 1, 0.05));
        assertEquals(new EmoteGlyphs.Texels(1, 1), texels(SQUARE, 1, 0));
    }

    @Test
    void theDownloadCoversTheWidestEmoteAtGuiSixWithTheSmallestSizeDiscordServes() {
        int widest = EmoteGlyphs.MAX_WIDTH * EmoteGlyphs.MAX_DENSITY;
        assertEquals(144, widest);
        assertTrue(CDN_SIZES.contains(DiscordEmotes.REQUEST_SIZE), "Discord refuses other sizes");
        assertTrue(DiscordEmotes.REQUEST_SIZE >= widest);
        for (int size : CDN_SIZES)
            assertTrue(size >= DiscordEmotes.REQUEST_SIZE || size < widest, size + " would be enough");
    }
}
