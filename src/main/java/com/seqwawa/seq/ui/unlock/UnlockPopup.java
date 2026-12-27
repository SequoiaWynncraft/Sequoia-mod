package com.seqwawa.seq.ui.unlock;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.seqwawa.seq.model.SeqRaid;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public record UnlockPopup(
        Kind kind, String eyebrow, String title, String detail, long leaf, long xp, String tier, String icon,
        EventCard event) {

    public UnlockPopup(
            Kind kind, String eyebrow, String title, String detail, long leaf, long xp, String tier, String icon) {
        this(kind, eyebrow, title, detail, leaf, xp, tier, icon, null);
    }

    public enum Kind {
        TOAST,
        CARD,
        CEREMONY
    }

    static final Set<String> CEREMONY_TIERS = Set.of("platinum", "diamond", "obsidian", "mythril");

    public static UnlockPopup fromEvent(String type, JsonObject data) {
        if (type == null || data == null) return null;
        return switch (type) {
            case "leaf_earned" -> {
                String source = text(data, "source");
                String detail = text(data, "detail");
                if ("event".equals(source)) {
                    yield new UnlockPopup(Kind.TOAST, null, "+" + formatCount(number(data, "leaf")), eventName(detail),
                            number(data, "leaf"), number(data, "xp"), null, EVENT_ICON);
                }
                yield new UnlockPopup(Kind.TOAST, null, "+" + formatCount(number(data, "leaf")),
                        "war".equals(source) ? (isTrue(data, "in_claim") ? "Defended " : "War for ") + detail : detail,
                        number(data, "leaf"), number(data, "xp"), null,
                        "war".equals(source) ? WAR_ICON : raidIconByName(detail));
            }
            case "quest_completed" -> {
                JsonObject quest = object(data, "quest");
                if (quest == null) yield null;
                JsonObject reward = object(quest, "reward");
                String slot = text(quest, "slot");
                JsonObject objective = object(quest, "objective");
                yield new UnlockPopup(Kind.CARD, slotName(slot) + " quest completed", finishedQuestTitle(quest), null,
                        reward == null ? 0 : number(reward, "leaf"), reward == null ? 0 : number(reward, "xp"),
                        questTier(slot),
                        objective == null ? RAID_ICON : objectiveIcon(text(objective, "type"), text(objective, "raid")));
            }
            case "achievement_paid" -> {
                String tier = milestoneTier(data);
                String label = text(data, "label") != null ? text(data, "label") : capitalise(text(data, "milestone"));
                long threshold = number(data, "threshold");
                String ladder = ladderPhrase(text(data, "ladder"));
                yield new UnlockPopup(tier != null && CEREMONY_TIERS.contains(tier) ? Kind.CEREMONY : Kind.CARD,
                        "Milestone reached", label,
                        threshold > 0 ? formatCount(threshold) + " " + ladder : ladder,
                        number(data, "leaf"), number(data, "xp"), tier, emblem(text(data, "ladder")));
            }
            case "level_up" -> new UnlockPopup(Kind.CEREMONY, "Sequoia level", "Level " + number(data, "level"),
                    "Leaf level up", number(data, "leaf"), 0, "level", null);
            default -> null;
        };
    }

    public static String milestoneTier(JsonObject data) {
        String tier = text(data, "tier") != null ? text(data, "tier") : text(data, "milestone");
        return tier == null ? null : tier.toLowerCase(Locale.ROOT);
    }

    public static final String WAR_ICON = "unlock_war";
    public static final String EVENT_ICON = "star";

    public static String eventName(String detail) {
        if (detail == null) return "Event";
        int colon = detail.indexOf(": ");
        return colon > 0 ? detail.substring(0, colon) : detail;
    }

    public static String eventMilestone(String detail) {
        if (detail == null) return "Event milestone";
        int colon = detail.indexOf(": ");
        return colon > 0 && colon + 2 < detail.length() ? detail.substring(colon + 2) : detail;
    }
    public static final String SEASON_RATING_ICON = "star";
    public static final String RAID_ICON = "unlock_raid";

    public static String raidIconByName(String name) {
        if (name != null) {
            String lower = name.toLowerCase(Locale.ROOT);
            for (SeqRaid raid : SeqRaid.values()) {
                if (lower.contains(raid.displayName().toLowerCase(Locale.ROOT))) return "unlock_icon_" + raid.assetKey();
            }
        }
        return RAID_ICON;
    }

    public static String objectiveIcon(String type, String raid) {
        if ("wars".equals(type)) return WAR_ICON;
        if ("season_rating".equals(type)) return SEASON_RATING_ICON;
        String asset = raidAsset(raid);
        return asset == null ? RAID_ICON : "unlock_icon_" + asset;
    }

    public static String emblem(String ladder) {
        if (ladder == null) return RAID_ICON;
        if (ladder.startsWith("war:")) return WAR_ICON;
        if (ladder.startsWith("raid:") && !ladder.equals("raid:all raids")) {
            String asset = raidAsset(ladder.substring("raid:".length()));
            return asset == null ? RAID_ICON : "unlock_emblem_" + asset;
        }
        return RAID_ICON;
    }

    public static String raidAsset(String raid) {
        if (raid == null) return null;
        String code = "wtp".equalsIgnoreCase(raid) ? "TWP" : raid.toUpperCase(Locale.ROOT);
        for (SeqRaid known : SeqRaid.values()) {
            if (known.code().equals(code)) return known.assetKey();
        }
        return null;
    }

    public long level() {
        String digits = title == null ? "" : title.replaceAll("[^0-9]", "");
        return digits.isEmpty() || digits.length() > 6 ? 0 : Long.parseLong(digits);
    }

    public static String ladderPhrase(String ladder) {
        if (ladder == null) return "";
        if (ladder.equals("raid:all raids")) return "guild raids";
        if (ladder.startsWith("raid:")) return ladder.substring("raid:".length()).toUpperCase(Locale.ROOT) + " raids";
        if (ladder.startsWith("war:")) return "guild wars";
        return ladder;
    }

    public static String slotName(String slot) {
        if (slot == null || slot.isEmpty()) return "Quest";
        if ("repeatable".equals(slot)) return "Endless";
        return capitalise(slot);
    }

    public static String questTier(String slot) {
        if ("daily".equals(slot)) return "gold";
        if ("weekly".equals(slot)) return "diamond";
        if ("timed".equals(slot)) return "obsidian";
        return "bronze";
    }

    public static String formatCount(long count) {
        return String.format(Locale.US, "%,d", count);
    }

    private static String capitalise(String value) {
        if (value == null || value.isEmpty()) return "";
        return value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
    }

    public static String finishedQuestTitle(JsonObject quest) {
        JsonObject objective = object(quest, "objective");
        String firstMet = null;
        JsonElement goals = quest.get("goals");
        if (goals != null && goals.isJsonArray()) {
            for (JsonElement element : goals.getAsJsonArray()) {
                if (element == null || !element.isJsonObject()) continue;
                JsonObject goal = element.getAsJsonObject();
                long target = number(goal, "target");
                String title = text(goal, "title");
                if (target <= 0 || number(goal, "progress") < target || title == null) continue;
                if (objective != null && Objects.equals(text(goal, "type"), text(objective, "type"))
                        && Objects.equals(text(goal, "raid"), text(objective, "raid"))) {
                    return title;
                }
                if (firstMet == null) firstMet = title;
            }
        }
        return firstMet != null ? firstMet : text(quest, "title");
    }

    private static String text(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value == null || value.isJsonNull() || !value.isJsonPrimitive() ? null : value.getAsString();
    }

    public static boolean isTrue(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean();
    }

    private static long number(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return 0;
        return value.getAsLong();
    }

    private static JsonObject object(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }
}
