package com.seqwawa.seq.images;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.DiscordEmoji;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import net.minecraft.client.gui.font.GlyphRenderTypes;

/**
 * Emote textures by Discord emoji id, one shared by every line that shows the emote. Owned by the game
 * thread, which also renders; workers only download and decode.
 *
 * <p>Each id is downloaded once: a failure is remembered until {@link #clear()}, and a texture stays until the
 * texture limits need its room. Emotes drawn in the last {@link #VISIBLE_NANOS} are never evicted; the rest
 * go least recently drawn first. An evicted emote keeps its size, so its lines keep their layout, and loads
 * again if a line shows it.
 */
final class EmoteCache {
    static final int MAX_TEXTURES = 256;
    static final long TEXTURE_BYTES = 32L * 1024 * 1024;
    static final long IN_FLIGHT_BYTES = 48L * 1024 * 1024;
    /** Emotes remembered at all, with or without a texture; past this the least recently used are forgotten. */
    static final int MAX_ENTRIES = 2048;
    static final long VISIBLE_NANOS = TimeUnit.SECONDS.toNanos(2);
    /** Wait before asking again after the download queue or the memory budget turned a load away. */
    static final long BUSY_RETRY_NANOS = TimeUnit.SECONDS.toNanos(5);

    /** An uploaded emote texture; the game's is {@link EmoteTexture}, tests use stand-ins. */
    interface Texture {
        long bytes();

        void close();

        GpuTextureView view();

        GlyphRenderTypes renderTypes();
    }

    /** Downloads and decodes one emote on a worker. */
    @FunctionalInterface
    interface Loader {
        EmoteImage load(DiscordEmoji emoji, MediaCancellation cancellation, ByteBudget.Lease lease) throws Exception;
    }

    /** Uploads a loaded emote on the game thread, outside rendering. */
    @FunctionalInterface
    interface Uploader {
        Texture upload(Key key, EmoteImage image) throws Exception;
    }

    /** One texture per id; Discord serves an animated emoji's still frame for the other form. */
    record Key(long id, boolean animated) {
        static Key of(DiscordEmoji emoji) {
            return new Key(emoji.id(), emoji.animated());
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
        final DiscordEmoji emoji;
        private State state = State.IDLE;
        private EmoteImage.Layout layout;
        private Texture texture;
        private long lastDrawn;
        private long retryAt;
        private boolean removed;
        private MediaCancellation cancellation;
        private FutureTask<Void> task;

        Entry(DiscordEmoji emoji, long now) {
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
    }

    private final LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final ThreadPoolExecutor workers;
    private final Executor gameThread;
    private final Loader loader;
    private final Uploader uploader;
    private final LongSupplier clock;
    private final ByteBudget inFlight = new ByteBudget(IN_FLIGHT_BYTES);
    private final Consumer<Key> widthChanged;
    private int textures;
    private long textureBytes;

    /**
     * @param gameThread runs load results on the game thread, between frames
     * @param clock monotonic nanoseconds
     * @param widthChanged told of an emote whose drawn width changed: its image arrived, or it turned back into
     *     text after lines were laid out around its image, so lines holding it need laying out again
     */
    EmoteCache(ThreadPoolExecutor workers, Executor gameThread, Loader loader, Uploader uploader,
               LongSupplier clock, Consumer<Key> widthChanged) {
        this.workers = workers;
        this.gameThread = gameThread;
        this.loader = loader;
        this.uploader = uploader;
        this.clock = clock;
        this.widthChanged = widthChanged;
    }

    /** Stub: the scale is not read yet. */
    EmoteCache(ThreadPoolExecutor workers, Executor gameThread, Loader loader, Uploader uploader,
               LongSupplier clock, java.util.function.DoubleSupplier density, Consumer<Key> widthChanged) {
        this(workers, gameThread, loader, uploader, clock, widthChanged);
    }

    /** The entry for {@code emoji}'s id, made if it has none. Makes no request. */
    Entry entry(DiscordEmoji emoji) {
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
        var cancellation = new MediaCancellation();
        var task = new FutureTask<Void>(() -> run(entry, cancellation), null);
        entry.state = State.LOADING;
        entry.cancellation = cancellation;
        entry.task = task;
        try {
            workers.execute(task);
        } catch (RejectedExecutionException busy) {
            entry.state = State.IDLE;
            entry.cancellation = null;
            entry.task = null;
            entry.retryAt = clock.getAsLong() + BUSY_RETRY_NANOS;
        }
    }

    /** Notes that a line drew {@code entry} now, which keeps its texture. */
    void drawn(Entry entry) {
        entry.lastDrawn = clock.getAsLong();
    }

    /** Stub: the drawn size is not used yet. */
    void drawn(Entry entry, DiscordEmoji emoji, EmoteGlyphs.Size size) {
        drawn(entry);
    }

    private void run(Entry entry, MediaCancellation cancellation) {
        var lease = inFlight.open();
        boolean posted = false;
        try {
            EmoteImage image = null;
            Throwable failure = null;
            try {
                cancellation.check();
                image = loader.load(entry.emoji, cancellation, lease);
                cancellation.check();
            } catch (Exception | Error error) { // An Error must still end the load, not leave it loading.
                failure = error;
            }
            if (cancellation.isCancelled()) return;
            var loaded = image;
            var error = failure;
            posted = post(() -> finish(entry, cancellation, loaded, error, lease));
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

    private void finish(Entry entry, MediaCancellation cancellation, EmoteImage image, Throwable error,
                        ByteBudget.Lease lease) {
        try {
            // Clearing or forgetting an entry cancels its load, so this also skips those.
            if (cancellation.isCancelled() || entry.removed) return;
            entry.task = null;
            entry.cancellation = null;
            if (error == null) {
                try {
                    Texture texture = uploader.upload(entry.key, image);
                    // From text to the image, or to an image of another size; an evicted emote coming back as
                    // it was changes nothing, since its lines kept its room.
                    boolean resized = !image.layout().equals(entry.layout);
                    entry.layout = image.layout();
                    entry.texture = texture;
                    entry.state = State.READY;
                    // A line asked for it just now, so it counts as on screen and is never evicted on arrival.
                    entry.lastDrawn = clock.getAsLong();
                    textures++;
                    textureBytes += texture.bytes();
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
            SeqClient.LOGGER.debug("[Emotes] :{}: ({}) stays text", entry.emoji.name(), entry.key.id(), error);
            entry.state = State.FAILED;
            if (entry.layout != null) {
                entry.layout = null;
                widthChanged.accept(entry.key);
            }
        } finally {
            lease.close();
        }
    }

    /** Client tick: frees textures past the limits that are no longer on screen. */
    void maintain() {
        if (textures > MAX_TEXTURES || textureBytes > TEXTURE_BYTES) trimTextures();
    }

    /** Evicts least recently drawn textures not on screen until both limits hold, or only visible ones remain. */
    private void trimTextures() {
        long now = clock.getAsLong();
        while (textures > MAX_TEXTURES || textureBytes > TEXTURE_BYTES) {
            Entry oldest = null;
            for (var entry : entries.values())
                if (entry.texture != null
                        && now - entry.lastDrawn >= VISIBLE_NANOS
                        && (oldest == null || entry.lastDrawn - oldest.lastDrawn < 0)) oldest = entry;
            if (oldest == null) return;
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
        if (entry.cancellation != null) entry.cancellation.cancel();
        if (entry.task != null) {
            entry.task.cancel(true);
            workers.remove(entry.task);
        }
        entry.cancellation = null;
        entry.task = null;
        closeTexture(entry);
        return entry.layout != null;
    }

    private void closeTexture(Entry entry) {
        if (entry.texture == null) return;
        textures--;
        textureBytes -= entry.texture.bytes();
        try {
            entry.texture.close();
        } catch (RuntimeException failure) {
            SeqClient.LOGGER.debug("[Emotes] Could not free a texture", failure);
        }
        entry.texture = null;
    }

    /** Cancels every load and frees every texture, forgetting failures too. Call outside rendering. */
    void clear() {
        entries.values().forEach(this::release);
        entries.clear();
        textures = 0;
        textureBytes = 0;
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

    long textureBytes() {
        return textureBytes;
    }

    long inFlightBytes() {
        return inFlight.used();
    }
}
