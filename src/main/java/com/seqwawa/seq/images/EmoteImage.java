package com.seqwawa.seq.images;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * One emote's decoded frames, laid out for a single texture: every frame in its own cell of an atlas, with
 * the atlas's smaller mip levels, so a chat line draws the emote sharp at any GUI scale.
 *
 * <p>Built on a download worker; the render thread uploads {@link #levels()} once and keeps only the
 * {@link Layout}. Cells are multiples of {@link #ALIGN} texels, so each level halves exactly, and frames of an
 * animation are kept apart by a transparent gutter that still spans a whole texel at the smallest level.
 */
final class EmoteImage {
    /** Mip levels of every emote texture: the decoded size and three halvings. */
    static final int LEVELS = 4;
    static final int ALIGN = 1 << (LEVELS - 1);
    /** Largest side kept; Discord serves the requested 48, and anything larger is halved down to fit. */
    static final int MAX_SIDE = 64;
    /** Atlas side every OpenGL 3.3 graphics card can hold, well past what a 400-frame emote needs. */
    static final int MAX_ATLAS_SIDE = 2048;

    private final Layout layout;
    private final ByteBuffer[] levels;

    private EmoteImage(Layout layout, ByteBuffer[] levels) {
        this.layout = layout;
        this.levels = levels;
    }

    Layout layout() {
        return layout;
    }

    /** RGBA texels of each level, level {@code i} being {@code atlasWidth >> i} by {@code atlasHeight >> i}. */
    ByteBuffer[] levels() {
        return levels;
    }

    /**
     * Where an emote's frames sit in its texture, and when each shows.
     *
     * @param width the emote's width in base texels
     * @param height the emote's height in base texels
     * @param ends when each frame's display ends within one loop, in milliseconds
     */
    record Layout(int width, int height, int cellWidth, int cellHeight, int columns, int atlasWidth,
                  int atlasHeight, long[] ends) {
        int frames() {
            return ends.length;
        }

        /** Stub: the texture holds the decoded size. */
        int texelWidth() {
            return width;
        }

        int texelHeight() {
            return height;
        }

        /** Texture bytes the atlas and its mip levels take. */
        long textureBytes() {
            long bytes = 0;
            for (int level = 0; level < LEVELS; level++)
                bytes += 4L * (atlasWidth >> level) * (atlasHeight >> level);
            return bytes;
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
            return (float) (frame % columns * cellWidth + width) / atlasWidth;
        }

        float v1(int frame) {
            return (float) (frame / columns * cellHeight + height) / atlasHeight;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Layout layout
                    && width == layout.width
                    && height == layout.height
                    && cellWidth == layout.cellWidth
                    && cellHeight == layout.cellHeight
                    && columns == layout.columns
                    && atlasWidth == layout.atlasWidth
                    && atlasHeight == layout.atlasHeight
                    && Arrays.equals(ends, layout.ends);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * width + height) + Arrays.hashCode(ends);
        }

        @Override
        public String toString() {
            return "Layout[" + width + "x" + height + ", " + ends.length + " frames in " + atlasWidth + "x"
                    + atlasHeight + "]";
        }
    }

    /**
     * Expands decoded, complete frames into the atlas and its levels, charging the texels to {@code lease}.
     * Frames larger than {@link #MAX_SIDE} are halved until they fit.
     */
    static EmoteImage of(MediaFrames frames, ByteBudget.Lease lease, MediaCancellation cancellation)
            throws IOException {
        if (!frames.complete()) throw new IOException("Emote frames are incomplete");
        int sourceWidth = frames.width(), sourceHeight = frames.height(), count = frames.frameCount();
        int halvings = 0;
        while (Math.max(sourceWidth >> halvings, sourceHeight >> halvings) > MAX_SIDE) halvings++;
        int width = Math.max(1, sourceWidth >> halvings), height = Math.max(1, sourceHeight >> halvings);
        int gutter = count > 1 ? ALIGN : 0;
        int cellWidth = align(width) + gutter, cellHeight = align(height) + gutter;
        int columns = Math.min(count, MAX_ATLAS_SIDE / cellWidth);
        int rows = (count + columns - 1) / columns;
        if (columns < 1 || (long) rows * cellHeight > MAX_ATLAS_SIDE) throw new IOException("Emote has too many frames");
        long[] ends = new long[count];
        for (int frame = 0; frame < count; frame++) ends[frame] = frames.startMs(frame) + frames.duration(frame);
        var layout = new Layout(width, height, cellWidth, cellHeight, columns, columns * cellWidth,
                rows * cellHeight, ends);
        // The levels to upload, and the full-size atlas they are made from.
        lease.reserve(layout.textureBytes() + 4L * layout.atlasWidth() * layout.atlasHeight());

        byte[] atlas = new byte[layout.atlasWidth() * layout.atlasHeight() * 4];
        try (var reader = frames.reader()) {
            for (int frame = 0; frame < count; frame++) {
                cancellation.check();
                byte[] pixels = reader.next();
                int w = sourceWidth, h = sourceHeight;
                for (int i = 0; i < halvings; i++) {
                    pixels = half(pixels, w, h);
                    w = Math.max(1, w / 2);
                    h = Math.max(1, h / 2);
                }
                int x = frame % columns * cellWidth, y = frame / columns * cellHeight;
                for (int row = 0; row < height; row++)
                    System.arraycopy(pixels, row * w * 4, atlas, ((y + row) * layout.atlasWidth() + x) * 4, width * 4);
            }
        }
        var levels = new ByteBuffer[LEVELS];
        int w = layout.atlasWidth(), h = layout.atlasHeight();
        for (int level = 0; level < LEVELS; level++) {
            if (level > 0) {
                atlas = half(atlas, w, h);
                w /= 2;
                h /= 2;
            }
            // Bleeding changes only transparent texels, which the next halving gives no weight.
            bleed(atlas, w, h);
            levels[level] = ByteBuffer.allocateDirect(atlas.length).put(atlas).flip();
        }
        return new EmoteImage(layout, levels);
    }

    private static int align(int side) {
        return (side + ALIGN - 1) / ALIGN * ALIGN;
    }

    /**
     * Halves RGBA texels by averaging each 2 by 2 block, colour weighted by alpha so transparent texels don't
     * darken the edges. An odd last row or column is dropped.
     */
    static byte[] half(byte[] rgba, int width, int height) {
        int w = Math.max(1, width / 2), h = Math.max(1, height / 2);
        byte[] out = new byte[w * h * 4];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int r = 0, g = 0, b = 0, a = 0;
                for (int dy = 0; dy < 2; dy++) {
                    int sy = Math.min(height - 1, 2 * y + dy);
                    for (int dx = 0; dx < 2; dx++) {
                        int i = (sy * width + Math.min(width - 1, 2 * x + dx)) * 4;
                        int alpha = rgba[i + 3] & 0xFF;
                        r += (rgba[i] & 0xFF) * alpha;
                        g += (rgba[i + 1] & 0xFF) * alpha;
                        b += (rgba[i + 2] & 0xFF) * alpha;
                        a += alpha;
                    }
                }
                int o = (y * w + x) * 4;
                if (a > 0) {
                    out[o] = (byte) ((r + a / 2) / a);
                    out[o + 1] = (byte) ((g + a / 2) / a);
                    out[o + 2] = (byte) ((b + a / 2) / a);
                }
                out[o + 3] = (byte) ((a + 2) / 4);
            }
        }
        return out;
    }

    /**
     * Gives each fully transparent texel the colour of its visible neighbours, leaving it transparent.
     * Filtering blends a visible texel with its transparent neighbours, so their colour shows at the edge.
     */
    static void bleed(byte[] rgba, int width, int height) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = (y * width + x) * 4;
                if (rgba[i + 3] != 0) continue;
                int r = 0, g = 0, b = 0, a = 0;
                for (int ny = Math.max(0, y - 1); ny <= Math.min(height - 1, y + 1); ny++) {
                    for (int nx = Math.max(0, x - 1); nx <= Math.min(width - 1, x + 1); nx++) {
                        int n = (ny * width + nx) * 4;
                        int alpha = rgba[n + 3] & 0xFF;
                        r += (rgba[n] & 0xFF) * alpha;
                        g += (rgba[n + 1] & 0xFF) * alpha;
                        b += (rgba[n + 2] & 0xFF) * alpha;
                        a += alpha;
                    }
                }
                if (a == 0) continue;
                rgba[i] = (byte) (r / a);
                rgba[i + 1] = (byte) (g / a);
                rgba[i + 2] = (byte) (b / a);
            }
        }
    }
}
