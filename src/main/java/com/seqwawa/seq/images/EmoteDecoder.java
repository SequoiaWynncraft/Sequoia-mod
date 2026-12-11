package com.seqwawa.seq.images;

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Decodes a Discord emote in the game's own process with Java's PNG and GIF readers, with the same frames and
 * timing the sandboxed helper gives.
 *
 * <p>Emotes come only from Discord's CDN, as PNG or GIF, and Java's readers are memory-safe, so emotes start no
 * helper process: one process per emote is slow, and antivirus programs block unsigned programs started from the
 * temp folder. Links of any kind in image previews still go through {@link IsolatedDecoder}.
 */
final class EmoteDecoder {
    private static final String GIF_STREAM = "javax_imageio_gif_stream_1.0";
    private static final String GIF_IMAGE = "javax_imageio_gif_image_1.0";
    private static final int STILL_MS = 100;

    private EmoteDecoder() {}

    static MediaFrames decode(byte[] media, ByteBudget.Lease lease, MediaCancellation cancellation)
            throws IOException {
        String format = MediaFormat.identify(media);
        if (!format.equals("png") && !format.equals("gif")) throw new IOException("Unsupported emote format");
        ImageReader reader = ImageIO.getImageReadersByFormatName(format).next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(media))) {
            reader.setInput(input, false, false);
            return format.equals("png") ? png(reader, lease) : gif(reader, lease, cancellation);
        } catch (RuntimeException malformed) {
            throw new IOException("Emote could not be decoded", malformed);
        } finally {
            reader.dispose();
        }
    }

    private static MediaFrames png(ImageReader reader, ByteBudget.Lease lease) throws IOException {
        int width = reader.getWidth(0), height = reader.getHeight(0);
        try (var writer = new MediaFrames.Writer(width, height, 1, lease)) {
            int frameBytes = width * height * 4;
            lease.reserve(2L * frameBytes);
            try {
                writer.add(bytes(argb(reader.read(0)), new byte[frameBytes]), STILL_MS);
            } finally {
                lease.release(2L * frameBytes);
            }
            return writer.finish();
        }
    }

    /** Draws each frame over the last as browsers do, honouring offsets, transparency and disposal. */
    private static MediaFrames gif(ImageReader reader, ByteBudget.Lease lease, MediaCancellation cancellation)
            throws IOException {
        Node screen = child(reader.getStreamMetadata().getAsTree(GIF_STREAM), "LogicalScreenDescriptor");
        int width = number(screen, "logicalScreenWidth"), height = number(screen, "logicalScreenHeight");
        int count = reader.getNumImages(true);
        try (var writer = new MediaFrames.Writer(width, height, count, lease)) {
            int frameBytes = width * height * 4;
            lease.reserve(3L * frameBytes);
            try {
                int[] canvas = new int[width * height];
                byte[] frameOut = new byte[frameBytes];
                for (int i = 0; i < count; i++) {
                    cancellation.check();
                    IIOMetadata metadata = reader.getImageMetadata(i);
                    Node root = metadata.getAsTree(GIF_IMAGE);
                    Node place = child(root, "ImageDescriptor");
                    Node control = child(root, "GraphicControlExtension");
                    String disposal = control == null ? "none" : text(control, "disposalMethod");
                    int left = number(place, "imageLeftPosition"), top = number(place, "imageTopPosition");
                    // ImageIO allocates the whole frame, so one larger than the bounded screen is refused unread.
                    if (number(place, "imageWidth") > width || number(place, "imageHeight") > height)
                        throw new IOException("Emote frame larger than the emote");
                    int[] before = disposal.equals("restoreToPrevious") ? canvas.clone() : null;
                    BufferedImage frame = reader.read(i);
                    int frameWidth = frame.getWidth(), frameHeight = frame.getHeight();
                    int[] pixels = frame.getRGB(0, 0, frameWidth, frameHeight, null, 0, frameWidth);
                    for (int y = Math.max(0, -top); y < frameHeight && top + y < height; y++)
                        for (int x = Math.max(0, -left); x < frameWidth && left + x < width; x++) {
                            int pixel = pixels[y * frameWidth + x];
                            if (pixel >>> 24 != 0) canvas[(top + y) * width + left + x] = pixel;
                        }
                    writer.add(bytes(canvas, frameOut), durationMs(control == null ? 0 : number(control, "delayTime")));
                    if (before != null) canvas = before;
                    else if (disposal.equals("restoreToBackgroundColor"))
                        for (int y = Math.max(0, top); y < Math.min(height, top + frameHeight); y++)
                            for (int x = Math.max(0, left); x < Math.min(width, left + frameWidth); x++)
                                canvas[y * width + x] = 0;
                }
            } finally {
                lease.release(3L * frameBytes);
            }
            return writer.finish();
        }
    }

    /** FFmpeg's GIF timing, which the helper uses: delays under 2 hundredths of a second play for 10. */
    static int durationMs(int hundredths) {
        return (hundredths < 2 ? 10 : hundredths) * 10;
    }

    /** Pixels as sRGB ARGB. Java treats grey as linear light and would lighten it; PNG grey is sRGB already. */
    private static int[] argb(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        if (image.getColorModel().getColorSpace().getType() != ColorSpace.TYPE_GRAY)
            return image.getRGB(0, 0, width, height, null, 0, width);
        Raster raster = image.getRaster();
        int max = (1 << raster.getSampleModel().getSampleSize(0)) - 1;
        boolean alpha = raster.getNumBands() > 1;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int grey = (raster.getSample(x, y, 0) * 255 + max / 2) / max;
                int a = alpha ? (raster.getSample(x, y, 1) * 255 + max / 2) / max : 255;
                pixels[y * width + x] = a << 24 | grey << 16 | grey << 8 | grey;
            }
        return pixels;
    }

    /** Big-endian ARGB bytes, as {@link MediaFrames.Writer#add} takes them, written into {@code out}. */
    private static byte[] bytes(int[] argb, byte[] out) {
        for (int p = 0, i = 0; p < argb.length; p++, i += 4) {
            int pixel = argb[p];
            out[i] = (byte) (pixel >>> 24);
            out[i + 1] = (byte) (pixel >>> 16);
            out[i + 2] = (byte) (pixel >>> 8);
            out[i + 3] = (byte) pixel;
        }
        return out;
    }

    private static Node child(Node parent, String name) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling())
            if (node.getNodeName().equals(name)) return node;
        return null;
    }

    private static String text(Node node, String attribute) throws IOException {
        NamedNodeMap attributes = node == null ? null : node.getAttributes();
        Node value = attributes == null ? null : attributes.getNamedItem(attribute);
        if (value == null) throw new IOException("Emote could not be decoded");
        return value.getNodeValue();
    }

    private static int number(Node node, String attribute) throws IOException {
        try {
            return Integer.parseInt(text(node, attribute));
        } catch (NumberFormatException malformed) {
            throw new IOException("Emote could not be decoded", malformed);
        }
    }
}
