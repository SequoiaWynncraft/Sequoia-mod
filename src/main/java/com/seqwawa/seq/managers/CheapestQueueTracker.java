package com.seqwawa.seq.managers;

import com.seqwawa.seq.utils.PacketTextNormalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CheapestQueueTracker {
    static final long ATTEMPT_TIMEOUT_MS = 15_000;
    private static final int MAX_STYLES = 512;
    static final long MAX_EVIDENCE_AGE_MS = 6 * 60 * 60_000L;
    private static final Pattern STYLE = Pattern.compile(
            "^[^:]{1,64} changed the style of (.{1,128}?) to (cheapest|fastest)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HQ = Pattern.compile(
            "^[^:]{1,64} set the guild headquarters to (.{1,128})$", Pattern.CASE_INSENSITIVE);
    private static final Pattern LOADOUT = Pattern.compile(
            "^[^:]{1,64} applied the loadout(?:\\s+|:).+ on .+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTACK = Pattern.compile("^Attacking: (.{1,128})$");
    private static final Pattern HQ_ITEM = Pattern.compile("^(?:\\[!] )?([^()]{1,128}) \\(HQ\\)$");
    private static final List<String> TERRITORY_FOOTERS =
            List.of("Left-Click to view territory", "Click to Select", "Click to Unselect");

    public record TerritoryEntry(String name, String lastLoreLine) {}
    public record Observation(String source, String territory, String style, long capturedAtMs) {}

    private final LongSupplier clock;
    private final Consumer<String> effect;
    private final Consumer<Observation> observer;
    private final LinkedHashMap<String, Evidence> styles = new LinkedHashMap<>();
    private String headquarters;
    private long headquartersAt = Long.MIN_VALUE;
    private long invalidatedAt = Long.MIN_VALUE;
    private Attempt pending;
    private record Menu(int id, String[] headquarters) {}
    private Menu menu;

    public CheapestQueueTracker(LongSupplier clock, Consumer<String> effect) {
        this(clock, effect, ignored -> {});
    }

    public CheapestQueueTracker(LongSupplier clock, Consumer<String> effect, Consumer<Observation> observer) {
        this.clock = Objects.requireNonNull(clock);
        this.effect = Objects.requireNonNull(effect);
        this.observer = Objects.requireNonNull(observer);
    }

    public void onMenuOpened(int id, String title, int slots) {
        menu = slots >= 9 && slots <= 54 && slots % 9 == 0 && isTerritoryMenu(title)
                ? new Menu(id, new String[slots]) : null;
    }

    public int menuSlots(int id) {
        return menu != null && id == menu.id() ? menu.headquarters().length : 0;
    }

    public void onMenuContents(int id, List<TerritoryEntry> entries) {
        int slots = menuSlots(id);
        if (slots == 0 || entries.size() < slots) return;
        String[] names = menu.headquarters();
        for (int i = 0; i < slots; i++) names[i] = headquartersName(entries.get(i));
        observeHeadquarters(names, true);
    }

    public void onMenuSlot(int id, int slot, TerritoryEntry entry) {
        if (slot < 0 || slot >= menuSlots(id)) return;
        String[] names = menu.headquarters();
        names[slot] = headquartersName(entry);
        observeHeadquarters(names, names[slot] != null);
    }

    public void onMenuClosed(int id) {
        if (menu != null && id == menu.id()) menu = null;
    }

    private static String headquartersName(TerritoryEntry entry) {
        if (entry == null || !TERRITORY_FOOTERS.contains(normalize(entry.lastLoreLine()))) return null;
        Matcher matcher = HQ_ITEM.matcher(normalize(entry.name()));
        return matcher.matches() ? key(matcher.group(1)) : null;
    }

    public void observeTerritories(String title, List<TerritoryEntry> entries) {
        if (isTerritoryMenu(title)) {
            observeHeadquarters(entries.stream().map(CheapestQueueTracker::headquartersName).toArray(String[]::new), true);
        }
    }

    private void observeHeadquarters(String[] names, boolean capture) {
        String found = null;
        for (String candidate : names) {
            if (candidate == null) continue;
            if (found != null && !found.equals(candidate)) {
                headquarters = null;
                headquartersAt = clock.getAsLong();
                pending = null;
                return;
            }
            found = candidate;
        }
        if (found != null && capture) {
            setHeadquarters(found);
            observer.accept(new Observation("HQ_MENU", found, null, clock.getAsLong()));
        }
    }

    public static boolean isTerritoryMenu(String title) {
        String normalized = normalize(title);
        return normalized.matches(".+: Territories") || normalized.equals("Select Territories");
    }

    public void onSystemChat(String message) {
        String text = normalize(message);
        Matcher hq = HQ.matcher(text);
        if (hq.matches()) {
            menu = null;
            setHeadquarters(key(hq.group(1)));
            observer.accept(new Observation("HQ_CHANGED", hq.group(1), null, clock.getAsLong()));
            return;
        }
        Matcher style = STYLE.matcher(text);
        if (style.matches()) {
            String territory = key(style.group(1));
            styles.remove(territory);
            styles.put(territory, new Evidence(style.group(2).equalsIgnoreCase("cheapest"), clock.getAsLong()));
            if (styles.size() > MAX_STYLES) styles.remove(styles.keySet().iterator().next());
            if (territory.equals(headquarters)) pending = null;
            observer.accept(new Observation("STYLE_CHANGED", style.group(1), style.group(2).toLowerCase(Locale.ROOT), clock.getAsLong()));
            return;
        }
        if (LOADOUT.matcher(text).matches()) {
            styles.clear();
            invalidatedAt = clock.getAsLong();
            pending = null;
            observer.accept(new Observation("LOADOUT", null, null, clock.getAsLong()));
            return;
        }
        expireEvidence();
        if (pending == null) return;
        if (clock.getAsLong() - pending.startedAtMs() >= ATTEMPT_TIMEOUT_MS) {
            pending = null;
            return;
        }
        var confirmation = WarTerritoryQueueManager.parseQueueConfirmation(text).orElse(null);
        if (confirmation == null || !pending.territory().equalsIgnoreCase(confirmation.territory())) return;
        Attempt confirmed = pending;
        pending = null;
        if (confirmed.headquarters().equals(headquarters) && Boolean.TRUE.equals(styleValue(headquarters))) {
            effect.accept(confirmation.territory());
        }
    }

    public void onAttackClick(String screenTitle, String itemName) {
        expireEvidence();
        Matcher attack = ATTACK.matcher(normalize(screenTitle));
        if (!attack.matches() || !normalize(itemName).startsWith("Attack")) return;
        pending = headquarters != null && Boolean.TRUE.equals(styleValue(headquarters))
                ? new Attempt(attack.group(1).trim(), headquarters, clock.getAsLong())
                : null;
    }

    public void reset() {
        menu = null;
        headquarters = null;
        headquartersAt = Long.MIN_VALUE;
        invalidatedAt = Long.MIN_VALUE;
        styles.clear();
        pending = null;
    }

    public void applySharedState(String hq, String style, long hqAt, long styleAt, long invalidationAt) {
        expireEvidence();
        if (invalidationAt > invalidatedAt) {
            invalidatedAt = invalidationAt;
            styles.entrySet().removeIf(entry -> entry.getValue().at() <= invalidatedAt);
            if (!Boolean.TRUE.equals(styleValue(headquarters))) pending = null;
        }
        if (hq != null && hqAt > headquartersAt && fresh(hqAt)) {
            String next = key(hq);
            if (!Objects.equals(headquarters, next)) menu = null;
            setHeadquarters(next, hqAt);
        }
        if (hq == null || styleAt <= invalidatedAt || !fresh(styleAt)) return;
        Boolean value = "cheapest".equals(style) ? Boolean.TRUE : "fastest".equals(style) ? Boolean.FALSE : null;
        if (value == null) return;
        String territory = key(hq);
        Evidence old = styles.get(territory);
        if (old != null && old.at() >= styleAt) return;
        if (territory.equals(headquarters) && !Objects.equals(styleValue(territory), value)) pending = null;
        styles.put(territory, new Evidence(value, styleAt));
        if (styles.size() > MAX_STYLES) styles.remove(styles.keySet().iterator().next());
    }

    public void expireEvidence() {
        styles.entrySet().removeIf(entry -> !fresh(entry.getValue().at()));
        if (!fresh(headquartersAt)) headquarters = null;
        if (headquarters == null || !Boolean.TRUE.equals(styleValue(headquarters))) pending = null;
    }

    private boolean fresh(long observedAt) {
        return observedAt != Long.MIN_VALUE && clock.getAsLong() - observedAt < MAX_EVIDENCE_AGE_MS;
    }

    private Boolean styleValue(String territory) {
        Evidence evidence = styles.get(territory);
        return evidence == null ? null : evidence.value();
    }

    private void setHeadquarters(String territory) {
        setHeadquarters(territory, clock.getAsLong());
    }

    private void setHeadquarters(String territory, long observedAt) {
        if (!Objects.equals(headquarters, territory)) pending = null;
        headquarters = territory;
        headquartersAt = observedAt;
    }

    private record Evidence(Boolean value, long at) {}

    private static String normalize(String text) {
        return PacketTextNormalizer.normalizeForParsing(text);
    }

    private static String key(String territory) {
        return territory.trim().toLowerCase(Locale.ROOT);
    }

    private record Attempt(String territory, String headquarters, long startedAtMs) {}
}
