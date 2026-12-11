package com.seqwawa.seq.images;

import com.dylibso.chicory.runtime.Memory;
import java.io.IOException;
import java.util.function.Consumer;

/** The guest can only publish a bounded stream of complete, timed ARGB frames. */
final class DecodedFrames implements AutoCloseable {
    static final int MAX_SIDE = 256;
    static final int MAX_STILL_SIDE = 1024;
    static final int MAX_FRAMES = 400;
    static final long MAX_PIXELS = 12_000_000;

    private final ByteBudget.Lease lease;
    private final Consumer<MediaFrames> firstFrame;
    private MediaFrames.Writer writer;
    private int count;
    private boolean ended;

    DecodedFrames(ByteBudget.Lease lease, Consumer<MediaFrames> firstFrame) {
        this.lease = lease;
        this.firstFrame = firstFrame;
    }

    static void validate(int w, int h, int count) throws IOException {
        int maxSide = count == 1 ? MAX_STILL_SIDE : MAX_SIDE;
        if (w < 1
                || h < 1
                || w > maxSide
                || h > maxSide
                || count < 1
                || count > MAX_FRAMES
                || (long) w * h * count > MAX_PIXELS) throw new IOException("Invalid decoded preview dimensions");
    }

    void frame(Memory memory, int ptr, int length, int w, int h, int ms, int last) throws IOException {
        if (ended || (last != 0 && last != 1) || !MediaFrames.validDuration(ms))
            throw new IOException("Invalid decoded preview frame");
        // A non-final frame promises at least one more. Only a sole frame gets still-image bounds.
        validate(w, h, count + (last == 1 ? 1 : 2));
        if (length != 4 * w * h) throw new IOException("Invalid decoded preview length");
        IsolatedDecoder.checkRange(memory, ptr, length);
        // The first frame also needs the writer's three work arrays. Then only the copy and compressed chunk.
        if (IsolatedDecoder.spareHeap() < (writer == null ? 6L : 3L) * length) throw new ByteBudget.Exhausted();
        if (writer == null) {
            int capacity = last == 1 ? 1 : (int) Math.min(MAX_FRAMES, MAX_PIXELS / (w * h));
            writer = new MediaFrames.Writer(w, h, capacity, lease);
        } else if (w != writer.frames().width() || h != writer.frames().height()) {
            throw new IOException("Inconsistent preview dimensions");
        }
        lease.reserve(length);
        try {
            writer.add(memory.readBytes(ptr, length), ms);
        } finally {
            lease.release(length);
        }
        ended = last == 1;
        if (++count == 1) firstFrame.accept(writer.frames());
    }

    MediaFrames finish(int reported) throws IOException {
        if (!ended || count != reported) throw new IOException("Incomplete preview");
        return writer.finish(count);
    }

    @Override
    public void close() {
        if (writer != null) writer.close();
    }
}
