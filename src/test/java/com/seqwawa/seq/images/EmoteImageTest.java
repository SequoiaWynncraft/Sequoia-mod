package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

class EmoteImageTest {
    /** Frames of {@code width} by {@code height}, each filled with one ARGB colour, shown for {@code ms} each. */
    static MediaFrames frames(int width, int height, int ms, int... argb) throws IOException {
        try (var lease = new ByteBudget(Long.MAX_VALUE).open();
                var writer = new MediaFrames.Writer(width, height, argb.length, lease)) {
            for (int colour : argb) {
                byte[] pixels = new byte[width * height * 4];
                for (int i = 0; i < pixels.length; i += 4) {
                    pixels[i] = (byte) (colour >>> 24);
                    pixels[i + 1] = (byte) (colour >>> 16);
                    pixels[i + 2] = (byte) (colour >>> 8);
                    pixels[i + 3] = (byte) colour;
                }
                writer.add(pixels, ms);
            }
            return writer.finish();
        }
    }

    static EmoteImage image(MediaFrames frames) throws IOException {
        try (var lease = new ByteBudget(Long.MAX_VALUE).open()) {
            return EmoteImage.of(frames, lease, new MediaCancellation());
        }
    }

    private static int rgba(ByteBuffer level, int width, int x, int y) {
        return level.getInt((y * width + x) * 4);
    }

    @Test
    void aStillEmoteFillsAlignedCellsWithFourHalvingLevels() throws IOException {
        var image = image(frames(48, 44, 100, 0xFF336699));
        var layout = image.layout();
        assertEquals(48, layout.width());
        assertEquals(44, layout.height());
        assertEquals(48, layout.atlasWidth());
        assertEquals(48, layout.atlasHeight(), "44 rounds up to the next multiple of 8, so each level halves exactly");
        assertEquals(EmoteImage.LEVELS, image.levels().length);
        for (int level = 0; level < EmoteImage.LEVELS; level++)
            assertEquals(4 * (48 >> level) * (48 >> level), image.levels()[level].remaining());
        assertEquals(4L * (48 * 48 + 24 * 24 + 12 * 12 + 6 * 6), layout.textureBytes());
        assertEquals(0x336699FF, rgba(image.levels()[0], 48, 10, 10), "RGBA, as the texture takes it");
        assertEquals(0, layout.frameAt(12_345));
        assertEquals(1f, layout.u1(0));
        assertEquals(44f / 48, layout.v1(0));
    }

    @Test
    void animatedFramesAreKeptApartByAGutterThatSurvivesEveryLevel() throws IOException {
        var image = image(frames(48, 48, 40, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF));
        var layout = image.layout();
        assertEquals(56, layout.cellWidth());
        assertEquals(3, layout.columns());
        assertEquals(168, layout.atlasWidth());
        // The smallest level still has a whole transparent texel between frames.
        ByteBuffer smallest = image.levels()[EmoteImage.LEVELS - 1];
        int width = 168 >> 3;
        assertEquals(0, rgba(smallest, width, 6, 2) & 0xFF, "gutter after the first frame");
        assertEquals(0xFF, rgba(smallest, width, 7, 2) & 0xFF, "the second frame");
        assertEquals(0x00FF00FF, rgba(smallest, width, 8, 2));
        assertEquals(56f / 168, layout.u0(1));
        assertEquals((56f + 48) / 168, layout.u1(1));
    }

    @Test
    void framesFollowTheirDurationsAndLoop() throws IOException {
        var layout = image(frames(8, 8, 50, 0xFF000001, 0xFF000002, 0xFF000003)).layout();
        assertEquals(0, layout.frameAt(0));
        assertEquals(0, layout.frameAt(49));
        assertEquals(1, layout.frameAt(50));
        assertEquals(2, layout.frameAt(149));
        assertEquals(0, layout.frameAt(150));
        assertEquals(1, layout.frameAt(150 * 1_000 + 75));
    }

    @Test
    void largeFramesAreHalvedToFit() throws IOException {
        var layout = image(frames(256, 128, 100, 0xFFFFFFFF)).layout();
        assertEquals(64, layout.width());
        assertEquals(32, layout.height());
    }

    @Test
    void theLargestAnimationTheDecoderAllowsFitsOneAtlas() throws IOException {
        var many = new int[DecodedFrames.MAX_FRAMES];
        java.util.Arrays.fill(many, 0xFFFFFFFF);
        var layout = image(frames(64, 248, 10, many)).layout();
        assertEquals(62, layout.height(), "halved twice to fit 64");
        assertTrue(layout.atlasWidth() <= EmoteImage.MAX_ATLAS_SIDE);
        assertTrue(layout.atlasHeight() <= EmoteImage.MAX_ATLAS_SIDE);
        assertEquals(DecodedFrames.MAX_FRAMES, layout.frames());
    }

    @Test
    void halvingWeighsColourByAlphaSoEdgesDontDarken() {
        // An opaque white texel beside three transparent black ones.
        byte[] block = {
            (byte) 255, (byte) 255, (byte) 255, (byte) 255, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0};
        byte[] half = EmoteImage.half(block, 2, 2);
        assertEquals(255, half[0] & 0xFF);
        assertEquals(255, half[1] & 0xFF);
        assertEquals(255, half[2] & 0xFF);
        assertEquals(64, half[3] & 0xFF);
    }

    @Test
    void transparentTexelsTakeTheirVisibleNeighboursColour() {
        byte[] row = {(byte) 200, 100, 50, (byte) 255, 0, 0, 0, 0, 0, 0, 0, 0};
        EmoteImage.bleed(row, 3, 1);
        assertEquals(200, row[4] & 0xFF);
        assertEquals(100, row[5] & 0xFF);
        assertEquals(0, row[7], "still transparent");
        assertEquals(0, row[8], "no visible neighbour, so left alone");
    }

    @Test
    void anUnfinishedAnimationIsRefused() throws IOException {
        try (var lease = new ByteBudget(Long.MAX_VALUE).open();
                var writer = new MediaFrames.Writer(8, 8, 2, lease)) {
            writer.add(new byte[8 * 8 * 4], 10);
            assertThrows(IOException.class, () -> EmoteImage.of(writer.frames(), lease, new MediaCancellation()));
        }
    }
}
