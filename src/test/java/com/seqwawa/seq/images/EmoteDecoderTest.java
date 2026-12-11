package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.jupiter.api.Test;

/** Emotes decode in the game's process, with the pixels and timing the sandboxed helper gives. */
class EmoteDecoderTest {
    private static ImageDecoder.Animation decode(byte[] media) throws IOException {
        try (var lease = new ByteBudget(64L << 20).open()) {
            return ImageDecoder.expand(EmoteDecoder.decode(media, lease, new MediaCancellation()));
        }
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, bytes));
        return bytes.toByteArray();
    }

    @Test
    void pngPixelsAndAlphaSurviveExactly() throws Exception {
        var picture = new BufferedImage(17, 19, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 19; y++)
            for (int x = 0; x < 17; x++)
                picture.setRGB(
                        x, y, ((x % 3 == 0 ? 0 : x % 3 == 1 ? 127 : 255) << 24) | (x * 13 << 16) | (y * 11 << 8) | 19);
        var emote = decode(encode(picture, "png"));
        assertEquals(17, emote.width());
        assertEquals(19, emote.height());
        assertEquals(1, emote.frames().size());
        assertArrayEquals(picture.getRGB(0, 0, 17, 19, null, 0, 17), emote.frames().getFirst().argb());
    }

    @Test
    void greyPngKeepsItsShade() throws Exception {
        var picture = new BufferedImage(2, 1, BufferedImage.TYPE_BYTE_GRAY);
        picture.getRaster().setSample(0, 0, 0, 128);
        picture.getRaster().setSample(1, 0, 0, 255);
        assertArrayEquals(new int[] {0xff808080, 0xffffffff}, decode(encode(picture, "png")).frames().getFirst().argb());
    }

    @Test
    void gifTimingOffsetsAndDisposalMatchTheHelper() throws Exception {
        var writer = ImageIO.getImageWritersByFormatName("gif").next();
        var bytes = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.prepareWriteSequence(null);
            frame(writer, Color.RED, 0, "none", 10, 3);
            frame(writer, Color.BLUE, 0, "restoreToPrevious", 20, 1);
            frame(writer, Color.GREEN, 1, "restoreToBackgroundColor", 30, 1);
            frame(writer, Color.YELLOW, 2, "none", 0, 1);
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
        var animation = decode(bytes.toByteArray());
        assertEquals(3, animation.width());
        assertEquals(1, animation.height());
        assertEquals(List.of(100, 200, 300, 100), animation.frames().stream().map(ImageDecoder.Frame::durationMs).toList());
        int red = Color.RED.getRGB(), blue = Color.BLUE.getRGB(), green = Color.GREEN.getRGB();
        assertArrayEquals(new int[] {red, red, red}, animation.frames().get(0).argb());
        assertArrayEquals(new int[] {blue, red, red}, animation.frames().get(1).argb());
        assertArrayEquals(new int[] {red, green, red}, animation.frames().get(2).argb());
        assertArrayEquals(new int[] {red, 0, Color.YELLOW.getRGB()}, animation.frames().get(3).argb());
        assertEquals(1, animation.frameAt(150));
        assertEquals(0, animation.frameAt(700));
    }

    @Test
    void onlyPngAndGifWithinTheHelpersBoundsDecode() throws Exception {
        assertThrows(IOException.class, () -> decode(encode(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpeg")));
        assertThrows(IOException.class, () -> decode(encode(new BufferedImage(1025, 1, BufferedImage.TYPE_INT_ARGB), "png")));
        assertThrows(IOException.class, () -> decode(new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10}));
        assertThrows(IOException.class, () -> decode("GIF89a broken".getBytes()));
    }

    @Test
    void durationsFollowFfmpeg() {
        assertEquals(100, EmoteDecoder.durationMs(0));
        assertEquals(100, EmoteDecoder.durationMs(1));
        assertEquals(20, EmoteDecoder.durationMs(2));
        assertEquals(70, EmoteDecoder.durationMs(7));
    }

    private static void frame(ImageWriter writer, Color color, int x, String disposal, int delay, int width)
            throws IOException {
        var image = new BufferedImage(width, 1, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < width; i++) image.setRGB(i, 0, color.getRGB());
        var metadata = writer.getDefaultImageMetadata(new ImageTypeSpecifier(image), null);
        String format = metadata.getNativeMetadataFormatName();
        var root = (IIOMetadataNode) metadata.getAsTree(format);
        ((IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0))
                .setAttribute("imageLeftPosition", Integer.toString(x));
        var control = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
        control.setAttribute("delayTime", Integer.toString(delay));
        control.setAttribute("disposalMethod", disposal);
        metadata.setFromTree(format, root);
        writer.writeToSequence(new IIOImage(image, null, metadata), null);
    }
}
