package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.RegistryTest;
import com.seqwawa.seq.managers.GuildAllianceSnapshotManager.Session;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.Test;

class GuildAllianceSnapshotManagerTest extends RegistryTest {
    private final List<List<String>> published = new ArrayList<>();
    private Session session = new Session(new Object(), Instant.EPOCH, 12);
    private long now;
    private final GuildAllianceSnapshotManager manager = new GuildAllianceSnapshotManager(
            () -> session, (names, revision, count) -> {
                assertEquals(12, revision);
                assertEquals(names.size(), count);
                published.add(names);
                return true;
            }, () -> now);

    private void open(List<ItemStack> contents) {
        manager.onMenuOpened(8, "Sequoia: Diplomacy");
        manager.onContainerContents(8, contents);
    }

    private void tick(long elapsed) {
        now += elapsed;
        manager.tick(8);
    }

    @Test
    void waitsForSlotUpdatesAndQuietTimeThenSendsOnce() {
        open(menu(2, "§aAvicia§b [AVO]"));
        tick(700);
        assertTrue(published.isEmpty());
        manager.onSlot(9, 3, item("Wrong [WRG]"));
        manager.onSlot(8, 3, item("Nefarious Ravens [NRA]"));
        tick(499);
        assertTrue(published.isEmpty());
        manager.onSlot(8, 27, item("Player inventory [ABC]"));
        tick(1);
        manager.onContainerContents(8, menu(1, "Other [OTH]"));
        tick(500);
        assertEquals(List.of(List.of("Avicia", "Nefarious Ravens")), published);
    }

    @Test
    void lateFullPacketReplacesUnverifiedAirAndReadsTotalFromLore() {
        open(menu(-1, "Alpha [AAA]"));
        tick(1000);
        assertTrue(published.isEmpty());
        var complete = menu(2, "Alpha [AAA]", "Bravo [BBB]");
        complete.getFirst().set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Used Slots: 2 / 7"))));
        manager.onContainerContents(8, complete);
        tick(500);
        assertEquals(List.of(List.of("Alpha", "Bravo")), published);
    }

    @Test
    void observedFiveOfSevenMenuPublishesTheExactGuilds() {
        var slots = menu(5, "The Aquarium [TAq]", "Imperial [Imp]", "Cirrus [Crrs]",
                "The Dawnbreak Dynasty [TDbD]", "Avicia [AVO]");
        slots.set(9, item("Back"));
        slots.set(18, item("Remove Allies"));
        open(slots);
        tick(503);
        assertEquals(List.of(List.of("The Aquarium", "Imperial", "Cirrus",
                "The Dawnbreak Dynasty", "Avicia")), published);
    }

    @Test
    void waitsForSlotZeroEvenWhenAllBannersArePresent() {
        open(menu(-1, "Alpha [AAA]"));
        tick(600);
        manager.onSlot(8, 0, menu(2).getFirst());
        tick(600);
        assertTrue(published.isEmpty());
        manager.onSlot(8, 0, menu(1).getFirst());
        tick(501);
        assertEquals(List.of(List.of("Alpha")), published);
    }

    @Test
    void sixAlliesReconcileWithoutACommandWhenTheMenuConfirmsSix() {
        open(menu(6, "One [ONE]", "Two [TWO]", "Three [THR]",
                "Four [FOU]", "Five [FIV]", "Six [SIX]"));
        tick(500);
        assertEquals(6, published.getFirst().size());
    }

    @Test
    void allSevenOccupiedSlotsMatchTheControl() {
        open(menu(7, "One [ONE]", "Two [TWO]", "Three [THR]", "Four [FOU]",
                "Five [FIV]", "Six [SIX]", "Seven [SEV]"));
        tick(500);
        assertEquals(7, published.getFirst().size());
    }

    @Test
    void emptyPartialDuplicateMalformedAndContradictoryMenusNeverPublish() {
        for (var contents : List.of(menu(0), menu(-1, "Alpha [AAA]"),
                menu(2, "Alpha [AAA]", "alpha [AAA]"), menu(1, "Loading..."),
                menu(2, "Alpha [AAA]"), List.of(ItemStack.EMPTY))) {
            open(contents);
            tick(600);
        }
        var partial = menu(-1, "Alpha [AAA]");
        partial.set(10, menu(1).getFirst());
        open(partial);
        tick(600);
        assertTrue(published.isEmpty());
    }

    @Test
    void closeTimeoutNewMenuLocalEventAndContainerSwitchCancelCapture() {
        var complete = menu(1, "Alpha [AAA]");
        open(complete);
        manager.onMenuClosed(8);
        tick(600);
        open(complete);
        tick(10001);
        open(complete);
        manager.onMenuOpened(9, "Sequoia: Members");
        tick(600);
        open(complete);
        manager.reset();
        tick(600);
        open(complete);
        manager.tick(9);
        tick(600);
        assertTrue(published.isEmpty());
    }

    @Test
    void unrelatedGuildsOfflineMenusReconnectionsAndRevisionChangesAreIgnored() {
        var complete = menu(1, "Alpha [AAA]");
        manager.onMenuOpened(8, "Other: Diplomacy");
        manager.onContainerContents(8, complete);
        tick(500);
        var original = session;
        session = null;
        open(complete);
        session = original;
        tick(500);
        open(complete);
        session = new Session(new Object(), Instant.EPOCH, 12);
        tick(500);
        open(complete);
        session = new Session(session.connection(), Instant.EPOCH, 13);
        tick(500);
        assertTrue(published.isEmpty());
    }

    private static List<ItemStack> menu(int used, String... names) {
        List<ItemStack> slots = new ArrayList<>(Collections.nCopies(63, ItemStack.EMPTY));
        if (used >= 0) {
            ItemStack control = new ItemStack(Items.GOLDEN_SHOVEL);
            control.set(DataComponents.CUSTOM_NAME, Component.literal("Add Ally"));
            control.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Click to add a new guild"),
                    Component.literal("alliance by name or tag"), Component.empty(),
                    Component.literal("Used Slots: " + used + "/7"), Component.empty(),
                    Component.literal("Increase the guild level"), Component.literal("to unlock more slots"))));
            slots.set(0, control);
        }
        for (int i = 0; i < names.length; i++) slots.set(2 + i, item(names[i]));
        return slots;
    }

    private static ItemStack item(String name) {
        ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }
}
