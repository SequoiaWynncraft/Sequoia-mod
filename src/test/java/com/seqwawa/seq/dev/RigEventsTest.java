package com.seqwawa.seq.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class RigEventsTest {

    @Test
    void stampsFixtureTimesRelativeToNow() {
        Instant now = Instant.parse("2026-12-20T12:00:00Z");

        assertEquals("{\"startsAt\": \"2026-12-18T09:00:00Z\", \"endsAt\": \"2026-12-21T11:12:00Z\"}",
                RigEvents.stamp("{\"startsAt\": \"@now-P2DT3H@\", \"endsAt\": \"@now+PT23H12M@\"}", now));
    }
}
