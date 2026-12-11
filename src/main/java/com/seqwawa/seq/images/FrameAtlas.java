package com.seqwawa.seq.images;

import java.io.IOException;

/** Grid placement of frames inside one preview texture. */
record FrameAtlas(int frameWidth, int frameHeight, int columns, int width, int height) {
    static final int MAX_SIDE = 4096;

    /** A single row of published frames, at most 2 MiB per allocation for animations. */
    static FrameAtlas nextTile(MediaFrames frames, int first, int maxTextureSide) throws IOException {
        int remaining = frames.available() - first;
        if (remaining <= 0) return null;
        int perRow = Math.max(1, Math.min(MAX_SIDE, maxTextureSide) / frames.width());
        return of(frames.width(), frames.height(), Math.min(remaining, Math.min(8, perRow)), maxTextureSide);
    }

    /** Placement for frames of a validated animation, within this GPU's texture limit. */
    static FrameAtlas of(int frameWidth, int frameHeight, int frames, int maxTextureSide) throws IOException {
        int limit = Math.min(MAX_SIDE, maxTextureSide);
        int columns = Math.min(frames, limit / frameWidth);
        if (columns < 1) throw new IOException("Preview exceeds graphics texture limits");
        int rows = (frames + columns - 1) / columns;
        if ((long) rows * frameHeight > limit) throw new IOException("Preview exceeds graphics texture limits");
        return new FrameAtlas(frameWidth, frameHeight, columns, columns * frameWidth, rows * frameHeight);
    }

    int x(int frame) {
        return frame % columns * frameWidth;
    }

    int y(int frame) {
        return frame / columns * frameHeight;
    }

    long bytes() {
        return 4L * width * height;
    }
}
