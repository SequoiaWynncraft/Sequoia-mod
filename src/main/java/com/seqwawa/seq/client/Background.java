package com.seqwawa.seq.client;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Background {

    private static final ExecutorService DISK = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "seq-disk");
        thread.setDaemon(true);
        return thread;
    });

    private Background() {}

    public static Executor disk() {
        return DISK;
    }
}
