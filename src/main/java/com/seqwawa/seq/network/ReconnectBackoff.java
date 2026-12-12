package com.seqwawa.seq.network;

final class ReconnectBackoff {

    static final int MAX_ATTEMPTS = 5;
    private static final long BASE_MS = 1_000;
    private static final long CAP_MS = 60_000;

    private ReconnectBackoff() {}

    static boolean exhausted(int attemptsMade) {
        return attemptsMade >= MAX_ATTEMPTS;
    }

    static long delayMs(int attemptsMade) {
        int doublings = Math.max(0, Math.min(attemptsMade, 6));
        return Math.min(BASE_MS << doublings, CAP_MS);
    }
}
