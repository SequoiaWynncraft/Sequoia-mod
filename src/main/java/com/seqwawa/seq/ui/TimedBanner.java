package com.seqwawa.seq.ui;

import java.util.function.LongSupplier;

final class TimedBanner {
    private final LongSupplier clock;
    private volatile Shown shown;

    private record Shown(String message, long hideAtMs) {}

    TimedBanner(LongSupplier clock) {
        this.clock = clock;
    }

    void show(String message, long durationMs) {
        if (message == null || message.isBlank()) return;
        shown = new Shown(message, clock.getAsLong() + durationMs);
    }

    String message() {
        Shown current = shown;
        return current != null && clock.getAsLong() < current.hideAtMs() ? current.message() : null;
    }
}
