package com.seqwawa.seq.images;

import java.util.concurrent.TimeUnit;

sealed interface PreviewState {
    String BLOCKED = "This image couldn't be loaded";
    String BUSY = "Too many images loading; hover again in a moment";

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

    static String problem(PreviewState state, long now) {
        return switch (state) {
            case Waiting waiting ->
                now - waiting.untilNanos() < 0
                        ? null
                        : "Image link unavailable; resend it in Discord";
            case Failed failed -> failed.message();
            case Loading loading -> null;
            case Ready ready -> null;
        };
    }
}
