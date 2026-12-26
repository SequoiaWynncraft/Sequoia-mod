package com.seqwawa.seq.update;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateRecordTest {
    @TempDir
    Path folder;

    @Test
    void theInstallersResultIsKeptWhileTheGameIsReadingTheRecord() throws Exception {
        Path file = folder.resolve(UpdateRecord.FILE);
        var record = new UpdateRecord.Data("v1.12.0", "1.11.1", "sequoia-1.12.0.jar", "00", 1,
                UpdateRecord.Method.WINDOWS_HELPER, UpdateRecord.Phase.APPLYING, null, 0, null, null, null, Instant.now());
        UpdateRecord.write(file, record);
        var reading = new AtomicBoolean(true);
        Thread game = Thread.ofPlatform().start(() -> {
            while (reading.get()) {
                try (InputStream in = Files.newInputStream(file)) {
                    in.readAllBytes();
                } catch (IOException replacedMeanwhile) {
                    Thread.onSpinWait();
                }
                Thread.yield();
            }
        });
        try {
            for (int i = 0; i < 100; i++) UpdateRecord.write(file, record.with(UpdateRecord.Phase.INSTALLED, "result " + i));
        } finally {
            reading.set(false);
            game.join();
        }
        assertEquals("result 99", UpdateRecord.read(file).detail());
    }
}
