package com.seqwawa.seq.images;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.ChatEmoji;
import com.seqwawa.seq.model.DiscordSticker;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;
import net.minecraft.client.gui.font.GlyphRenderTypes;

final class EmoteCache {
    static final int MAX_TEXTURES = 256;
    static final long MAX_BYTES = 64L * 1024 * 1024;
    static final long IN_FLIGHT_BYTES = 48L * 1024 * 1024;
    static final int MAX_ENTRIES = 2048;
    static final long VISIBLE_NANOS = TimeUnit.SECONDS.toNanos(2);
    static final long BUSY_RETRY_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final float ANY_TEXT = Float.POSITIVE_INFINITY;

    interface Texture {
        long bytes();

        void close();

        GpuTextureView view();

        GlyphRenderTypes renderTypes();
    }

    @FunctionalInterface
    interface Loader {
        MediaFrames load(ChatEmoji emoji, MediaCancellation cancellation, ByteBudget.Lease lease) throws Exception;
    }

    @FunctionalInterface
    interface Uploader {
        Texture upload(Key key, EmoteImage image) throws Exception;
    }

    record Key(String id, boolean animated) {
        Key(long id, boolean animated) {
            this(Long.toString(id), animated);
        }

        static Key of(ChatEmoji emoji) {
            return new Key(emoji.assetId(), emoji.animated());
        }
    }

    enum State {
        IDLE,
        LOADING,
        READY,
        FAILED
    }

    static final class Entry {
        final Key key;
        final ChatEmoji emoji;
        private State state = State.IDLE;
        private EmoteImage.Layout layout;
        private Texture texture;
        private MediaFrames frames;
        private EmoteGlyphs.Texels built;
        private EmoteGlyphs.Size drawnSize;
        private long lastDrawn;
        private long retryAt;
        private boolean removed;
        private MediaCancellation cancellation;
        private FutureTask<Void> task;

        Entry(ChatEmoji emoji, long now) {
            this.key = Key.of(emoji);
            this.emoji = emoji;
            this.lastDrawn = now - VISIBLE_NANOS;
            this.retryAt = now;
        }

        State state() {
            return state;
        }

        EmoteImage.Layout layout() {
            return layout;
        }

        Texture texture() {
            return texture;
        }

        boolean removed() {
            return removed;
        }

        private long bytes() {
            return (frames == null ? 0 : frames.bytes()) + (texture == null ? 0 : texture.bytes());
        }

    }

    private static EmoteGlyphs.Texels texels(int width, int height, EmoteGlyphs.Size drawn, double density) {
        return EmoteGlyphs.texels(drawn != null ? drawn : EmoteGlyphs.size(width, height, ANY_TEXT), density);
    }

    private final LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final ThreadPoolExecutor workers;
    private final Executor gameThread;
    private final Loader loader;
    private final Uploader uploader;
    private final LongSupplier clock;
    private final DoubleSupplier density;
    private final ByteBudget inFlight = new ByteBudget(IN_FLIGHT_BYTES);
    private final Consumer<Key> widthChanged;
    private int textures;
    private long bytes;

    EmoteCache(ThreadPoolExecutor workers, Executor gameThread, Loader loader, Uploader uploader,
               LongSupplier clock, DoubleSupplier density, Consumer<Key> widthChanged) {
        this.workers = workers;
        this.gameThread = gameThread;
        this.loader = loader;
        this.uploader = uploader;
        this.clock = clock;
        this.density = density;
        this.widthChanged = widthChanged;
    }

    Entry entry(ChatEmoji emoji) {
        Key key = Key.of(emoji);
        Entry entry = entries.get(key);
        if (entry != null) return entry;
        entry = new Entry(emoji, clock.getAsLong());
        entries.put(key, entry);
        trimEntries();
        return entry;
    }

    void request(Entry entry) {
        if (entry.removed || entry.state != State.IDLE || clock.getAsLong() - entry.retryAt < 0) return;
        var drawn = entry.drawnSize;
        double scale = density.getAsDouble();
        var cancellation = new MediaCancellation();
        var task = new FutureTask<Void>(() -> load(entry, drawn, scale, cancellation), null);
        if (start(entry, cancellation, task)) entry.state = State.LOADING;
    }

    private boolean start(Entry entry, MediaCancellation cancellation, FutureTask<Void> task) {
        entry.cancellation = cancellation;
        entry.task = task;
        try {
            workers.execute(task);
            return true;
        } catch (RejectedExecutionException busy) {
            entry.cancellation = null;
            entry.task = null;
            entry.retryAt = clock.getAsLong() + BUSY_RETRY_NANOS;
            return false;
        }
    }

    void drawn(Entry entry) {
        entry.lastDrawn = clock.getAsLong();
    }

    void drawn(Entry entry, ChatEmoji emoji, EmoteGlyphs.Size size) {
        drawn(entry);
        if (emoji.equals(entry.emoji)) entry.drawnSize = size;
    }

    private void load(Entry entry, EmoteGlyphs.Size drawn, double scale, MediaCancellation cancellation) {
        run(cancellation, lease -> {
            cancellation.check();
            MediaFrames frames = loader.load(entry.emoji, cancellation, lease);
            cancellation.check();
            var texels = entry.emoji instanceof DiscordSticker ? StickerRows.texels(frames)
                    : texels(frames.width(), frames.height(), drawn, scale);
            return new Built(frames, texels, EmoteImage.of(frames, texels, lease, cancellation));
        }, (built, error, lease) -> finishLoad(entry, cancellation, built, error, lease));
    }

    private void rebuild(Entry entry, MediaFrames frames, EmoteGlyphs.Texels texels, MediaCancellation cancellation) {
        run(cancellation, lease -> new Built(frames, texels, EmoteImage.of(frames, texels, lease, cancellation)),
                (built, error, lease) -> finishRebuild(entry, cancellation, texels, built, error, lease));
    }

    private record Built(MediaFrames frames, EmoteGlyphs.Texels texels, EmoteImage image) {}

    @FunctionalInterface
    private interface Work {
        Built run(ByteBudget.Lease lease) throws Exception;
    }

    @FunctionalInterface
    private interface Finish {
        void run(Built built, Throwable error, ByteBudget.Lease lease);
    }

    private void run(MediaCancellation cancellation, Work work, Finish finish) {
        var lease = inFlight.open();
        boolean posted = false;
        try {
            Built built = null;
            Throwable failure = null;
            try {
                built = work.run(lease);
                cancellation.check();
            } catch (Exception | Error error) {
                failure = error;
            }
            if (cancellation.isCancelled()) return;
            var result = built;
            var error = failure;
            posted = post(() -> {
                try {
                    if (!cancellation.isCancelled()) finish.run(result, error, lease);
                } finally {
                    lease.close();
                }
            });
        } finally {
            if (!posted) lease.close();
        }
    }

    private boolean post(Runnable task) {
        try {
            gameThread.execute(task);
            return true;
        } catch (RejectedExecutionException stopping) {
            return false;
        }
    }

    private void finishLoad(Entry entry, MediaCancellation cancellation, Built built, Throwable error,
                            ByteBudget.Lease lease) {
        if (entry.removed || entry.cancellation != cancellation) return;
        entry.task = null;
        entry.cancellation = null;
        if (error == null) {
            try {
                Texture texture = uploader.upload(entry.key, built.image());
                boolean resized = !built.image().layout().sameSize(entry.layout);
                entry.layout = built.image().layout();
                entry.texture = texture;
                if (!(entry.emoji instanceof DiscordSticker)) entry.frames = built.frames();
                entry.built = built.texels();
                entry.state = State.READY;
                entry.lastDrawn = clock.getAsLong();
                textures++;
                bytes += entry.bytes();
                trimTextures();
                if (resized) widthChanged.accept(entry.key);
                return;
            } catch (Exception | Error uploadFailure) {
                error = uploadFailure;
            }
        }
        if (error instanceof ByteBudget.Exhausted) {
            entry.state = State.IDLE;
            entry.retryAt = clock.getAsLong() + BUSY_RETRY_NANOS;
            return;
        }
        SeqClient.LOGGER.debug("[Emotes] {} ({}) stays text", entry.emoji.token(), entry.key.id(), error);
        entry.state = State.FAILED;
        if (entry.layout != null || entry.emoji instanceof DiscordSticker) {
            entry.layout = null;
            widthChanged.accept(entry.key);
        }
    }

    private void finishRebuild(Entry entry, MediaCancellation cancellation, EmoteGlyphs.Texels texels, Built built,
                               Throwable error, ByteBudget.Lease lease) {
        if (entry.removed || entry.cancellation != cancellation) return;
        entry.task = null;
        entry.cancellation = null;
        if (error == null && entry.texture != null) {
            try {
                Texture texture = uploader.upload(entry.key, built.image());
                bytes -= entry.bytes();
                close(entry.texture);
                entry.texture = texture;
                entry.layout = built.image().layout();
                entry.built = texels;
                bytes += entry.bytes();
                return;
            } catch (Exception | Error uploadFailure) {
                error = uploadFailure;
            }
        }
        if (error instanceof ByteBudget.Exhausted) {
            entry.retryAt = clock.getAsLong() + BUSY_RETRY_NANOS;
            return;
        }
        if (error != null) SeqClient.LOGGER.debug("[Emotes] {} stays at its old size", entry.emoji.token(), error);
        entry.built = texels;
    }

    void maintain() {
        double scale = density.getAsDouble();
        long now = clock.getAsLong();
        for (var entry : entries.values()) {
            if (entry.state != State.READY || entry.task != null || now - entry.retryAt < 0
                    || now - entry.lastDrawn >= VISIBLE_NANOS) continue;
            if (entry.emoji instanceof DiscordSticker) continue;
            var texels = texels(entry.layout.width(), entry.layout.height(), entry.drawnSize, scale);
            if (texels.equals(entry.built)) continue;
            var frames = entry.frames;
            var cancellation = new MediaCancellation();
            start(entry, cancellation, new FutureTask<>(() -> rebuild(entry, frames, texels, cancellation), null));
        }
        if (textures > MAX_TEXTURES || bytes > MAX_BYTES) trimTextures();
    }

    private void trimTextures() {
        long now = clock.getAsLong();
        while (textures > MAX_TEXTURES || bytes > MAX_BYTES) {
            Entry oldest = null;
            for (var entry : entries.values())
                if (entry.texture != null
                        && now - entry.lastDrawn >= VISIBLE_NANOS
                        && (oldest == null || entry.lastDrawn - oldest.lastDrawn < 0)) oldest = entry;
            if (oldest == null) return;
            cancel(oldest);
            closeTexture(oldest);
            oldest.state = State.IDLE;
        }
    }

    private void trimEntries() {
        if (entries.size() <= MAX_ENTRIES) return;
        long now = clock.getAsLong();
        Iterator<Entry> eldest = entries.values().iterator();
        while (entries.size() > MAX_ENTRIES && eldest.hasNext()) {
            var entry = eldest.next();
            if (now - entry.lastDrawn < VISIBLE_NANOS) continue;
            eldest.remove();
            if (release(entry)) widthChanged.accept(entry.key);
        }
    }

    private boolean release(Entry entry) {
        entry.removed = true;
        cancel(entry);
        closeTexture(entry);
        return entry.layout != null;
    }

    private void cancel(Entry entry) {
        if (entry.cancellation != null) entry.cancellation.cancel();
        if (entry.task != null) {
            entry.task.cancel(true);
            workers.remove(entry.task);
        }
        entry.cancellation = null;
        entry.task = null;
    }

    private void closeTexture(Entry entry) {
        if (entry.texture == null) return;
        textures--;
        bytes -= entry.bytes();
        close(entry.texture);
        entry.texture = null;
        entry.frames = null;
        entry.built = null;
    }

    private static void close(Texture texture) {
        try {
            texture.close();
        } catch (RuntimeException failure) {
            SeqClient.LOGGER.debug("[Emotes] Could not free a texture", failure);
        }
    }

    void clearStickers() {
        entries.values().removeIf(entry -> {
            if (!(entry.emoji instanceof DiscordSticker)) return false;
            release(entry);
            return true;
        });
    }

    void clear() {
        entries.values().forEach(this::release);
        entries.clear();
        textures = 0;
        bytes = 0;
    }

    int size() {
        return entries.size();
    }

    boolean loading() {
        for (var entry : entries.values()) if (entry.state == State.LOADING) return true;
        return false;
    }

    int textures() {
        return textures;
    }

    long bytes() {
        return bytes;
    }

    long inFlightBytes() {
        return inFlight.used();
    }
}
