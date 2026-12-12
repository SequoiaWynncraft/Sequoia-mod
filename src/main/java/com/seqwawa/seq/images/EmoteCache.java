package com.seqwawa.seq.images;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.ChatEmoji;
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

/**
 * Emote textures by Discord emoji id, one shared by every line that shows the emote. Owned by the game
 * thread, which also renders; workers only download, decode and resize.
 *
 * <p>Each id is downloaded once: a failure is remembered until {@link #clear()}, and the decoded frames and a
 * texture stay until the memory limits need their room. The texture holds one texel per screen pixel the
 * emote covers; when the GUI scale, the chat text size or the emote's drawn size changes, it is built again
 * from the kept frames, and the old one draws until the new one is ready. Emotes drawn in the last
 * {@link #VISIBLE_NANOS} are never evicted; the rest go least recently drawn first. An evicted emote keeps its
 * size, so its lines keep their layout, and loads again if a line shows it.
 */
final class EmoteCache {
    static final int MAX_TEXTURES = 256;
    /** Memory the kept frames, compressed, and the textures may take together. */
    static final long MAX_BYTES = 64L * 1024 * 1024;
    static final long IN_FLIGHT_BYTES = 48L * 1024 * 1024;
    /** Emotes remembered at all, with or without a texture; past this the least recently used are forgotten. */
    static final int MAX_ENTRIES = 2048;
    static final long VISIBLE_NANOS = TimeUnit.SECONDS.toNanos(2);
    /** Wait before asking again after the download queue or the memory budget turned a load away. */
    static final long BUSY_RETRY_NANOS = TimeUnit.SECONDS.toNanos(5);
    /** Size of an emote drawn as wide as its image allows: no token's text is too short for it. */
    private static final float ANY_TEXT = Float.POSITIVE_INFINITY;

    /** An uploaded emote texture; the game's is {@link EmoteTexture}, tests use stand-ins. */
    interface Texture {
        long bytes();

        void close();

        GpuTextureView view();

        GlyphRenderTypes renderTypes();
    }

    /** Downloads and decodes one emote on a worker, returning its complete frames. */
    @FunctionalInterface
    interface Loader {
        MediaFrames load(ChatEmoji emoji, MediaCancellation cancellation, ByteBudget.Lease lease) throws Exception;
    }

    /** Uploads a built emote on the game thread, outside rendering. */
    @FunctionalInterface
    interface Uploader {
        Texture upload(Key key, EmoteImage image) throws Exception;
    }

    /** One texture per id; Discord serves an animated emoji's still frame for the other form. */
    record Key(String id, boolean animated) {
        Key(long id, boolean animated) {
            this(Long.toString(id), animated);
        }

        static Key of(ChatEmoji emoji) {
            return new Key(emoji.assetId(), emoji.animated());
        }
    }

    enum State {
        /** Not loading and nothing to draw; loads when asked. */
        IDLE,
        LOADING,
        READY,
        /** Download or decode failed: the emote stays text until {@link #clear()}. */
        FAILED
    }

    /** One emote id. Game thread only. */
    static final class Entry {
        final Key key;
        final ChatEmoji emoji;
        private State state = State.IDLE;
        private EmoteImage.Layout layout;
        private Texture texture;
        /** The decoded frames the texture is built from, while it has one. */
        private MediaFrames frames;
        /** The texels the texture was built at, or last failed to be built at. */
        private EmoteGlyphs.Texels built;
        /** The size a token of this entry's own name was last drawn at, or null. */
        private EmoteGlyphs.Size drawnSize;
        private long lastDrawn;
        private long retryAt;
        private boolean removed;
        /** The download, or the build at a new size, running now. */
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

        /** Its size and frames, once loaded; kept after its texture is evicted. */
        EmoteImage.Layout layout() {
            return layout;
        }

        /** The texture to draw, or null. */
        Texture texture() {
            return texture;
        }

        /** Whether the cache has dropped this entry; its emote has a new entry if asked again. */
        boolean removed() {
            return removed;
        }

        /** Memory its frames and texture take. */
        private long bytes() {
            return (frames == null ? 0 : frames.bytes()) + (texture == null ? 0 : texture.bytes());
        }

    }

    /**
     * The texels an emote {@code width} by {@code height} as downloaded needs at {@code density}: at the size it
     * was last drawn, or before that as wide as its image allows.
     */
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

    /**
     * @param gameThread runs load results on the game thread, between frames
     * @param clock monotonic nanoseconds
     * @param density screen pixels per GUI pixel in chat now, read on the game thread
     * @param widthChanged told of an emote whose drawn width changed: its image arrived, or it turned back into
     *     text after lines were laid out around its image, so lines holding it need laying out again
     */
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

    /** The entry for {@code emoji}'s id, made if it has none. Makes no request. */
    Entry entry(ChatEmoji emoji) {
        Key key = Key.of(emoji);
        Entry entry = entries.get(key);
        if (entry != null) return entry;
        entry = new Entry(emoji, clock.getAsLong());
        entries.put(key, entry);
        trimEntries();
        return entry;
    }

    /** Starts loading {@code entry} unless it is loaded, loading, failed or recently turned away. */
    void request(Entry entry) {
        if (entry.removed || entry.state != State.IDLE || clock.getAsLong() - entry.retryAt < 0) return;
        var drawn = entry.drawnSize;
        double scale = density.getAsDouble();
        var cancellation = new MediaCancellation();
        var task = new FutureTask<Void>(() -> load(entry, drawn, scale, cancellation), null);
        if (start(entry, cancellation, task)) entry.state = State.LOADING;
    }

    /** Hands {@code task} to a worker; turned away, it is tried again in a few seconds. */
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

    /** Notes that a line drew {@code entry} now, which keeps its texture. */
    void drawn(Entry entry) {
        entry.lastDrawn = clock.getAsLong();
    }

    /**
     * Notes that a token of {@code emoji} drew {@code entry} now at {@code size}. A token of the entry's own
     * name sets the size its texture is built at; other names of the same emote draw that texture.
     */
    void drawn(Entry entry, ChatEmoji emoji, EmoteGlyphs.Size size) {
        drawn(entry);
        if (emoji.equals(entry.emoji)) entry.drawnSize = size;
    }

    /** On a worker: downloads, decodes and builds an emote. */
    private void load(Entry entry, EmoteGlyphs.Size drawn, double scale, MediaCancellation cancellation) {
        run(cancellation, lease -> {
            cancellation.check();
            MediaFrames frames = loader.load(entry.emoji, cancellation, lease);
            cancellation.check();
            var texels = texels(frames.width(), frames.height(), drawn, scale);
            return new Built(frames, texels, EmoteImage.of(frames, texels, lease, cancellation));
        }, (built, error, lease) -> finishLoad(entry, cancellation, built, error, lease));
    }

    /** On a worker: builds a loaded emote's texture again at {@code texels}, from its kept frames. */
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

    /** Runs {@code work} under an in-flight lease and hands its result to the game thread, unless cancelled. */
    private void run(MediaCancellation cancellation, Work work, Finish finish) {
        var lease = inFlight.open();
        boolean posted = false;
        try {
            Built built = null;
            Throwable failure = null;
            try {
                built = work.run(lease);
                cancellation.check();
            } catch (Exception | Error error) { // An Error must still end the load, not leave it loading.
                failure = error;
            }
            if (cancellation.isCancelled()) return;
            var result = built;
            var error = failure;
            posted = post(() -> {
                try {
                    // Clearing or forgetting an entry cancels its work, so this also skips those.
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
                // From text to the image, or to an image of another size; an evicted emote coming back as it
                // was changes nothing, since its lines kept its room.
                boolean resized = !built.image().layout().sameSize(entry.layout);
                entry.layout = built.image().layout();
                entry.texture = texture;
                entry.frames = built.frames();
                entry.built = built.texels();
                entry.state = State.READY;
                // A line asked for it just now, so it counts as on screen and is never evicted on arrival.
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
        if (entry.layout != null) {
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
        // Keep drawing the texture it has; a build that failed once is not tried again at this size.
        if (error != null) SeqClient.LOGGER.debug("[Emotes] {} stays at its old size", entry.emoji.token(), error);
        entry.built = texels;
    }

    /**
     * Client tick: builds again the textures on screen whose size no longer matches it, and frees textures past
     * the limits that are no longer on screen. One off screen is built again once a line shows it.
     */
    void maintain() {
        double scale = density.getAsDouble();
        long now = clock.getAsLong();
        for (var entry : entries.values()) {
            if (entry.state != State.READY || entry.task != null || now - entry.retryAt < 0
                    || now - entry.lastDrawn >= VISIBLE_NANOS) continue;
            var texels = texels(entry.layout.width(), entry.layout.height(), entry.drawnSize, scale);
            if (texels.equals(entry.built)) continue;
            var frames = entry.frames;
            var cancellation = new MediaCancellation();
            start(entry, cancellation, new FutureTask<>(() -> rebuild(entry, frames, texels, cancellation), null));
        }
        if (textures > MAX_TEXTURES || bytes > MAX_BYTES) trimTextures();
    }

    /** Evicts least recently drawn textures not on screen until both limits hold, or only visible ones remain. */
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

    /** Forgets the least recently used entries past {@link #MAX_ENTRIES}, except those on screen. */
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

    /** Cancels and frees an entry; says whether lines may have been laid out around its image. */
    private boolean release(Entry entry) {
        entry.removed = true;
        cancel(entry);
        closeTexture(entry);
        return entry.layout != null;
    }

    /** Cancels the entry's download or build, if one is running. */
    private void cancel(Entry entry) {
        if (entry.cancellation != null) entry.cancellation.cancel();
        if (entry.task != null) {
            entry.task.cancel(true);
            workers.remove(entry.task);
        }
        entry.cancellation = null;
        entry.task = null;
    }

    /** Frees the entry's texture and the frames it was built from. */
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

    /** Cancels every load and frees every texture, forgetting failures too. Call outside rendering. */
    void clear() {
        entries.values().forEach(this::release);
        entries.clear();
        textures = 0;
        bytes = 0;
    }

    int size() {
        return entries.size();
    }

    /** Whether any emote is downloading or decoding. */
    boolean loading() {
        for (var entry : entries.values()) if (entry.state == State.LOADING) return true;
        return false;
    }

    int textures() {
        return textures;
    }

    /** Memory the kept frames and the textures take. */
    long bytes() {
        return bytes;
    }

    long inFlightBytes() {
        return inFlight.used();
    }
}
