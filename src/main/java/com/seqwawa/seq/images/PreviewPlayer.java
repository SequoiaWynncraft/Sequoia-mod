package com.seqwawa.seq.images;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * Plays one preview from its compressed frames. Every frame is uploaded once into an atlas
 * tile, so after the first loop drawing is a single textured quad with no per-frame CPU or
 * upload cost. All frames are rebuilt on a virtual thread. Render thread only;
 * close it outside rendering, because the GUI renderer samples textures at the end of a frame.
 */
final class PreviewPlayer implements AutoCloseable {
    private static final int READY_FRAMES = 3;
    private static long textureCounter;

    private record Tile(int first, FrameAtlas atlas, Identifier id, AtlasTexture texture) {}

    private final MediaFrames frames;
    private final Tile[] tileByFrame;
    private final int maxTextureSide = RenderSystem.getDevice().getMaxTextureSize();
    private int allocated;
    private long textureBytes;
    private FrameProducer producer;
    private int uploaded;
    private long startNanos;
    private long lastDrawn;

    /** Creates a player for an animation with at least its first frame published. */
    PreviewPlayer(MediaFrames frames, long now) {
        this.frames = frames;
        tileByFrame = new Tile[frames.frameCount()];
        producer = new FrameProducer(frames);
        startNanos = now;
        lastDrawn = now;
    }

    /** Request at most one new tile per draw, after filling the previous one. */
    FrameAtlas nextTile() throws IOException {
        return uploaded < allocated ? null : FrameAtlas.nextTile(frames, allocated, maxTextureSide);
    }

    void addTile(FrameAtlas atlas) {
        var id = Identifier.fromNamespaceAndPath("seq", "image_preview_" + textureCounter++);
        var texture = new AtlasTexture(atlas, frames.frameCount() == 1);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        var tile = new Tile(allocated, atlas, id, texture);
        Arrays.fill(tileByFrame, allocated, allocated + atlas.columns(), tile);
        allocated += atlas.columns();
        textureBytes += atlas.bytes();
    }

    long textureBytes() {
        return textureBytes;
    }

    long lastDrawn() {
        return lastDrawn;
    }

    /**
     * Draws the frame due at {@code now}. While the first loop is still being decoded or uploaded, playback
     * holds on the newest uploaded frame rather than skipping ahead.
     */
    void draw(GuiGraphics graphics, int x, int y, int width, int height, long now) throws IOException {
        lastDrawn = now;
        if (uploaded == 0) startNanos = now;
        drain();
        if (uploaded == 0) return;
        int frame = frames.frameAt((now - startNanos) / 1_000_000);
        if (frame >= uploaded) {
            frame = uploaded - 1;
            startNanos = now - frames.startMs(frame) * 1_000_000;
        }
        var tile = tileByFrame[frame];
        var atlas = tile.atlas();
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                tile.id(),
                x,
                y,
                atlas.x(frame - tile.first()),
                atlas.y(frame - tile.first()),
                width,
                height,
                atlas.frameWidth(),
                atlas.frameHeight(),
                atlas.width(),
                atlas.height());
    }

    private void drain() throws IOException {
        if (producer == null) return;
        FrameProducer.Ready ready;
        for (int i = 0; i < READY_FRAMES && uploaded < allocated && (ready = producer.ready.poll()) != null; i++) {
            upload(ready.frame(), ready.pixels());
            uploaded = ready.frame() + 1;
            producer.free.offer(ready.pixels());
        }
        if (producer.failure != null) throw producer.failure;
        if (uploaded == frames.frameCount()) producer = null;
    }

    private void upload(int frame, ByteBuffer pixels) {
        var tile = tileByFrame[frame];
        var atlas = tile.atlas();
        RenderSystem.getDevice()
                .createCommandEncoder()
                .writeToTexture(
                        tile.texture().getTexture(),
                        pixels,
                        NativeImage.Format.RGBA,
                        0,
                        0,
                        atlas.x(frame - tile.first()),
                        atlas.y(frame - tile.first()),
                        atlas.frameWidth(),
                        atlas.frameHeight());
    }

    @Override
    public void close() {
        if (producer != null) {
            producer.thread.interrupt();
            producer = null;
        }
        for (int first = 0; first < allocated; first += tileByFrame[first].atlas().columns())
            Minecraft.getInstance().getTextureManager().release(tileByFrame[first].id());
    }

    /** Rebuilds frames in order into a few direct buffers that the render thread uploads. */
    private static final class FrameProducer implements Runnable {
        record Ready(int frame, ByteBuffer pixels) {}

        final ArrayBlockingQueue<Ready> ready = new ArrayBlockingQueue<>(READY_FRAMES);
        final ArrayBlockingQueue<ByteBuffer> free = new ArrayBlockingQueue<>(READY_FRAMES);
        final Thread thread;
        private final MediaFrames frames;
        volatile IOException failure;

        FrameProducer(MediaFrames frames) {
            this.frames = frames;
            thread = Thread.ofVirtual().name("Sequoia preview frames").start(this);
        }

        @Override
        public void run() {
            try (var reader = frames.reader()) {
                for (int i = 0; i < Math.min(READY_FRAMES, frames.frameCount()); i++)
                    free.add(ByteBuffer.allocateDirect(frames.frameBytes()));
                for (int frame = 0; frame < frames.frameCount(); frame++) {
                    // A failed stream is replaced by the cache; there is nothing more to show.
                    if (!frames.awaitFrame(frame)) return;
                    byte[] pixels = reader.next();
                    ByteBuffer target = free.take();
                    target.clear().put(pixels).flip();
                    ready.put(new Ready(frame, target));
                }
            } catch (InterruptedException closed) {
                // The player was released.
            } catch (IOException corrupt) {
                failure = corrupt;
            }
        }
    }

    /** RGBA texture written frame by frame; unlike DynamicTexture it keeps no CPU copy. */
    private static final class AtlasTexture extends AbstractTexture {
        AtlasTexture(FrameAtlas atlas, boolean stillImage) {
            var device = RenderSystem.getDevice();
            texture = device.createTexture(
                    () -> "Sequoia image preview",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    TextureFormat.RGBA8,
                    atlas.width(),
                    atlas.height(),
                    1,
                    1);
            // Single-frame textures have no neighboring frames for linear sampling to bleed into.
            sampler = RenderSystem.getSamplerCache().getClampToEdge(stillImage ? FilterMode.LINEAR : FilterMode.NEAREST);
            textureView = device.createTextureView(texture);
        }
    }
}
