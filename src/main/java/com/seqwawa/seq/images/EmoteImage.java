package com.seqwawa.seq.images;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * One emote's frames at the size it covers on screen, laid out for a single texture: every frame in its own
 * cell of an atlas, one texel for each screen pixel, so the GUI's nearest sampling draws each texel as one
 * pixel and the emote is as sharp as the screen allows.
 *
 * <p>Built on a worker from the decoded frames, which the cache keeps so a new GUI or chat scale builds it
 * again without a download; the game thread uploads {@link #texels()} once and keeps only the {@link Layout}.
 */
final class EmoteImage {
    /** Atlas side every OpenGL 3.3 graphics card can hold, well past what a 400-frame emote needs. */
    static final int MAX_ATLAS_SIDE = 2048;

    private final Layout layout;
    private final ByteBuffer texels;

    private EmoteImage(Layout layout, ByteBuffer texels) {
        this.layout = layout;
        this.texels = texels;
    }

    Layout layout() {
        return layout;
    }

    /** RGBA texels of the atlas, {@code atlasWidth} by {@code atlasHeight}. */
    ByteBuffer texels() {
        return texels;
    }

    /**
     * Where an emote's frames sit in its texture, and when each shows.
     *
     * @param width the emote's width as downloaded, which sets its aspect
     * @param height the emote's height as downloaded
     * @param texelWidth a frame's width in the texture
     * @param texelHeight a frame's height in the texture
     * @param ends when each frame's display ends within one loop, in milliseconds
     */
    record Layout(int width, int height, int texelWidth, int texelHeight, int cellWidth, int cellHeight, int columns,
                  int atlasWidth, int atlasHeight, long[] ends) {
        int frames() {
            return ends.length;
        }

        /** Texture bytes the atlas takes. */
        long textureBytes() {
            return 4L * atlasWidth * atlasHeight;
        }

        /** The frame due {@code ms} into any loop; every emote loops on one shared clock. */
        int frameAt(long ms) {
            if (ends.length == 1) return 0;
            long time = Math.floorMod(ms, ends[ends.length - 1]);
            int found = Arrays.binarySearch(ends, time);
            return found >= 0 ? found + 1 : -found - 1;
        }

        float u0(int frame) {
            return (float) (frame % columns * cellWidth) / atlasWidth;
        }

        float v0(int frame) {
            return (float) (frame / columns * cellHeight) / atlasHeight;
        }

        float u1(int frame) {
            return (float) (frame % columns * cellWidth + texelWidth) / atlasWidth;
        }

        float v1(int frame) {
            return (float) (frame / columns * cellHeight + texelHeight) / atlasHeight;
        }

        /** Whether {@code other} draws as wide and as tall, whatever its texels. */
        boolean sameSize(Layout other) {
            return other != null && width == other.width && height == other.height;
        }

        @Override
        public String toString() {
            return "Layout[" + width + "x" + height + " as " + texelWidth + "x" + texelHeight + ", " + ends.length
                    + " frames in " + atlasWidth + "x" + atlasHeight + "]";
        }
    }

    /**
     * Resizes decoded, complete frames to {@code size} and lays them out in an atlas, charging the texels to
     * {@code lease}. Frames of an animation are kept apart by a transparent texel.
     */
    static EmoteImage of(MediaFrames frames, EmoteGlyphs.Texels size, ByteBudget.Lease lease,
                         MediaCancellation cancellation) throws IOException {
        if (!frames.complete()) throw new IOException("Emote frames are incomplete");
        int sourceWidth = frames.width(), sourceHeight = frames.height(), count = frames.frameCount();
        int width = size.width(), height = size.height();
        int gutter = count > 1 ? 1 : 0;
        int cellWidth = width + gutter, cellHeight = height + gutter;
        int columns = Math.min(count, MAX_ATLAS_SIDE / cellWidth);
        int rows = columns < 1 ? 0 : (count + columns - 1) / columns;
        if (columns < 1 || (long) rows * cellHeight > MAX_ATLAS_SIDE)
            throw new IOException("Emote has too many frames");
        long[] ends = new long[count];
        for (int frame = 0; frame < count; frame++) ends[frame] = frames.startMs(frame) + frames.duration(frame);
        var layout = new Layout(sourceWidth, sourceHeight, width, height, cellWidth, cellHeight, columns,
                columns * cellWidth, rows * cellHeight, ends);
        lease.reserve(layout.textureBytes());

        var atlas = ByteBuffer.allocateDirect((int) layout.textureBytes());
        try (var reader = frames.reader()) {
            for (int frame = 0; frame < count; frame++) {
                cancellation.check();
                byte[] pixels = resize(reader.next(), sourceWidth, sourceHeight, width, height);
                int x = frame % columns * cellWidth, y = frame / columns * cellHeight;
                for (int row = 0; row < height; row++)
                    atlas.put(((y + row) * layout.atlasWidth() + x) * 4, pixels, row * width * 4, width * 4);
            }
        }
        return new EmoteImage(layout, atlas);
    }

    /**
     * Resizes RGBA texels to {@code toWidth} by {@code toHeight}: each texel is the average of the source area it
     * covers, part texels by the part covered, with colour weighted by alpha so transparent texels don't darken
     * the edges. The same size comes back as a copy.
     */
    static byte[] resize(byte[] rgba, int width, int height, int toWidth, int toHeight) {
        if (width == toWidth && height == toHeight) return Arrays.copyOf(rgba, width * height * 4);
        var columns = Span.of(width, toWidth);
        var rows = Span.of(height, toHeight);
        // Across, then down, in premultiplied colour.
        float[] across = new float[toWidth * height * 4];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < toWidth; x++) {
                float r = 0, g = 0, b = 0, a = 0;
                for (int k = columns.start[x]; k < columns.start[x + 1]; k++) {
                    int i = (y * width + columns.source[k]) * 4;
                    float weight = columns.weight[k] * (rgba[i + 3] & 0xFF);
                    r += weight * (rgba[i] & 0xFF);
                    g += weight * (rgba[i + 1] & 0xFF);
                    b += weight * (rgba[i + 2] & 0xFF);
                    a += weight;
                }
                int o = (y * toWidth + x) * 4;
                across[o] = r;
                across[o + 1] = g;
                across[o + 2] = b;
                across[o + 3] = a;
            }
        }
        byte[] out = new byte[toWidth * toHeight * 4];
        for (int y = 0; y < toHeight; y++) {
            for (int x = 0; x < toWidth; x++) {
                float r = 0, g = 0, b = 0, a = 0;
                for (int k = rows.start[y]; k < rows.start[y + 1]; k++) {
                    int i = (rows.source[k] * toWidth + x) * 4;
                    float weight = rows.weight[k];
                    r += weight * across[i];
                    g += weight * across[i + 1];
                    b += weight * across[i + 2];
                    a += weight * across[i + 3];
                }
                int o = (y * toWidth + x) * 4;
                int alpha = Math.round(a);
                if (alpha <= 0) continue;
                out[o] = (byte) Math.min(255, Math.round(r / a));
                out[o + 1] = (byte) Math.min(255, Math.round(g / a));
                out[o + 2] = (byte) Math.min(255, Math.round(b / a));
                out[o + 3] = (byte) Math.min(255, alpha);
            }
        }
        return out;
    }

    /**
     * The source texels each target texel covers along one axis and how much of each, the weights of one
     * target texel adding up to 1: those of target texel {@code t} are entries {@code start[t]} to
     * {@code start[t + 1]}.
     */
    private record Span(int[] start, int[] source, float[] weight) {
        static Span of(int from, int to) {
            double scale = (double) from / to;
            int[] start = new int[to + 1];
            int[] source = new int[from + 2 * to];
            float[] weight = new float[source.length];
            int n = 0;
            for (int t = 0; t < to; t++) {
                start[t] = n;
                double left = t * scale, right = (t + 1) * scale;
                for (int s = (int) Math.floor(left); s < Math.min(from, Math.ceil(right)); s++) {
                    double covered = Math.min(right, s + 1) - Math.max(left, s);
                    if (covered <= 1e-9) continue;
                    source[n] = s;
                    weight[n++] = (float) (covered / scale);
                }
            }
            start[to] = n;
            return new Span(start, source, weight);
        }
    }
}
