package com.seqwawa.seq.radiance;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class EntityDebugTrackerTest {
    @Test
    void discoveryRemembersThePreviousTickAcrossModelChanges() {
        var discovery = new EntityDebugTracker.Discovery();
        UUID existing = UUID.randomUUID();
        assertTrue(discovery.shouldInspect(existing, false));
        discovery.beginTick();
        assertFalse(discovery.shouldInspect(existing, false));
        discovery.beginTick();
        discovery.beginTick();
        assertTrue(discovery.shouldInspect(existing, false));
        discovery.clear();
        assertTrue(discovery.shouldInspect(existing, true));
        discovery.beginTick();
        assertTrue(discovery.shouldInspect(existing, true));
        discovery.beginTick();
        assertFalse(discovery.shouldInspect(existing, false));
        assertTrue(discovery.shouldInspect(UUID.randomUUID(), false));
    }
}
