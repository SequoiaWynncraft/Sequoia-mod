package com.seqwawa.seq.images;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

final class MediaFrames {
    static final int MIN_DURATION_MS = 1;
    static final int MAX_DURATION_MS = 655_350;

    private enum Stream {
        FILLING,
        COMPLETE,
        FAILED
    }

    private final int width;
    private final int height;
    private final byte[][] chunks;
    private final long[] ends;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition arrived = lock.newCondition();
    private volatile int available;
    private volatile Stream stream = Stream.FILLING;
    private volatile long bytes;
    private int glow;

    private MediaFrames(int width, int height, int frames) {
        this.width = width;
        this.height = height;
        chunks = new byte[frames][];
        ends = new long[frames];
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    int frameCount() {
        return complete() ? available : chunks.length;
    }

    int glow() {
        return glow;
    }

    int available() {
        return available;
    }

    boolean complete() {
        return stream == Stream.COMPLETE;
    }

    static boolean validDuration(int durationMs) {
        return durationMs >= MIN_DURATION_MS && durationMs <= MAX_DURATION_MS;
    }

    int frameAt(long elapsedMs) {
        boolean looping = complete();
        int count = available;
        long time = looping ? Math.floorMod(elapsedMs, ends[count - 1]) : Math.max(0, elapsedMs);
        int found = Arrays.binarySearch(ends, 0, count, time);
        return found >= 0 ? found + 1 : -found - 1;
    }

    long startMs(int frame) {
        return frame == 0 ? 0 : ends[frame - 1];
    }

    int duration(int frame) {
        return (int) (ends[frame] - startMs(frame));
    }

    long cycleMs() {
        return ends[frameCount() - 1];
    }

    int frameBytes() {
        return width * height * 4;
    }

    long bytes() {
        return bytes;
    }

    boolean awaitFrame(int frame) throws InterruptedException {
        if (frame < available) return true;
        lock.lock();
        try {
            while (frame >= available && stream == Stream.FILLING) arrived.await();
            return frame < available;
        } finally {
            lock.unlock();
        }
    }

    private void publish(int count, Stream state) {
        lock.lock();
        try {
            available = count;
            stream = state;
            arrived.signalAll();
        } finally {
            lock.unlock();
        }
    }

    Reader reader() {
        return new Reader();
    }

    static final class Writer implements AutoCloseable {
        private static final int FRAME_OVERHEAD = 32;

        private final MediaFrames frames;
        private final int pixels;
        private final byte[] previous;
        private final byte[] planes;
        private final byte[] output;
        private final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        private final ByteBudget.Lease lease;
        private final long scratchBytes;
        private int count;
        private long bytes;
        private long cycle;
        private boolean closed;

        Writer(int width, int height, int frameCount, ByteBudget.Lease lease) throws IOException {
            DecodedFrames.validate(width, height, frameCount);
            this.lease = lease;
            pixels = width * height;
            int frameBytes = pixels * 4;
            // zlib's conservative deflateBound(), so one call always completes a frame.
            int outputBytes = frameBytes + (frameBytes >> 3) + (frameBytes >> 6) + 64;
            scratchBytes = 2L * frameBytes + outputBytes;
            lease.reserve(scratchBytes);
            frames = new MediaFrames(width, height, frameCount);
            previous = new byte[frameBytes];
            planes = new byte[frameBytes];
            output = new byte[outputBytes];
        }

        MediaFrames frames() {
            return frames;
        }

        void add(byte[] argb, int durationMs) throws IOException {
            if (closed || count == frames.chunks.length || argb.length != previous.length || !validDuration(durationMs))
                throw new IOException("Invalid decoded frame");
            if (count == 0) frames.glow = glow(argb, pixels);
            for (int p = 0, i = 0; p < pixels; p++, i += 4) {
                planes[p] = (byte) (argb[i + 1] - previous[i + 1]);
                planes[pixels + p] = (byte) (argb[i + 2] - previous[i + 2]);
                planes[2 * pixels + p] = (byte) (argb[i + 3] - previous[i + 3]);
                planes[3 * pixels + p] = (byte) (argb[i] - previous[i]);
            }
            System.arraycopy(argb, 0, previous, 0, argb.length);
            deflater.reset();
            deflater.setInput(planes);
            deflater.finish();
            int length = deflater.deflate(output);
            if (!deflater.finished()) throw new IOException("Preview frame did not compress");
            lease.reserve(length + FRAME_OVERHEAD);
            bytes += length + FRAME_OVERHEAD;
            cycle += durationMs;
            frames.chunks[count] = Arrays.copyOf(output, length);
            frames.ends[count] = cycle;
            frames.publish(++count, Stream.FILLING);
        }

        static int glow(byte[] argb, int pixels) {
            long red = 0, green = 0, blue = 0, total = 0;
            for (int p = 0, step = Math.max(1, pixels / 4096); p < pixels; p += step) {
                int i = 4 * p, r = argb[i + 1] & 255, g = argb[i + 2] & 255, b = argb[i + 3] & 255;
                int vivid = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
                long weight = (argb[i] & 255) * (8L + vivid);
                red += r * weight;
                green += g * weight;
                blue += b * weight;
                total += weight;
            }
            if (total == 0) return 0;
            double lift = 255.0 * total / Math.max(total, Math.max(red, Math.max(green, blue)));
            lift = Math.min(lift, 2);
            return (int) (red * lift / total) << 16 | (int) (green * lift / total) << 8 | (int) (blue * lift / total);
        }

        MediaFrames finish() throws IOException {
            return finish(frames.chunks.length);
        }

        MediaFrames finish(int expected) throws IOException {
            if (closed || count == 0 || count != expected) throw new IOException("Truncated decoded preview");
            frames.bytes = bytes + 16L * (frames.chunks.length - count);
            frames.publish(count, Stream.COMPLETE);
            close();
            return frames;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            deflater.end();
            lease.release(scratchBytes);
            if (!frames.complete()) frames.publish(count, Stream.FAILED);
        }
    }

    final class Reader implements AutoCloseable {
        private final Inflater inflater = new Inflater();
        private final byte[] planes = new byte[frameBytes()];
        private final byte[] frame = new byte[frameBytes()];
        private final byte[] overflow = new byte[1];
        private int next;

        byte[] next() throws IOException {
            if (next >= available) throw new IOException("Preview frame not decoded yet");
            inflate(chunks[next]);
            int pixels = width * height;
            for (int p = 0, i = 0; p < pixels; p++, i += 4) {
                frame[i] += planes[p];
                frame[i + 1] += planes[pixels + p];
                frame[i + 2] += planes[2 * pixels + p];
                frame[i + 3] += planes[3 * pixels + p];
            }
            next++;
            return frame;
        }

        private void inflate(byte[] chunk) throws IOException {
            inflater.reset();
            inflater.setInput(chunk);
            try {
                // The zlib trailer may remain once the output is full; it must end the stream.
                if (inflater.inflate(planes) != planes.length
                        || inflater.inflate(overflow) != 0
                        || !inflater.finished()
                        || inflater.getRemaining() != 0) throw new IOException("Corrupt preview cache");
            } catch (DataFormatException corrupt) {
                throw new IOException("Corrupt preview cache", corrupt);
            }
        }

        @Override
        public void close() {
            inflater.end();
        }
    }
}
