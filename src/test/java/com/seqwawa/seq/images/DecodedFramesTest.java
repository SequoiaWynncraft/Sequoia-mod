package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dylibso.chicory.runtime.ByteArrayMemory;
import com.dylibso.chicory.runtime.Memory;
import com.dylibso.chicory.wasm.types.MemoryLimits;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class DecodedFramesTest {
    private final ByteBudget budget = new ByteBudget(PreviewCache.IN_FLIGHT_BYTES);
    private final Memory memory = new ByteArrayMemory(new MemoryLimits(2, 2));

    @Test
    void acceptsFramesCrossingPagesAndKeepsEveryArgbBit() throws Exception {
        int ptr = Memory.PAGE_SIZE - 3;
        memory.write(ptr, new byte[] {0, 0x12, 0x34, 0x56, (byte) 0x80, (byte) 0xab, (byte) 0xcd, (byte) 0xef});
        try (var lease = budget.open(); var output = new DecodedFrames(lease, frames -> {})) {
            output.frame(memory, ptr, 8, 2, 1, 55, 1);
            var frames = ImageDecoder.expand(output.finish(1));
            assertEquals(55, frames.frames().getFirst().durationMs());
            assertArrayEquals(new int[] {0x00123456, 0x80abcdef}, frames.frames().getFirst().argb());
        }
        assertEquals(0, budget.used());
    }

    @Test
    void checksEveryRangeDimensionAndDurationBeforeAllocation() {
        try (var lease = budget.open(); var output = new DecodedFrames(lease, frames -> {})) {
            for (int ptr : new int[] {0, -1, Integer.MAX_VALUE, Memory.PAGE_SIZE * 2 - 3})
                assertThrows(IOException.class, () -> output.frame(memory, ptr, 4, 1, 1, 20, 1));
            for (int length : new int[] {-1, 0, 3, 5, Integer.MAX_VALUE})
                assertThrows(IOException.class, () -> output.frame(memory, 1, length, 1, 1, 20, 1));
            for (int[] values : new int[][] {
                {Integer.MAX_VALUE, Integer.MAX_VALUE, 20, 1}, {2049, 1, 20, 1}, {1, 2049, 20, 1},
                {513, 1, 20, 0}, {1, 513, 20, 0}, {1, 1, 0, 1}, {1, 1, 655351, 1}, {1, 1, 20, 2}
            }) assertThrows(IOException.class, () -> output.frame(memory, 1, 4 * values[0] * values[1],
                    values[0], values[1], values[2], values[3]));
            assertThrows(IOException.class, () -> DecodedFrames.validate(256, 256, 400));
            assertEquals(0, budget.used());
        }
    }

    @Test
    void rejectsTruncatedInconsistentAndTrailingFrames() throws Exception {
        try (var lease = budget.open(); var output = new DecodedFrames(lease, frames -> {})) {
            assertThrows(IOException.class, () -> output.finish(0));
            output.frame(memory, 1, 8, 2, 1, 20, 0);
            assertThrows(IOException.class, () -> output.finish(1));
            assertThrows(IOException.class, () -> output.frame(memory, 1, 8, 1, 2, 20, 1));
            output.frame(memory, 1, 8, 2, 1, 20, 1);
            assertThrows(IOException.class, () -> output.frame(memory, 1, 8, 2, 1, 20, 1));
            assertThrows(IOException.class, () -> output.finish(3));
        }
        assertEquals(0, budget.used());
    }

    @Test
    void highResolutionStillFitsTheExistingBudgets() throws Exception {
        try (var lease = budget.open(); var output = new DecodedFrames(lease, frames -> {})) {
            var large = new ByteArrayMemory(new MemoryLimits(257, 257));
            output.frame(large, 1, 16 * 1024 * 1024, 2048, 2048, 20, 1);
            var media = output.finish(1);
            assertEquals(media.bytes(), budget.used());
            try (var reader = media.reader()) {
                assertEquals(16 * 1024 * 1024, reader.next().length);
            }
            assertEquals(16L * 1024 * 1024, FrameAtlas.of(2048, 2048, 1, 4096).bytes());
        }
        assertEquals(0, budget.used());
    }
}
