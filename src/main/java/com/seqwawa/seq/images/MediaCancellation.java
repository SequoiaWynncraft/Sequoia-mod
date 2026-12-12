package com.seqwawa.seq.images;

import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;

final class MediaCancellation {
    @FunctionalInterface
    interface Registration extends AutoCloseable {
        @Override
        void close();
    }

    private volatile boolean cancelled;
    private final List<Runnable> aborts = new ArrayList<>();

    boolean isCancelled() {
        return cancelled;
    }

    void check() throws InterruptedIOException {
        if (cancelled || Thread.currentThread().isInterrupted())
            throw new InterruptedIOException("Image preview cancelled");
    }

    Registration attach(Runnable action) throws InterruptedIOException {
        synchronized (this) {
            if (!cancelled && !Thread.currentThread().isInterrupted()) {
                aborts.add(action);
                return () -> {
                    synchronized (this) {
                        aborts.remove(action);
                    }
                };
            }
        }
        action.run();
        throw new InterruptedIOException("Image preview cancelled");
    }

    void cancel() {
        List<Runnable> actions;
        synchronized (this) {
            cancelled = true;
            actions = List.copyOf(aborts);
            aborts.clear();
        }
        actions.forEach(Runnable::run);
    }
}
