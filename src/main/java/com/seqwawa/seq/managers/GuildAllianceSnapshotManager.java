package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.utils.PacketTextNormalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

/** Observe one fresh Sequoia Diplomacy container, never the player's inventory. */
public final class GuildAllianceSnapshotManager {
    private static final Pattern ALLY = Pattern.compile("^(.+?) \\[[A-Za-z]{3,4}]$");
    private static final Pattern USED_SLOTS = Pattern.compile("(?i)^Used Slots:\\s*([0-7])\\s*/\\s*7$");
    private static final int SETTLE_MS = 500;
    private static final int TIMEOUT_MS = 10_000;
    private static final GuildAllianceSnapshotManager INSTANCE = new GuildAllianceSnapshotManager(
            GuildAllianceSnapshotManager::session,
            (names, revision, count) -> ConnectionManager.getInstance()
                    .sendGuildAllianceSnapshot(names, revision, count),
            Clocks::monotonicMillis);

    private final Supplier<Session> session;
    private final SnapshotPublisher publisher;
    private final LongSupplier millis;
    private PendingMenu pending;

    public static GuildAllianceSnapshotManager getInstance() {
        return INSTANCE;
    }

    GuildAllianceSnapshotManager(Supplier<Session> session, SnapshotPublisher publisher, LongSupplier millis) {
        this.session = session;
        this.publisher = publisher;
        this.millis = millis;
    }

    private static Session session() {
        if (!ConnectionManager.isConnected()) return null;
        ConnectionManager connection = ConnectionManager.getInstance();
        return new Session(connection, connection.getConnectedSince(), connection.allianceRevision());
    }

    public void reset() {
        pending = null;
    }

    public void onMenuClosed(int id) {
        if (pending != null && pending.id == id) reset();
    }

    public void onMenuOpened(int id, String title) {
        reset();
        if (!"Sequoia: Diplomacy".equalsIgnoreCase(normalize(title))) return;
        Session opening = session.get();
        if (opening != null) pending = new PendingMenu(id, opening, millis.getAsLong());
    }

    public void onContainerContents(int id, List<ItemStack> items) {
        PendingMenu menu = pending;
        if (menu == null || menu.id != id) return;
        // Only the first row contains the control and alliance slots. Exclude player inventory.
        int size = items.size() - 36;
        menu.slots.clear();
        if (size < 9 || size > 54 || size % 9 != 0) return;
        for (int i = 0; i < 9; i++) menu.slots.add(items.get(i).copy());
        menu.checkAt = millis.getAsLong() + SETTLE_MS;
    }

    public void onSlot(int id, int slot, ItemStack stack) {
        PendingMenu menu = pending;
        if (menu == null || id != menu.id || slot < 0 || slot >= menu.slots.size() || slot == 1) return;
        if (ItemStack.matches(menu.slots.get(slot), stack)) return;
        menu.slots.set(slot, stack.copy());
        menu.checkAt = millis.getAsLong() + SETTLE_MS;
    }

    private static String normalize(String text) {
        return PacketTextNormalizer.normalizeForParsing(text);
    }

    public void tick(int activeContainer) {
        PendingMenu menu = pending;
        if (menu == null) return;
        long now = millis.getAsLong();
        if (menu.id != activeContainer || now - menu.opened >= TIMEOUT_MS
                || !menu.opening.equals(session.get())) {
            reset();
            return;
        }
        if (menu.slots.isEmpty() || now < menu.checkAt) return;
        menu.checkAt = Long.MAX_VALUE; // Retry only when the menu changes.
        List<String> names = new ArrayList<>();
        var distinct = new HashSet<String>();
        for (int slot = 2; slot <= 8; slot++) {
            ItemStack item = menu.slots.get(slot);
            if (item.isEmpty()) continue;
            var matcher = ALLY.matcher(normalize(item.getHoverName().getString()));
            String name = matcher.matches() ? matcher.group(1).trim() : "";
            if (name.isEmpty() || name.length() > 64 || name.contains(":")
                    || !distinct.add(name.toLowerCase(Locale.ROOT))) {
                SeqClient.LOGGER.info("[GuildAllianceSnapshot] id={} waiting: ambiguous slot={}", menu.id, slot);
                return;
            }
            names.add(name);
        }
        int count = usedSlots(menu.slots.getFirst());
        SeqClient.LOGGER.debug("[GuildAllianceSnapshot] id={} revision={} usedSlots={} parsed={}",
                menu.id, menu.opening.revision(), count, names.size());
        if (count <= 0 || count != names.size()) return;
        reset();
        try {
            boolean sent = publisher.publish(List.copyOf(names), menu.opening.revision(), count);
            SeqClient.LOGGER.info("[GuildAllianceSnapshot] id={} sent={} revision={} allies={}",
                    menu.id, sent, menu.opening.revision(), names.size());
        } catch (RuntimeException error) {
            SeqClient.LOGGER.warn("[GuildAllianceSnapshot] Failed to send Diplomacy snapshot", error);
        }
    }

    // Empty banner slots alone cannot distinguish a partial menu from unused capacity.
    private static int usedSlots(ItemStack control) {
        if (control.isEmpty() || !"Add Ally".equalsIgnoreCase(normalize(control.getHoverName().getString()))) return -1;
        var lore = control.get(DataComponents.LORE);
        if (lore == null) return -1;
        int count = -1;
        for (var line : lore.lines()) {
            var match = USED_SLOTS.matcher(normalize(line.getString()));
            if (!match.matches()) continue;
            if (count != -1) return -1;
            count = Integer.parseInt(match.group(1));
        }
        return count;
    }

    record Session(Object connection, Instant since, long revision) {}

    interface SnapshotPublisher {
        boolean publish(List<String> names, long revision, int count);
    }

    private static final class PendingMenu {
        final int id;
        final Session opening;
        final long opened;
        final List<ItemStack> slots = new ArrayList<>();
        long checkAt;

        PendingMenu(int id, Session opening, long opened) {
            this.id = id;
            this.opening = opening;
            this.opened = opened;
        }
    }
}
