package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dylibso.chicory.compiler.MachineFactoryCompiler;
import com.dylibso.chicory.runtime.Instance;
import com.dylibso.chicory.runtime.TrapException;
import com.dylibso.chicory.wasm.Parser;
import com.dylibso.chicory.wasm.types.MemoryLimits;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HexFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class IsolatedDecoderTest {
    @Test
    void smallHeapsCanStillDecodeWithoutGrantingTheFullGuestBudget() throws Exception {
        var declared = new MemoryLimits(64, 3072);
        var small = IsolatedDecoder.boundedMemory(declared, 64L << 20);
        assertEquals(64, small.initialPages());
        assertEquals(512, small.maximumPages());
        assertEquals(3072, IsolatedDecoder.boundedMemory(declared, 1L << 30).maximumPages());
        assertThrows(ByteBudget.Exhausted.class, () -> IsolatedDecoder.boundedMemory(declared, 7L << 20));
        assertThrows(IllegalStateException.class,
                () -> IsolatedDecoder.boundedMemory(new MemoryLimits(64, 3073), 1L << 30));
    }

    @Test
    void guestHasOnlyBoundedPrivateMemoryAndInertWasi() throws Exception {
        try (var lease = new ByteBudget(1024).open();
                var output = new DecodedFrames(lease, frames -> {})) {
            var guest = IsolatedDecoder.instance(output);
            var memory = guest.memory();
            assertFalse(memory.shared());
            assertTrue(memory.maximumPages() <= 3072);
            assertEquals(-1, memory.grow(3072));
            assertEquals(76, IsolatedDecoder.stub("path_open").apply(guest)[0]);
            assertEquals(8, IsolatedDecoder.stub("fd_read").apply(guest)[0]);
            assertThrows(TrapException.class, () -> IsolatedDecoder.stub("proc_exit").apply(guest, 0));
            assertThrows(IllegalStateException.class, () -> IsolatedDecoder.stub("sock_open"));
            memory.writeI32(8, -1);
            memory.writeI32(12, -1);
            IsolatedDecoder.stub("environ_sizes_get").apply(guest, 8, 12);
            assertEquals(0, memory.readLong(8));
            assertThrows(RuntimeException.class, () -> IsolatedDecoder.stub("environ_sizes_get").apply(guest, -1, 0));
            memory.writeI32(8, -1);
            assertEquals(0, IsolatedDecoder.instance(output).memory().readInt(8));
        }
    }

    @Test
    void deadlineAndCancellationBothUnwindCompiledInfiniteLoops() throws Exception {
        // (module (func (export "run") (loop br 0))) compiled with the same backend as the guest.
        byte[] wasm = HexFormat.of().parseHex("0061736d01000000010401600000030201000707010372756e00000a0901070003400c000b0b");
        var loop = Instance.builder(Parser.parse(wasm))
                .withMachineFactory(MachineFactoryCompiler::compile)
                .build().export("run");
        for (boolean cancel : new boolean[] {false, true}) {
            var cancellation = new MediaCancellation();
            var entered = new CountDownLatch(1);
            var work = new FutureTask<>(() -> assertThrows(IOException.class,
                    () -> IsolatedDecoder.run(cancellation, cancel ? 15_000 : 100, () -> {
                        entered.countDown();
                        return loop.apply();
                    })));
            var worker = Thread.ofPlatform().daemon().start(work);
            try {
                assertTrue(entered.await(2, TimeUnit.SECONDS));
                if (cancel) cancellation.cancel();
                var failure = work.get(2, TimeUnit.SECONDS);
                assertEquals(cancel, failure instanceof InterruptedIOException);
                worker.join(1000);
                assertFalse(worker.isAlive());
            } finally {
                worker.interrupt();
            }
        }
    }

    @Test
    void cancellationAtFirstFrameStopsTheGuestAndReturnsItsBudget() throws Exception {
        var budget = new ByteBudget(PreviewCache.IN_FLIGHT_BYTES);
        var cancellation = new MediaCancellation();
        try (var input = getClass().getResourceAsStream("/webp-animated.webp"); var lease = budget.open()) {
            var media = input.readAllBytes();
            assertThrows(InterruptedIOException.class, () -> IsolatedDecoder.decode(media, cancellation, lease, first -> {
                assertEquals(1, first.available());
                assertFalse(first.complete());
                cancellation.cancel();
            }));
            assertTrue(cancellation.isCancelled());
            assertEquals(3, IsolatedDecoder.decode(media).frameCount());
        }
        assertEquals(0, budget.used());
    }
}
