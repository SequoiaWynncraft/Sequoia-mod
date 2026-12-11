package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.seqwawa.seq.model.DiscordEmoji;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class EmoteCacheTest {
    private static final DiscordEmoji HAPPY = new DiscordEmoji("steamhappy", 1221539839619633363L, false);
    private static final DiscordEmoji HAPPY_RENAMED = new DiscordEmoji("happy", 1221539839619633363L, false);
    private static final DiscordEmoji HYPE = new DiscordEmoji("seqHype", 1134143577438564402L, true);
    private static final DiscordEmoji PLEADING = new DiscordEmoji("cat_pleading", 1221552852917424199L, false);
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);

    /** A texture that only records its size and whether it was freed. */
    static final class FakeTexture implements EmoteCache.Texture {
        final long bytes;
        boolean closed;

        FakeTexture(long bytes) {
            this.bytes = bytes;
        }

        @Override
        public long bytes() {
            return bytes;
        }

        @Override
        public void close() {
            closed = true;
        }

        @Override
        public GpuTextureView view() {
            return null;
        }

        @Override
        public GlyphRenderTypes renderTypes() {
            return null;
        }
    }

    private final LinkedBlockingQueue<Runnable> gameThread = new LinkedBlockingQueue<>();
    private final AtomicLong clock = new AtomicLong(1_000 * SECOND);
    private final AtomicInteger loads = new AtomicInteger();
    /** Emotes whose drawn width changed, in order. */
    private final List<EmoteCache.Key> resized = new ArrayList<>();
    private final List<FakeTexture> uploaded = new ArrayList<>();
    /** Every image uploaded, in order. */
    private final List<EmoteImage> images = new ArrayList<>();
    /** GUI scale times chat scale, as the game reports it. */
    private double density = 2;
    private ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private long textureBytes = 1_000;

    @AfterEach
    void stopWorkers() {
        workers.shutdownNow();
    }

    /** A still 48 by 48 emote, as a successful download and decode gives. */
    static MediaFrames still() throws IOException {
        return EmoteImageTest.frames(48, 48, 100, 0xFFFFFFFF);
    }

    /** Memory the cache charges for {@link #still()}'s frames, beside the texture. */
    static long stillBytes() {
        try {
            return still().bytes();
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private EmoteCache cache(EmoteCache.Loader loader) {
        return new EmoteCache(workers, gameThread::add, (emoji, cancellation, lease) -> {
            loads.incrementAndGet();
            return loader.load(emoji, cancellation, lease);
        }, (key, image) -> {
            var texture = new FakeTexture(textureBytes);
            uploaded.add(texture);
            images.add(image);
            return texture;
        }, clock::get, () -> density, resized::add);
    }

    private EmoteCache stills() {
        return cache((emoji, cancellation, lease) -> still());
    }

    /** Runs the next load result the workers handed to the game thread. */
    private void runGameThread() throws InterruptedException {
        Runnable task = gameThread.poll(30, TimeUnit.SECONDS);
        assertNotNull(task, "no load finished");
        task.run();
    }

    private EmoteCache.Entry load(EmoteCache cache, DiscordEmoji emoji) throws InterruptedException {
        var entry = cache.entry(emoji);
        cache.request(entry);
        runGameThread();
        return entry;
    }

    @Test
    void eachIdDownloadsOnceAndEveryNameSharesItsTexture() throws Exception {
        var cache = stills();
        var entry = cache.entry(HAPPY);
        cache.request(entry);
        cache.request(entry);
        cache.request(cache.entry(HAPPY_RENAMED));
        assertSame(entry, cache.entry(HAPPY_RENAMED));
        assertEquals(EmoteCache.State.LOADING, entry.state());
        runGameThread();
        assertEquals(EmoteCache.State.READY, entry.state());
        assertNotNull(entry.texture());
        cache.request(entry);
        assertEquals(1, loads.get());
        assertEquals(1, uploaded.size());
        assertEquals(0, gameThread.size());
        assertFalse(cache.loading());
    }

    @Test
    void theStillAndAnimatedFormsOfAnIdAreSeparateEmotes() throws Exception {
        var cache = stills();
        var animated = new DiscordEmoji("steamhappy", HAPPY.id(), true);
        assertFalse(cache.entry(HAPPY) == cache.entry(animated));
    }

    @Test
    void aFailedEmoteStaysTextAndIsNotAskedForAgainUntilCleared() throws Exception {
        var cache = cache((emoji, cancellation, lease) -> {
            throw new IOException("Image link unavailable");
        });
        var entry = load(cache, HAPPY);
        assertEquals(EmoteCache.State.FAILED, entry.state());
        assertNull(entry.layout(), "no size, so its lines keep the token as text");
        assertNull(entry.texture());
        clock.addAndGet(3_600 * SECOND);
        cache.request(entry);
        cache.request(cache.entry(HAPPY));
        assertEquals(1, loads.get(), "the failure is remembered for the session");

        cache.clear();
        assertTrue(entry.removed());
        cache.request(cache.entry(HAPPY));
        runGameThread();
        assertEquals(2, loads.get(), "clearing forgets failures");
    }

    @Test
    void anEmotesWidthChangesOnlyWhenItsImageArrivesOrItTurnsBackIntoText() throws Exception {
        var failing = new java.util.concurrent.atomic.AtomicBoolean();
        var cache = cache((emoji, cancellation, lease) -> {
            if (failing.get()) throw new IOException("gone");
            return still();
        });
        var happy = load(cache, HAPPY);
        assertEquals(List.of(EmoteCache.Key.of(HAPPY)), resized, "text to image");
        cache.request(happy);
        cache.drawn(happy);
        cache.maintain();
        assertEquals(1, resized.size(), "drawing, asking again and ticking change nothing");

        failing.set(true);
        load(cache, PLEADING);
        assertEquals(1, resized.size(), "an emote that never had an image stays as wide as its text");
    }

    @Test
    void aNewGuiOrChatScaleRebuildsTheTextureFromTheKeptFramesWithoutDownloadingAgain() throws Exception {
        var cache = stills();
        var happy = load(cache, HAPPY);
        assertEquals(16, images.getLast().layout().texelHeight(), "GUI 2: an 8-high emote covers 16 screen pixels");
        cache.maintain();
        assertTrue(gameThread.isEmpty(), "the same scale rebuilds nothing");

        density = 3 * 0.7; // GUI 3, chat text size 70%
        cache.maintain();
        runGameThread();
        assertEquals(17, images.getLast().layout().texelHeight(), "16.8 screen pixels, rounded");
        assertEquals(17, images.getLast().layout().texelWidth());
        assertEquals(1, loads.get(), "built from the kept frames, not downloaded again");
        assertEquals(2, uploaded.size());
        assertTrue(uploaded.getFirst().closed, "the old texture is freed");
        assertSame(uploaded.getLast(), happy.texture());
        assertEquals(EmoteCache.State.READY, happy.state());
        assertEquals(1, cache.textures());
        assertEquals(List.of(EmoteCache.Key.of(HAPPY)), resized,
                "its size in GUI pixels is the same, so no line moves");

        density = 6; // Auto GUI scale after the window grew
        cache.maintain();
        runGameThread();
        assertEquals(48, images.getLast().layout().texelHeight());
        assertEquals(1, loads.get());
    }

    @Test
    void aTokenDrawnSmallerThanItsImageGetsATextureOfItsOwnSize() throws Exception {
        var cache = stills();
        var happy = load(cache, HAPPY);
        cache.drawn(happy, HAPPY, new EmoteGlyphs.Size(7, 7, 8)); // :ii: has room for 7 pixels
        cache.maintain();
        runGameThread();
        assertEquals(14, images.getLast().layout().texelHeight());
        cache.drawn(happy, HAPPY, new EmoteGlyphs.Size(7, 7, 8));
        cache.drawn(happy, HAPPY_RENAMED, new EmoteGlyphs.Size(5, 5, 6));
        cache.maintain();
        assertTrue(gameThread.isEmpty(), "another name for the same emote does not take its texture over");
        assertEquals(2, uploaded.size());
    }

    @Test
    void anErrorInTheLoaderStillEndsTheLoad() throws Exception {
        var cache = cache((emoji, cancellation, lease) -> {
            throw new OutOfMemoryError("decoder");
        });
        assertEquals(EmoteCache.State.FAILED, load(cache, HAPPY).state());
    }

    @Test
    void anUploadThatFailsLeavesTheEmoteAsText() throws Exception {
        var cache = new EmoteCache(workers, gameThread::add, (emoji, cancellation, lease) -> still(),
                (key, image) -> {
                    throw new IllegalStateException("no texture");
                }, clock::get, () -> density, resized::add);
        var entry = load(cache, HAPPY);
        assertEquals(EmoteCache.State.FAILED, entry.state());
        assertNull(entry.layout());
        assertEquals(0, cache.textures());
    }

    @Test
    void framesAndTexturesPastTheByteLimitGoLeastRecentlyDrawnFirstButNeverOneOnScreen() throws Exception {
        textureBytes = EmoteCache.MAX_BYTES / 2 - stillBytes();
        var cache = stills();
        var happy = load(cache, HAPPY);
        clock.addAndGet(10 * SECOND);
        var pleading = load(cache, PLEADING);
        assertEquals(2, cache.textures());

        // HAPPY was drawn long ago, PLEADING only just arrived and counts as on screen.
        clock.addAndGet(SECOND);
        var hype = load(cache, HYPE);
        assertNull(happy.texture(), "the least recently drawn emote off screen is evicted");
        assertTrue(uploaded.getFirst().closed, "and its texture freed");
        assertNotNull(pleading.texture());
        assertNotNull(hype.texture());
        assertEquals(EmoteCache.MAX_BYTES, cache.bytes());

        // Everything on screen: the limit gives way rather than taking an emote off a visible line.
        cache.drawn(pleading);
        cache.drawn(hype);
        load(cache, HAPPY);
        assertEquals(3, cache.textures());
        assertTrue(cache.bytes() > EmoteCache.MAX_BYTES);
        // Once they scroll away, the next tick trims back under the limit.
        clock.addAndGet(5 * SECOND);
        cache.maintain();
        assertTrue(cache.bytes() <= EmoteCache.MAX_BYTES);
    }

    @Test
    void texturesPastTheCountLimitAreEvictedToo() throws Exception {
        var cache = stills();
        for (int i = 0; i < EmoteCache.MAX_TEXTURES + 1; i++) {
            load(cache, new DiscordEmoji("e" + i, i + 1, false));
            clock.addAndGet(3 * SECOND);
        }
        assertEquals(EmoteCache.MAX_TEXTURES, cache.textures());
        assertNull(cache.entry(new DiscordEmoji("e0", 1, false)).texture());
    }

    @Test
    void anEvictedEmoteKeepsItsSizeAndLoadsAgainWhenALineShowsIt() throws Exception {
        textureBytes = EmoteCache.MAX_BYTES - stillBytes();
        var cache = stills();
        var happy = load(cache, HAPPY);
        var layout = happy.layout();
        clock.addAndGet(10 * SECOND);
        load(cache, PLEADING);
        assertNull(happy.texture());
        assertSame(layout, happy.layout(), "its lines keep the room laid out for it");
        assertEquals(EmoteCache.State.IDLE, happy.state());

        cache.request(happy);
        assertEquals(EmoteCache.State.LOADING, happy.state());
        runGameThread();
        assertNotNull(happy.texture());
        assertEquals(3, loads.get());
        assertEquals(List.of(EmoteCache.Key.of(HAPPY), EmoteCache.Key.of(PLEADING)), resized,
                "each arrival once; the same size coming back moves no line");
    }

    @Test
    void aReloadThatFailsTurnsTheEmoteBackIntoTextAndLaysChatOutAgain() throws Exception {
        textureBytes = EmoteCache.MAX_BYTES - stillBytes();
        var failing = new java.util.concurrent.atomic.AtomicBoolean();
        var cache = cache((emoji, cancellation, lease) -> {
            if (failing.get()) throw new IOException("gone");
            return still();
        });
        var happy = load(cache, HAPPY);
        clock.addAndGet(10 * SECOND);
        load(cache, PLEADING);
        failing.set(true);
        cache.request(happy);
        runGameThread();
        assertEquals(EmoteCache.State.FAILED, happy.state());
        assertNull(happy.layout());
        assertEquals(List.of(EmoteCache.Key.of(HAPPY), EmoteCache.Key.of(PLEADING), EmoteCache.Key.of(HAPPY)), resized,
                "its arrival, the other's, then its turn back into text");
    }

    @Test
    void aFullQueueTurnsALoadAwayForAFewSeconds() throws Exception {
        workers.shutdownNow();
        // One download running and one waiting, as far as this queue goes.
        workers = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1));
        var release = new CountDownLatch(1);
        var cache = cache((emoji, cancellation, lease) -> {
            release.await();
            return still();
        });
        cache.request(cache.entry(HAPPY));
        cache.request(cache.entry(PLEADING));
        var hype = cache.entry(HYPE);
        cache.request(hype);
        assertEquals(EmoteCache.State.IDLE, hype.state(), "turned away, not failed");
        release.countDown();
        runGameThread();
        runGameThread();
        cache.request(hype);
        assertEquals(EmoteCache.State.IDLE, hype.state(), "not asked again straight away");
        clock.addAndGet(EmoteCache.BUSY_RETRY_NANOS);
        cache.request(hype);
        assertEquals(EmoteCache.State.LOADING, hype.state());
        runGameThread();
        assertNotNull(hype.texture());
    }

    @Test
    void clearingCancelsLoadsFreesTexturesAndDropsLateResults() throws Exception {
        var started = new CountDownLatch(1);
        var cache = cache((emoji, cancellation, lease) -> {
            if (emoji.equals(HYPE)) {
                started.countDown();
                while (!cancellation.isCancelled()) Thread.sleep(1);
                cancellation.check();
            }
            return still();
        });
        var happy = load(cache, HAPPY);
        var hype = cache.entry(HYPE);
        cache.request(hype);
        assertTrue(started.await(10, TimeUnit.SECONDS));
        cache.clear();
        assertTrue(uploaded.getFirst().closed);
        assertNull(happy.texture());
        assertEquals(0, cache.textures());
        assertEquals(0, cache.bytes());
        assertEquals(0, cache.size());
        workers.shutdown();
        assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
        while (!gameThread.isEmpty()) gameThread.poll().run();
        assertEquals(1, uploaded.size(), "the cancelled load never uploads");
        assertEquals(0, cache.inFlightBytes());
    }

    @Test
    void loadsReturnTheirMemoryReservation() throws Exception {
        var cache = cache((emoji, cancellation, lease) -> {
            lease.reserve(1_000_000);
            return still();
        });
        load(cache, HAPPY);
        assertEquals(0, cache.inFlightBytes());
    }

    @Test
    void entriesPastTheirLimitAreForgottenLeastRecentlyUsedFirst() {
        var cache = stills();
        for (int i = 0; i <= EmoteCache.MAX_ENTRIES; i++) cache.entry(new DiscordEmoji("e" + i, i + 1, false));
        assertEquals(EmoteCache.MAX_ENTRIES, cache.size());
        assertEquals(0, loads.get(), "looking an emote up makes no request");
    }
}
