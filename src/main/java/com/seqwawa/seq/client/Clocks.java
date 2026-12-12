package com.seqwawa.seq.client;

public final class Clocks {

    private static final long ORIGIN_NANOS = System.nanoTime();

    private Clocks() {}

    public static long monotonicMillis() {
        return (System.nanoTime() - ORIGIN_NANOS) / 1_000_000L;
    }
}
