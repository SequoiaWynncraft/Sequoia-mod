package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PendingReportsTest {
    @TempDir Path directory;
    private final UUID account = UUID.randomUUID();
    private final Clock clock = Clock.systemUTC();

    private PendingReports.Report add(PendingReports queue) {
        return queue.add(account, OutboundMessageType.GUILD_BANK_EVENT, new JsonObject(), clock.millis());
    }

    @Test
    void recoversCommittedChangesAndTrimsInterruptedTailBeforeFurtherAppends() throws IOException {
        var file = directory.resolve("reports.json");
        var queue = new PendingReports(file, clock);
        var first = add(queue);
        var second = add(queue);
        queue.remove(first.id());
        Files.writeString(file, "{\"account\":\"", StandardOpenOption.APPEND);
        var afterCrash = new PendingReports(file, clock);
        assertFalse(afterCrash.contains(first.id()));
        assertTrue(afterCrash.contains(second.id()));
        var third = add(afterCrash);
        var reloaded = new PendingReports(file, clock);
        assertEquals(second, reloaded.next(account, r -> true));
        assertTrue(reloaded.contains(third.id()));
    }

    @Test
    void compactsLongRunningQueueAndRestoresPriorityByAccount() throws IOException {
        var file = directory.resolve("reports.json");
        var queue = new PendingReports(file, clock);
        var retained = add(queue);
        for (int i = 0; i < 128; i++) queue.remove(add(queue).id());
        assertTrue(Files.readString(file).contains("\n"));
        var raid = queue.add(account, OutboundMessageType.GUILD_RAID_ANNOUNCEMENT,
                new JsonObject(), clock.millis());
        assertFalse(Files.readString(file).contains("\n"));
        var other = UUID.randomUUID();
        var separate = queue.add(other, OutboundMessageType.GUILD_BANK_EVENT, new JsonObject(), clock.millis());
        var reloaded = new PendingReports(file, clock);
        assertEquals(separate, reloaded.next(other, r -> true));
        assertEquals(raid, reloaded.next(account, r -> true));
        reloaded.remove(raid.id());
        assertEquals(retained, reloaded.next(account, r -> true));
    }

    @Test
    void missingAppendTargetIsReplacedFromMemory() throws IOException {
        var file = directory.resolve("reports.json");
        var queue = new PendingReports(file, clock);
        var first = add(queue);
        Files.delete(file);
        var second = add(queue);
        var reloaded = new PendingReports(file, clock);
        assertTrue(reloaded.contains(first.id()));
        assertTrue(reloaded.contains(second.id()));
    }
}
