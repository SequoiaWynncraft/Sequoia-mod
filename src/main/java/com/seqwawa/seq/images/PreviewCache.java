package com.seqwawa.seq.images;

import com.seqwawa.seq.client.SeqClient;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import net.minecraft.client.gui.GuiGraphics;

final class PreviewCache {
    static final long RETAINED_BYTES = 64L * 1024 * 1024;
    static final long IN_FLIGHT_BYTES = 96L * 1024 * 1024;
    static final long TEXTURE_BYTES = 96L * 1024 * 1024;
    static final int MAX_ENTRIES = 32;
    static final long ACTIVE_NANOS = TimeUnit.SECONDS.toNanos(1);
    static final long IDLE_TEXTURE_NANOS = TimeUnit.SECONDS.toNanos(30);

    @FunctionalInterface
    interface Loader {
        MediaFrames load(
                URI media, MediaCancellation cancellation, ByteBudget.Lease lease, Consumer<MediaFrames> firstFrame)
                throws Exception;
    }

    static final class Preview {
        final String key;
        final URI link;
        final URI source;
        private PreviewState state = new PreviewState.Loading();
        private MediaCancellation cancellation;
        private FutureTask<Void> task;
        private PreviewPlayer player;
        private long lastUsed;
        private long retained;

        Preview(String key, URI link, URI source, long now) {
            this.key = key;
            this.link = link;
            this.source = source;
            this.lastUsed = now;
        }

        String problem(long now) {
            return PreviewState.problem(state, now);
        }

        MediaFrames frames() {
            return state instanceof PreviewState.Ready ready ? ready.frames() : null;
        }

        boolean active(long now) {
            return now - lastUsed < ACTIVE_NANOS;
        }

        private long complete(MediaFrames frames) {
            task = null;
            state = new PreviewState.Ready(frames);
            retained = frames.bytes();
            return retained;
        }

        private PreviewPlayer fail(PreviewState failure) {
            task = null;
            state = failure;
            return detachPlayer();
        }

        private long release(ThreadPoolExecutor workers) {
            if (cancellation != null) cancellation.cancel();
            if (task != null) {
                task.cancel(true);
                workers.remove(task);
                task = null;
            }
            state = new PreviewState.Failed(PreviewState.BLOCKED);
            long freed = retained;
            retained = 0;
            return freed;
        }

        private PreviewPlayer detachPlayer() {
            var detached = player;
            player = null;
            return detached;
        }
    }

    private final LinkedHashMap<String, Preview> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final List<PreviewPlayer> retiredPlayers = new ArrayList<>();
    private final ThreadPoolExecutor workers;
    private final Executor mainThread;
    private final Loader loader;
    private final ByteBudget inFlight = new ByteBudget(IN_FLIGHT_BYTES);
    private final Set<ByteBudget.Lease> postedLeases = ConcurrentHashMap.newKeySet();
    private final LongSupplier clock;
    private Preview shown;
    private long retainedBytes;
    private long textureBytes;

    PreviewCache(ThreadPoolExecutor workers, Executor mainThread, Loader loader, LongSupplier clock) {
        this.workers = workers;
        this.mainThread = mainThread;
        this.loader = loader;
        this.clock = clock;
    }

    long now() {
        return clock.getAsLong();
    }

    Preview get(URI link) {
        long now = now();
        String key = link.toString();
        URI source = BridgeMedia.resolve(link);
        Preview found = entries.get(key);
        boolean retry = found != null && shown != found && found.problem(now) != null;
        if (found != null && !retry && source.equals(found.source)) {
            use(found, now);
            return found;
        }
        if (found != null) evict(found);
        var preview = new Preview(key, link, source, now);
        entries.put(key, preview);
        use(preview, now);
        load(preview);
        trim(now);
        return preview;
    }

    private void load(Preview preview) {
        var cancellation = new MediaCancellation();
        var task = new FutureTask<Void>(() -> run(preview, cancellation), null);
        preview.task = task;
        preview.cancellation = cancellation;
        try {
            workers.execute(task);
        } catch (RejectedExecutionException busy) {
            retire(preview.fail(new PreviewState.Failed(PreviewState.BUSY)));
        }
    }

    private void run(Preview preview, MediaCancellation cancellation) {
        var lease = inFlight.open();
        boolean posted = false;
        try {
            MediaFrames frames = null;
            Throwable failure = null;
            try {
                cancellation.check();
                frames = loader.load(
                        preview.source,
                        cancellation,
                        lease,
                        first -> post(() -> {
                            if (!cancellation.isCancelled() && preview.state instanceof PreviewState.Loading)
                                preview.state = new PreviewState.Ready(first);
                        }));
                cancellation.check();
            } catch (Exception | Error error) {
                failure = error;
            }
            postedLeases.add(lease);
            if (cancellation.isCancelled()) return;
            var loaded = frames;
            var error = failure;
            posted = post(() -> finish(preview, cancellation, loaded, error, lease));
        } finally {
            if (!posted) {
                postedLeases.remove(lease);
                lease.close();
            }
        }
    }

    private void use(Preview preview, long now) {
        if (shown != preview) dismiss(shown);
        preview.lastUsed = now;
        shown = preview;
    }

    void dismiss(Preview preview) {
        if (preview == null || shown != preview) return;
        shown = null;
        if (preview.task != null && !preview.task.isDone()) evict(preview);
    }

    private boolean post(Runnable task) {
        try {
            mainThread.execute(task);
            return true;
        } catch (RejectedExecutionException stopping) {
            return false;
        }
    }

    private void finish(
            Preview preview,
            MediaCancellation cancellation,
            MediaFrames frames,
            Throwable error,
            ByteBudget.Lease lease) {
        try {
            if (cancellation.isCancelled()) return;
            long now = now();
            if (error == null) {
                retainedBytes += preview.complete(frames);
                trim(now);
            } else {
                retire(preview.fail(PreviewState.failedWith(error, now)));
                SeqClient.LOGGER.debug("[Images] Preview failed: {}", preview.problem(now), error);
            }
        } finally {
            postedLeases.remove(lease);
            lease.close();
        }
    }

    boolean prepare(Preview preview) {
        long now = now();
        var frames = preview.frames();
        if (frames == null || entries.get(preview.key) != preview) return false;
        use(preview, now);
        try {
            if (preview.player == null) preview.player = new PreviewPlayer(frames, now);
            var tile = preview.player.nextTile();
            if (tile != null && makeTextureRoom(preview, tile.bytes())) {
                preview.player.addTile(tile);
                textureBytes += tile.bytes();
            }
            return preview.player.prepare(now);
        } catch (IOException | RuntimeException failure) {
            SeqClient.LOGGER.debug("[Images] Preview could not be displayed", failure);
            release(preview);
            return false;
        }
    }

    void draw(Preview preview, GuiGraphics graphics, int x, int y, int w, int h, int tint) {
        preview.player.draw(graphics, x, y, w, h, now(), tint);
    }

    private boolean makeTextureRoom(Preview drawing, long bytes) {
        long closing = 0;
        for (var player : retiredPlayers) closing += player.textureBytes();
        while (textureBytes - closing + bytes > TEXTURE_BYTES) {
            Preview oldest = null;
            for (var preview : entries.values())
                if (preview != drawing
                        && preview.player != null
                        && (oldest == null || preview.player.lastDrawn() < oldest.player.lastDrawn())) oldest = preview;
            if (oldest == null) break;
            closing += oldest.player.textureBytes();
            retire(oldest.detachPlayer());
        }
        return textureBytes + bytes <= TEXTURE_BYTES;
    }

    void maintain() {
        long now = now();
        if (shown != null && !shown.active(now)) dismiss(shown);
        for (var preview : entries.values())
            if (preview.player != null && !preview.active(now) && now - preview.player.lastDrawn() > IDLE_TEXTURE_NANOS)
                retire(preview.detachPlayer());
        trim(now);
        closeRetiredPlayers();
    }

    private void trim(long now) {
        Iterator<Preview> eldest = entries.values().iterator();
        while ((entries.size() > MAX_ENTRIES || retainedBytes > RETAINED_BYTES) && eldest.hasNext()) {
            var preview = eldest.next();
            if (preview == shown && preview.active(now)) continue;
            eldest.remove();
            release(preview);
        }
    }

    private void evict(Preview preview) {
        entries.remove(preview.key);
        release(preview);
    }

    private void release(Preview preview) {
        retainedBytes -= preview.release(workers);
        retire(preview.detachPlayer());
    }

    private void retire(PreviewPlayer player) {
        if (player != null) retiredPlayers.add(player);
    }

    private void closeRetiredPlayers() {
        for (var player : retiredPlayers) {
            textureBytes -= player.textureBytes();
            player.close();
        }
        retiredPlayers.clear();
    }

    void clear() {
        entries.values().forEach(this::release);
        entries.clear();
        shown = null;
        closeRetiredPlayers();
        retainedBytes = 0;
        postedLeases.removeIf(lease -> {
            lease.close();
            return true;
        });
    }

    long retainedBytes() {
        return retainedBytes;
    }

    long inFlightBytes() {
        return inFlight.used();
    }

    int size() {
        return entries.size();
    }
}
