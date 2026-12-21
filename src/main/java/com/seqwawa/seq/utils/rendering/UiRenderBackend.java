package com.seqwawa.seq.utils.rendering;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Consumer;

public interface UiRenderBackend extends AutoCloseable {
    boolean initialize();

    boolean isAvailable();

    void renderFrame(UiRenderMetrics metrics, List<Consumer<UiCanvas>> commands);

    boolean registerFont(String name, ByteBuffer data);

    UiTextMetrics measureText(String text, String font, float size);

    UiImage createImage(ByteBuffer data, boolean nearestNeighbor);

    UiImage createImage(int width, int height, ByteBuffer rgba, boolean nearestNeighbor);

    void updateImage(UiImage image, ByteBuffer rgba);

    void deleteImage(UiImage image);

    @Override
    void close();
}
