package com.seqwawa.seq.utils.rendering;

import com.seqwawa.seq.dev.RigScript;
import com.seqwawa.seq.network.BuildConfig;
import com.seqwawa.seq.ui.SequoiaScreen;
import com.seqwawa.seq.ui.UiMotion;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class UiRenderer {
    private static final UiRenderQueue<Consumer<UiCanvas>> QUEUE = new UiRenderQueue<>();
    public static final String FONT = "mc";
    public static final String PIXEL = FONT;
    public static final String BOLD = "mc-bold";
    public static final String FALLBACK = "Inter-Regular";

    private static volatile UiRenderBackend backend;

    private UiRenderer() {
    }

    public static synchronized boolean initialize(UiRenderBackend newBackend) {
        Objects.requireNonNull(newBackend, "newBackend");
        if (backend != null) {
            return backend.isAvailable();
        }
        backend = newBackend;
        boolean initialized = false;
        try {
            initialized = backend.initialize();
            return initialized;
        } finally {
            if (!initialized) {
                try {
                    backend.close();
                } finally {
                    backend = null;
                }
            }
        }
    }

    public static void renderScreen(Object owner, Consumer<UiCanvas> command) {
        if (isAvailable()) {
            QUEUE.submitScreen(owner, owner instanceof SequoiaScreen ? opening(command) : command);
        }
    }

    private static Consumer<UiCanvas> opening(Consumer<UiCanvas> command) {
        return canvas -> {
            canvas.save();
            UiMotion.enter(canvas, "window", 8, 180);
            command.accept(canvas);
            canvas.restore();
        };
    }

    public static void renderHud(Consumer<UiCanvas> command) {
        if (isAvailable()) {
            QUEUE.submitHud(command);
        }
    }

    public static void renderResource(Consumer<UiCanvas> command) {
        if (isAvailable()) {
            QUEUE.submitResource(command);
        }
    }

    public static void flush(Object currentOwner, UiRenderMetrics metrics) {
        UiRenderBackend currentBackend = backend;
        if (currentBackend == null || !currentBackend.isAvailable()) {
            QUEUE.clear();
            return;
        }
        if (BuildConfig.LOCAL_BACKEND) RigScript.beginFlush();
        List<Consumer<UiCanvas>> commands = QUEUE.drain(currentOwner);
        if (!commands.isEmpty()) {
            currentBackend.renderFrame(metrics, commands);
            if (BuildConfig.LOCAL_BACKEND) RigScript.endFlush();
        }
    }

    public static boolean registerFont(String name, ByteBuffer data) {
        UiRenderBackend currentBackend = backend;
        return currentBackend != null && currentBackend.isAvailable() && currentBackend.registerFont(name, data);
    }

    public static UiTextMetrics measureText(String text, String font, float size) {
        UiRenderBackend currentBackend = backend;
        if (currentBackend == null || !currentBackend.isAvailable()) {
            return new UiTextMetrics(0, 0, 0, 0);
        }
        return currentBackend.measureText(text, font, size);
    }

    public static UiImage createImage(ByteBuffer data, boolean nearestNeighbor) {
        UiRenderBackend currentBackend = backend;
        if (currentBackend == null || !currentBackend.isAvailable()) {
            return null;
        }
        return currentBackend.createImage(data, nearestNeighbor);
    }

    public static UiImage createImage(int width, int height, ByteBuffer rgba, boolean nearestNeighbor) {
        UiRenderBackend currentBackend = backend;
        if (currentBackend == null || !currentBackend.isAvailable()) {
            return null;
        }
        return currentBackend.createImage(width, height, rgba, nearestNeighbor);
    }

    public static void deleteImage(UiImage image) {
        UiRenderBackend currentBackend = backend;
        if (currentBackend != null && currentBackend.isAvailable() && image != null) {
            currentBackend.deleteImage(image);
        }
    }

    public static synchronized void shutdown() {
        QUEUE.clear();
        if (backend != null) {
            try {
                backend.close();
            } finally {
                backend = null;
            }
        }
    }

    public static boolean isAvailable() {
        UiRenderBackend currentBackend = backend;
        return currentBackend != null && currentBackend.isAvailable();
    }
}
