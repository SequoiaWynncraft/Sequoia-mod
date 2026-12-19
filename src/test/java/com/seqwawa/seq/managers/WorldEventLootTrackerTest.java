package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class WorldEventLootTrackerTest {

    @Test
    void readsSingleAndMultilineEventLabels() {
        assertEquals(List.of("Test Event"), WorldEventLootTracker.eventLabels(Component.literal("§#ebf7ffffTest Event")));
        assertEquals(List.of("Legacy Event"), WorldEventLootTracker.eventLabels(Component.literal("§fLegacy Event")));
        assertEquals(List.of("Test Event", "Starts in 10s"), WorldEventLootTracker.eventLabels(
                Component.literal("§#ebf7ffffTest Event\n§#aeb8bfffStarts in 10s")));
    }

    @Test
    void normalizesActualEventMessagesAndPreservesOrdinaryText() {
        assertEquals("Event Completed", WorldEventLootTracker.clean("§#00bdbfff\ue001 §fEvent Completed"));
        assertEquals("You are now within the event radius",
                WorldEventLootTracker.clean("§#00bdbfff\ue00d\ue002 You are now within the event radius"));
        assertEquals("Player: Event Completed", WorldEventLootTracker.clean("Player: Event Completed"));
    }
}
