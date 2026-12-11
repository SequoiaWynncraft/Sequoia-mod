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

    static EmoteImage image(MediaFrames frames, int width, int height) throws IOException {
        try (var lease = new ByteBudget(Long.MAX_VALUE).open()) {
            return EmoteImage.of(frames, new EmoteGlyphs.Texels(width, height), lease, new MediaCancellation());
        }
    }

    private static int rgba(ByteBuffer texels, int width, int x, int y) {
        return texels.getInt((y * width + x) * 4);
    }

    private static int rgba(byte[] texels, int width, int x, int y) {
        return ByteBuffer.wrap(texels).getInt((y * width + x) * 4);
    }

    /** RGBA texels, one int each. */
    private static byte[] texels(int... rgba) {
        var buffer = ByteBuffer.allocate(rgba.length * 4);
        for (int texel : rgba) buffer.putInt(texel);
        return buffer.array();
    }

    @Test
    void aStillEmoteIsOneCellAtTheTexelsItCoversOnScreen() throws IOException {
        var image = image(frames(48, 44, 100, 0xFF336699), 18, 16);
        var layout = image.layout();
        assertEquals(48, layout.width(), "the download's size, which sets the aspect");
        assertEquals(44, layout.height());
        assertEquals(18, layout.texelWidth());
        assertEquals(16, layout.texelHeight());
        assertEquals(18, layout.atlasWidth());
        assertEquals(16, layout.atlasHeight());
        assertEquals(4L * 18 * 16, layout.textureBytes(), "one level, no mips");
        assertEquals(layout.textureBytes(), image.texels().remaining());
        assertEquals(0x336699FF, rgba(image.texels(), 18, 10, 10), "RGBA, as the texture takes it");
        assertEquals(0, layout.frameAt(12_345));
        assertEquals(1f, layout.u1(0));
        assertEquals(1f, layout.v1(0));
    }

    @Test
    void animatedFramesAreKeptApartByATransparentTexel() throws IOException {
        var image = image(frames(48, 48, 40, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF), 16, 16);
        var layout = image.layout();
        assertEquals(17, layout.cellWidth());
        assertEquals(3, layout.columns());
        assertEquals(51, layout.atlasWidth());
        assertEquals(17, layout.atlasHeight());
        assertEquals(0xFF0000FF, rgba(image.texels(), 51, 15, 2), "the first frame");
        assertEquals(0, rgba(image.texels(), 51, 16, 2), "the gap after it");
        assertEquals(0x00FF00FF, rgba(image.texels(), 51, 17, 2), "the second frame");
        assertEquals(17f / 51, layout.u0(1));
        assertEquals(33f / 51, layout.u1(1));
        assertEquals(16f / 17, layout.v1(1));
    }

    @Test
    void framesFollowTheirDurationsAndLoop() throws IOException {
        var layout = image(frames(8, 8, 50, 0xFF000001, 0xFF000002, 0xFF000003), 8, 8).layout();
        assertEquals(0, layout.frameAt(0));
        assertEquals(0, layout.frameAt(49));
        assertEquals(1, layout.frameAt(50));
        assertEquals(2, layout.frameAt(149));
        assertEquals(0, layout.frameAt(150));
        assertEquals(1, layout.frameAt(150 * 1_000 + 75));
    }

    @Test
    void theLargestAnimationTheDecoderAllowsFitsOneAtlasAtGuiSix() throws IOException {
        var many = new int[DecodedFrames.MAX_FRAMES];
        java.util.Arrays.fill(many, 0xFFFFFFFF);
        var frames = frames(96, 32, 10, many);
        for (var size : new EmoteGlyphs.Size[] {EmoteGlyphs.size(48, 48, 64), EmoteGlyphs.size(96, 32, 64)}) {
            var texels = EmoteGlyphs.texels(size, EmoteGlyphs.MAX_DENSITY);
            var layout = image(frames, texels.width(), texels.height()).layout();
            assertTrue(layout.atlasWidth() <= EmoteImage.MAX_ATLAS_SIDE, layout.toString());
            assertTrue(layout.atlasHeight() <= EmoteImage.MAX_ATLAS_SIDE, layout.toString());
            assertEquals(DecodedFrames.MAX_FRAMES, layout.frames());
        }
    }

    @Test
    void eachTexelIsTheAverageOfTheAreaItCovers() {
        // White, black, white, shrunk to two: each covers one and a half source texels.
        byte[] row = texels(0xFFFFFFFF, 0x000000FF, 0xFFFFFFFF);
        byte[] two = EmoteImage.resize(row, 3, 1, 2, 1);
        assertEquals(0xAAAAAAFF, rgba(two, 2, 0, 0), "two thirds white, one third black");
        assertEquals(0xAAAAAAFF, rgba(two, 2, 1, 0));
    }

    @Test
    void colourIsWeighedByAlphaSoEdgesDontDarken() {
        // An opaque white texel beside three transparent black ones.
        byte[] block = texels(0xFFFFFFFF, 0, 0, 0);
        byte[] one = EmoteImage.resize(block, 2, 2, 1, 1);
        assertEquals(0xFFFFFF40, rgba(one, 1, 0, 0), "white, a quarter covered");
    }

    @Test
    void aWholeNumberRatioKeepsPixelArtBlocksPure() {
        // A 2 by 2 checker of 2 by 2 blocks, as pixel art drawn at twice its size is.
        int red = 0xFF0000FF, blue = 0x0000FFFF;
        byte[] art = texels(
                red, red, blue, blue,
                red, red, blue, blue,
                blue, blue, red, red,
                blue, blue, red, red);
        byte[] small = EmoteImage.resize(art, 4, 4, 2, 2);
        assertEquals(red, rgba(small, 2, 0, 0));
        assertEquals(blue, rgba(small, 2, 1, 0));
        assertEquals(blue, rgba(small, 2, 0, 1));
        assertEquals(red, rgba(small, 2, 1, 1));
    }

    @Test
    void theSameSizeIsACopyAndALargerOneRepeatsTexels() {
        byte[] one = texels(0x336699FF);
        byte[] same = EmoteImage.resize(one, 1, 1, 1, 1);
        assertEquals(0x336699FF, rgba(same, 1, 0, 0));
        same[0] = 0;
        assertEquals(0x33, one[0], "a copy");
        byte[] big = EmoteImage.resize(one, 1, 1, 3, 2);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) assertEquals(0x336699FF, rgba(big, 3, x, y));
    }

    @Test
    void anUnfinishedAnimationIsRefused() throws IOException {
        try (var lease = new ByteBudget(Long.MAX_VALUE).open();
                var writer = new MediaFrames.Writer(8, 8, 2, lease)) {
            writer.add(new byte[8 * 8 * 4], 10);
            assertThrows(IOException.class, () -> EmoteImage.of(writer.frames(), new EmoteGlyphs.Texels(8, 8), lease,
                    new MediaCancellation()));
        }
    }
}
