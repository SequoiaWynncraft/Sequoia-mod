package com.seqwawa.seq.loot;

import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class WorldEventRewardClassifier {
    private static final Set<String> RUNES = Set.of("nii rune", "uth rune", "tol rune", "az rune", "ek rune");
    private static final Set<String> NAMED_ITEMS = Set.of("third clarion", "corrupted cache");
    private static final String RARITY = "(?:Normal|Unique|Rare|Legendary|Fabled|Mythic|Set)";
    private WorldEventRewardClassifier() {}

    public static String category(String name, List<String> lore, boolean potionItem) {
        return category(name, lore, potionItem, name);
    }

    public static String category(String name, List<String> lore, boolean potionItem, String rawName) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("liquid emerald") || lower.equals("liquid emeralds")) return "liquid_emerald";
        if (lower.equals("emerald") || lower.equals("emeralds")) return "emerald";
        if (lower.equals("emerald block") || lower.equals("emerald blocks")) return "emerald_block";
        boolean levelRange = lore.stream().anyMatch(line -> line.matches(".*\\d+-\\d+ Level Range.*"));
        if (potionItem && lower.startsWith("unidentified ")) return levelRange ? "unidentified_box" : "other";
        if (lore.stream().anyMatch(line -> line.matches("(?i).*crafting ingredient.*"))) return "ingredient";
        boolean craftingLevel = lore.stream().anyMatch(line -> line.matches("(?i)[ \\t]*(?:[0-9]+[ \\t]+)?Crafting Level[ \\t]*"));
        boolean recipeUsage = lore.stream().anyMatch(line -> line.matches("(?i)[ \\t]*Can be used in recipes for[ \\t]*"));
        if (craftingLevel && recipeUsage) return "ingredient";
        if (RUNES.contains(lower)) return "rune";
        if (NAMED_ITEMS.contains(lower)) return "event_item";
        boolean trinket = lore.stream().anyMatch(line -> line.matches("(?i)[ \\t]*" + RARITY + " Utility Trinket[ \\t]*"))
                && lore.stream().anyMatch(line -> line.matches("(?i)[ \\t]*Right-Click to use[ \\t]*"));
        boolean openable = lore.stream().anyMatch(line -> line.matches("(?i)[ \\t]*" + RARITY + " Item[ \\t]*"))
                && lore.stream().anyMatch(line -> line.matches("(?i)[ \\t]*Right-Click to open[ \\t]*"));
        if (!lower.contains("potion") && !lower.startsWith("unidentified ") && (trinket || openable)) return "event_item";
        if (rawName.contains("\uE008󐀂")) return "unidentified_item";
        if (lore.stream().anyMatch(line -> line.matches("(?i).*unidentified.*"))
                || lower.startsWith("unidentified ")) return "unidentified_item";
        if (lower.contains("potion")) return "potion";
        return "other";
    }
}
