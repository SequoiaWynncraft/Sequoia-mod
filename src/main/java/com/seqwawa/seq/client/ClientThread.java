package com.seqwawa.seq.client;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

public final class ClientThread {

    private static final TickQueue QUEUE = new TickQueue(Clocks::monotonicMillis);
    private static final Set<String> reported = ConcurrentHashMap.newKeySet();
    private static volatile Thread gameThread;
    private static volatile boolean checking;

    private ClientThread() {}

    public static void install() {
        checking = FabricLoader.getInstance().isDevelopmentEnvironment() || Boolean.getBoolean("seq.threadChecks");
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            gameThread = Thread.currentThread();
            QUEUE.runDue();
        });
    }

    public static Executor executor() {
        return QUEUE;
    }

    public static TickQueue queue() {
        return QUEUE;
    }

    /** Runs {@code task} on the game thread at the start of the next tick, even when called from it. */
    public static void execute(Runnable task) {
        QUEUE.execute(task);
    }

    public static TickQueue.Timer after(Duration delay, Runnable task) {
        return QUEUE.after(delay.toMillis(), task);
    }

    /** Whether this is the game thread. True before the first tick, when it isn't known yet. */
    public static boolean isCurrent() {
        Thread thread = gameThread;
        return thread == null || thread == Thread.currentThread();
    }

    public static void check(String what) {
        if (checking && !isCurrent() && reported.add(what)) {
            SeqClient.LOGGER.warn(
                    "[ClientThread] {} ran on {}, not the game thread",
                    what,
                    Thread.currentThread().getName(),
                    new IllegalStateException("off the game thread"));
        }
    }
}
