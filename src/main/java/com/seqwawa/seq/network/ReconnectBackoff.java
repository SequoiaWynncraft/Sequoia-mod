package com.seqwawa.seq.network;

import java.util.concurrent.ThreadLocalRandom;

final class ReconnectBackoff {

    private ReconnectBackoff() {}

    static long delayMs(int attemptsMade) {
        long ceiling = Math.min(1_000L << Math.min(attemptsMade, 5), 30_000);
        return ThreadLocalRandom.current().nextLong(ceiling * 3 / 4, ceiling + 1);
    }
}
