package com.seqwawa.seq.images;

import com.dylibso.chicory.runtime.ByteArrayMemory;
import com.dylibso.chicory.runtime.HostFunction;
import com.dylibso.chicory.runtime.ImportValues;
import com.dylibso.chicory.runtime.Instance;
import com.dylibso.chicory.runtime.Memory;
import com.dylibso.chicory.runtime.TrapException;
import com.dylibso.chicory.runtime.WasmFunctionHandle;
import com.dylibso.chicory.wasm.types.FunctionImport;
import com.dylibso.chicory.wasm.types.MemoryLimits;
import com.seqwawa.seq.images.wasm.Decoder;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** One fresh FFmpeg instance per load. Only the build-time compiled code and metadata are shared. */
final class IsolatedDecoder {
    static final int MAX_PAGES = 3072; // 192 MiB, allocated in 64 KiB pages as needed.
    private static final Semaphore SLOT = new Semaphore(1, true);
    private static final ScheduledThreadPoolExecutor WATCHDOG = new ScheduledThreadPoolExecutor(
            1, Thread.ofPlatform().daemon().name("Sequoia preview deadline").factory());
    private static final byte[] WARM_UP_PNG = Base64.getDecoder()
            .decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z/AfAAQAAf8iCjrwAAAAAElFTkSuQmCC");

    static {
        WATCHDOG.setRemoveOnCancelPolicy(true);
    }

    private IsolatedDecoder() {}

    static void prepare() throws IOException {
        decode(WARM_UP_PNG);
    }

    static MediaFrames decode(byte[] media) throws IOException {
        try (var lease = new ByteBudget(PreviewCache.IN_FLIGHT_BYTES).open()) {
            return decode(media, new MediaCancellation(), lease, frames -> {});
        }
    }

    static MediaFrames decode(
            byte[] media, MediaCancellation cancellation, ByteBudget.Lease lease, Consumer<MediaFrames> firstFrame)
            throws IOException {
        cancellation.check();
        MediaFormat.identify(media);
        // Both downloads may proceed, but only one guest may grow its linear memory at a time.
        try {
            while (!SLOT.tryAcquire(50, TimeUnit.MILLISECONDS)) cancellation.check();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Image preview cancelled");
        }
        try {
            cancellation.check();
            return run(cancellation, 15_000, () -> {
                try (var output = new DecodedFrames(lease, firstFrame)) {
                    Instance guest = instance(output);
                    guest.export("_initialize").apply();
                    int ptr = (int) guest.export("allocate_input").apply(media.length)[0];
                    checkRange(guest.memory(), ptr, media.length);
                    guest.memory().write(ptr, media);
                    int count = (int) guest.export("decode_media").apply(ptr, media.length)[0];
                    return output.finish(count);
                }
            });
        } finally {
            SLOT.release();
        }
    }

    /**
     * Run on the calling download worker. Chicory checks interruption on compiled back edges and
     * calls. FutureTask targets just this invocation, even if a late cancellation races worker reuse.
     * run() returns only after guest code has unwound, so no timed-out task can retain the slot.
     */
    static <T> T run(MediaCancellation cancellation, long millis, Callable<T> operation) throws IOException {
        var task = new FutureTask<>(operation);
        try (var registration = cancellation.attach(() -> task.cancel(true))) {
            var deadline = WATCHDOG.schedule(() -> task.cancel(true), millis, TimeUnit.MILLISECONDS);
            try {
                task.run();
                return task.get();
            } catch (CancellationException stopped) {
                Thread.interrupted();
                cancellation.check();
                throw new IOException("Image decoding exceeded the safety time limit");
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Image preview cancelled");
            } catch (ExecutionException failed) {
                cancellation.check();
                Throwable cause = failed.getCause();
                if (cause instanceof UncheckedIOException io) cause = io.getCause();
                if (cause instanceof ByteBudget.Exhausted busy) throw busy;
                throw new IOException("Image could not be decoded within safety limits", cause);
            } finally {
                deadline.cancel(false);
            }
        }
    }

    static void checkRange(Memory memory, int ptr, int length) throws IOException {
        if (ptr <= 0 || length <= 0 || ptr > Memory.bytes(memory.pages()) - length)
            throw new IOException("Invalid preview memory range");
    }

    /** Leave the game 32 MiB of headroom even on a small heap. Never force a GC to start a preview. */
    static long spareHeap() {
        var heap = Runtime.getRuntime();
        return heap.maxMemory() - heap.totalMemory() + heap.freeMemory() - (32L << 20);
    }

    /** The guest starts at 4 MiB. Let it grow into at most half the spare heap, leaving room for frames. */
    static MemoryLimits boundedMemory(MemoryLimits declared, long spareBytes) throws ByteBudget.Exhausted {
        if (declared.shared() || declared.maximumPages() > MAX_PAGES)
            throw new IllegalStateException("Invalid decoder memory");
        long pages = Math.min(declared.maximumPages(), spareBytes / (2L * Memory.PAGE_SIZE));
        if (pages < declared.initialPages()) throw new ByteBudget.Exhausted();
        return new MemoryLimits(declared.initialPages(), (int) pages);
    }

    static Instance instance(DecodedFrames output) throws IOException {
        var module = Decoder.load();
        var imports = ImportValues.builder();
        for (var entry : module.importSection().stream().toList()) {
            if (!(entry instanceof FunctionImport function)) throw new IllegalStateException("Unexpected import");
            WasmFunctionHandle handle = switch (function.module()) {
                case "preview" -> {
                    if (!function.name().equals("frame")) throw new IllegalStateException("Unknown preview import");
                    yield (instance, args) -> {
                        try {
                            output.frame(instance.memory(), (int) args[0], (int) args[1], (int) args[2],
                                    (int) args[3], (int) args[4], (int) args[5]);
                            return null;
                        } catch (IOException rejected) {
                            throw new UncheckedIOException(rejected);
                        }
                    };
                }
                case "wasi_snapshot_preview1" -> stub(function.name());
                default -> throw new IllegalStateException("Unknown decoder import");
            };
            imports.addFunction(new HostFunction(function.module(), function.name(),
                    module.typeSection().getType(function.typeIndex()), handle));
        }
        if (module.memorySection().orElseThrow().memoryCount() != 1
                || module.tableSection().tableCount() != 1
                || module.tableSection().getTable(0).limits().max() > 65536)
            throw new IllegalStateException("Unexpected decoder limits");
        var declared = module.memorySection().orElseThrow().getMemory(0).limits();
        return Instance.builder(module)
                .withMachineFactory(Decoder::create)
                .withMemoryLimits(boundedMemory(declared, spareHeap()))
                .withMemoryFactory(ByteArrayMemory::new)
                .withImportValues(imports.build())
                .build();
    }

    /** No WASI runtime. The guest sees an empty environment and no descriptors, paths or clock. */
    static WasmFunctionHandle stub(String name) {
        return switch (name) {
            case "proc_exit" -> (instance, args) -> { throw new TrapException("Decoder exited"); };
            case "environ_sizes_get" -> (instance, args) -> {
                // Both writes use Chicory's bounds-checked memory access.
                instance.memory().writeI32((int) args[0], 0);
                instance.memory().writeI32((int) args[1], 0);
                return new long[] {0};
            };
            case "environ_get" -> (instance, args) -> new long[] {0};
            case "fd_close", "fd_seek", "fd_read", "fd_write", "fd_readdir", "fd_fdstat_get",
                    "fd_fdstat_set_flags", "fd_prestat_get", "fd_prestat_dir_name" ->
                    (instance, args) -> new long[] {8}; // EBADF
            case "path_filestat_get", "path_open", "clock_time_get", "poll_oneoff" ->
                    (instance, args) -> new long[] {76}; // ENOTCAPABLE
            default -> throw new IllegalStateException("Unknown WASI import");
        };
    }
}
