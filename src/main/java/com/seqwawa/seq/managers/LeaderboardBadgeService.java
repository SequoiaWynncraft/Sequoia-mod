package com.seqwawa.seq.managers;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import com.seqwawa.seq.model.RankProfilesResponse;
import com.seqwawa.seq.model.SeqBadge;
import com.seqwawa.seq.model.SeqBadgeType;
import com.seqwawa.seq.model.SeqBadgeTier;
import com.seqwawa.seq.utils.PlayerNameCache;

public final class LeaderboardBadgeService {

    private static LeaderboardBadgeService instance;

    record Index(Map<String, List<SeqBadge>> byUuid, Map<String, List<SeqBadge>> byName) {}

    private final RankProfileRoster roster = RankProfileRoster.getInstance();

    private LeaderboardBadgeService() {}

    private Index index() {
        var current = roster.current();
        return current == null ? null : current.badges();
    }

    public static synchronized LeaderboardBadgeService getInstance() {
        if (instance == null) {
            instance = new LeaderboardBadgeService();
        }
        return instance;
    }

    public List<SeqBadge> badgesFor(UUID uuid) {
        Index current = index();
        return current == null || uuid == null ? List.of() : current.byUuid().getOrDefault(uuid.toString(), List.of());
    }

    public SeqBadgeTier badgeForUsername(String username, SeqBadgeType type) {
        Index current = index();
        String key = normalizeUsername(username);
        if (current == null || key == null || type == null) return null;
        for (SeqBadge badge : current.byName().getOrDefault(key, List.of())) {
            if (badge.type() == type) return badge.tier();
        }
        return null;
    }

    private static String normalizeUsername(String username) {
        if (username == null) {
            return null;
        }
        String normalized = username.trim();
        return normalized.isEmpty() ? null : normalized.toLowerCase(Locale.ROOT);
    }

    public String status() {
        Index current = index();
        Map<String, List<SeqBadge>> badges = current == null ? Map.of() : current.byUuid();
        return "Leaderboard badges: backend=" + badges.values().stream().mapToInt(List::size).sum()
                + " badges for " + badges.size() + " players"
                + (current == null ? " | awaiting first roster snapshot" : "")
                + " | " + roster.status();
    }

    static Index parseProfiles(RankProfilesResponse response) {
        Map<String, List<SeqBadge>> byUuid = new HashMap<>();
        Map<String, List<SeqBadge>> byName = new HashMap<>();
        Map<String, SeqBadge> definitions = badgeDefinitions(response.catalog());
        for (var profile : response.profiles()) {
            if (profile == null || profile.minecraft() == null) continue;
            var tiers = new EnumMap<SeqBadgeType, SeqBadgeTier>(SeqBadgeType.class);
            mergeDefinitionKeys(tiers, definitions, profile.roleKeys());
            mergeDefinitionKeys(tiers, definitions, profile.awardKeys());
            if (tiers.isEmpty()) continue;
            List<SeqBadge> badges = SeqBadge.sortForRender(tiers.entrySet().stream()
                    .map(entry -> new SeqBadge(entry.getKey(), entry.getValue()))
                    .toList());
            String uuid = PlayerNameCache.formatUUID(profile.minecraft().uuid());
            String name = normalizeUsername(profile.minecraft().username());
            if (uuid != null) byUuid.put(uuid, badges);
            if (name != null) byName.put(name, badges);
        }
        return new Index(Map.copyOf(byUuid), Map.copyOf(byName));
    }

    static Map<String, SeqBadge> badgeDefinitions(RankProfilesResponse.Catalog catalog) {
        Map<String, SeqBadge> definitions = new HashMap<>();
        HashSet<String> assets = new HashSet<>();
        if (catalog.assets() != null) {
            catalog.assets().stream()
                    .filter(asset -> asset != null && asset.key() != null)
                    .map(RankProfilesResponse.AssetDefinition::key)
                    .forEach(assets::add);
        }

        if (catalog.roles() != null) {
            for (RankProfilesResponse.RoleDefinition role : catalog.roles()) {
                if (role == null
                        || !"insignia".equalsIgnoreCase(role.category())
                        || !assets.contains(role.assetKey())) {
                    continue;
                }
                addDefinition(definitions, role.key(), SeqBadgeType.INSIGNIA, role.tier());
            }
        }
        if (catalog.awards() != null) {
            for (RankProfilesResponse.AwardDefinition award : catalog.awards()) {
                if (award == null
                        || !"raid_badge".equalsIgnoreCase(award.category())
                        || !assets.contains(award.assetKey())) {
                    continue;
                }
                SeqBadgeType type = SeqBadgeType.parse(award.series());
                if (type != SeqBadgeType.WTP && type != SeqBadgeType.NOL && type != SeqBadgeType.TCC) {
                    continue;
                }
                addDefinition(definitions, award.key(), type, award.tier());
            }
        }
        return definitions;
    }

    private static void addDefinition(
            Map<String, SeqBadge> definitions, String key, SeqBadgeType type, String tierValue) {
        if (type == SeqBadgeType.TCC && tierValue != null) {
            return;
        }
        SeqBadgeTier tier = type == SeqBadgeType.TCC
                ? SeqBadgeTier.SINGLE
                : SeqBadgeTier.parse(tierValue);
        if ((type == SeqBadgeType.TCC) != (tier == SeqBadgeTier.SINGLE)) {
            return;
        }
        if (key != null && !key.isBlank() && type != null && tier != null) {
            definitions.put(key, new SeqBadge(type, tier));
        }
    }

    private static void mergeDefinitionKeys(
            EnumMap<SeqBadgeType, SeqBadgeTier> target,
            Map<String, SeqBadge> definitions,
            List<String> keys) {
        if (keys == null) {
            return;
        }
        for (String key : keys) {
            SeqBadge badge = definitions.get(key);
            if (badge != null) {
                target.merge(badge.type(), badge.tier(), SeqBadgeTier::highest);
            }
        }
    }
}
