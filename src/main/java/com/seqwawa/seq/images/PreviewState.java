package com.seqwawa.seq.images;

import java.util.concurrent.TimeUnit;

sealed interface PreviewState {
    String BLOCKED = "Image blocked, unavailable or outside safety limits";
    String BUSY = "Too many images loading; clear previews and try again";

    record Loading() implements PreviewState {}

    record Waiting(long untilNanos) implements PreviewState {
        static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(30);
    }

    record Ready(MediaFrames frames) implements PreviewState {}

    record Failed(String message) implements PreviewState {}

    static PreviewState failedWith(Throwable failure, long now) {
        return switch (failure) {
            case MediaDownload.PendingMedia pending -> new Waiting(now + Waiting.WAIT_NANOS);
            case MediaDownload.UnresolvedKlipyPage page -> new Failed(page.getMessage());
            case ByteBudget.Exhausted busy -> new Failed(BUSY);
            default -> new Failed(BLOCKED);
        };
    }

    static String status(PreviewState state, long now) {
        return switch (state) {
            case Loading loading -> "Loading image...";
            case Waiting waiting ->
                now - waiting.untilNanos() < 0
                        ? "Waiting for Discord media..."
                        : "Image link unavailable; resend it in Discord";
            case Ready ready -> "Image ready";
            case Failed failed -> failed.message();
        };
    }
}
