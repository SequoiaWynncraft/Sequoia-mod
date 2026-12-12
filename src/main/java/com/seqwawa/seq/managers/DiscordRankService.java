package com.seqwawa.seq.managers;

import com.seqwawa.seq.model.DiscordRank;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.model.RankProfilesResponse;
import com.seqwawa.seq.model.SeqBadgeTier;
import com.seqwawa.seq.model.SeqBadgeType;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.PlayerNameCache;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class DiscordRankService {
    private static DiscordRankService instance;

    private volatile Index index = Index.empty();
    private volatile boolean loaded;

    private DiscordRankService() {
        RankProfileRoster.getInstance().subscribe(this::accept);
    }

    private DiscordRankService(Index index) {
        this.index = index;
        this.loaded = true;
    }

    static DiscordRankService withIndex(Index index) {
        return new DiscordRankService(index);
    }

    public static synchronized DiscordRankService getInstance() {
        if (instance == null) {
            instance = new DiscordRankService();
        }
        return instance;
    }

    public boolean hasRanks() {
        return !index.byMinecraftUuid().isEmpty() || !index.byDiscordIdentity().isEmpty();
    }

    public DiscordRank rankForUuid(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return index.byMinecraftUuid().get(PlayerNameCache.formatUUID(uuid.toString()));
    }

    public DiscordRank rankForMinecraftUsername(String username) {
        return lookup(index.byMinecraftUsername(), username);
    }

    public DiscordRank rankForDiscordIdentity(String identity) {
        return lookup(index.byDiscordIdentity(), identity);
    }

    public DiscordRank rankForBridgeSender(String senderName) {
        BridgeIdentity sender = bridgeIdentity(senderName, null);
        return sender != null ? sender.rank() : ambiguousBridgeName(senderName) ? null : rankForMinecraftUsername(senderName);
    }

    public DiscordRank rankForBridgeSender(String senderName, String discordId) {
        if (normalizeKey(discordId) == null) return rankForBridgeSender(senderName);
        BridgeIdentity sender = lookup(index.bridgeById(), discordId);
        return sender == null ? null : sender.rank();
    }

    public RankPresentation presentationForVerifiedMinecraftUsername(String username) {
        DiscordRank rank = rankForMinecraftUsername(username);
        return rank == null ? null : presentation(rank, lookup(index.colorsByMinecraftUsername(), username));
    }

    public RankPresentation presentationForMinecraftAccount(UUID uuid, String username) {
        RankPresentation byUuid = presentationForMinecraftUuid(uuid);
        if (byUuid != null) return byUuid;
        if (uuid != null && index.knownMinecraftUuids().contains(PlayerNameCache.formatUUID(uuid.toString()))) return null;
        String linkedUuid = lookup(index.uuidByMinecraftUsername(), username);
        return uuid != null && linkedUuid != null ? null : presentationForVerifiedMinecraftUsername(username);
    }

    public RankPresentation presentationForMinecraftUuid(UUID uuid) {
        DiscordRank rank = rankForUuid(uuid);
        if (rank == null) {
            return null;
        }
        return presentation(rank, lookup(index.colorsByMinecraftUuid(), PlayerNameCache.formatUUID(uuid.toString())));
    }

    public RankPresentation presentationForBridgeSender(String senderName) {
        return presentationForBridgeSender(senderName, null);
    }

    public RankPresentation presentationForBridgeSender(String senderName, String discordId) {
        BridgeIdentity sender = bridgeIdentity(senderName, discordId);
        if (sender != null) return sender.rank() == null ? null : presentation(sender.rank(), sender.colors());
        return normalizeKey(discordId) == null && !ambiguousBridgeName(senderName) ? presentationForVerifiedMinecraftUsername(senderName) : null;
    }

    public String minecraftNameForDiscordId(String id) {
        BridgeIdentity sender = lookup(index.bridgeById(), id);
        return sender == null ? null : sender.minecraftUsername();
    }

    private boolean ambiguousBridgeName(String name) {
        String key = normalizeKey(name);
        return key != null && index.ambiguousBridgeAliases().contains(key);
    }

    private BridgeIdentity bridgeIdentity(String name, String id) {
        return normalizeKey(id) == null ? lookup(index.bridgeByAlias(), name) : lookup(index.bridgeById(), id);
    }

    private RankPresentation presentation(DiscordRank rank, ColorRamp individual) {
        return new RankPresentation(
                rank,
                roleColorsFor(rank),
                individual == null ? ColorRamp.empty() : individual);
    }

    ColorRamp colorsFor(String identity, DiscordRank rank) {
        ColorRamp member = lookup(index.colorsByIdentity(), identity);
        return colorsWithCatalogFallback(rank, member);
    }

    private ColorRamp colorsWithCatalogFallback(DiscordRank rank, ColorRamp member) {
        if (member != null && !member.isEmpty()) {
            return member;
        }
        return roleColorsFor(rank);
    }

    private ColorRamp roleColorsFor(DiscordRank rank) {
        return rank == null ? ColorRamp.empty() : index.colorsByRoleKey().getOrDefault(rank.key(), ColorRamp.empty());
    }

    private void accept(RankProfilesResponse response) {
        index = parseProfiles(response);
        loaded = true;
    }

    public String status() {
        return "Discord ranks: "
                + index.rankedProfiles()
                + " ranked members ("
                + index.byMinecraftUsername().size()
                + " game names, "
                + index.byDiscordIdentity().size()
                + " discord aliases)"
                + (loaded ? "" : " | awaiting first roster snapshot")
                + " | "
                + RankProfileRoster.getInstance().status();
    }

    static Index parseProfiles(RankProfilesResponse response) {
        if (response == null || response.schemaVersion() != 1 || response.catalog() == null) {
            throw new IllegalArgumentException("Unsupported or incomplete rank-profile response");
        }
        if (response.profiles() == null) {
            return Index.empty();
        }

        Map<String, DiscordRank> ranksByKey = progressionRanks(response.catalog());
        Map<String, DiscordRank> byUuid = new HashMap<>();
        Map<String, String> uuidByMinecraftUsername = new HashMap<>();
        Map<String, ColorRamp> colorsByMinecraftUuid = new HashMap<>();
        Map<String, DiscordRank> byMinecraftUsername = new HashMap<>();
        Map<String, ColorRamp> colorsByMinecraftUsername = new HashMap<>();
        Map<String, DiscordRank> byDiscordIdentity = new HashMap<>();
        Map<String, ColorRamp> colorsByIdentity = new HashMap<>();
        Map<String, BridgeIdentity> bridgeById = new HashMap<>();
        Map<String, BridgeIdentity> bridgeByAlias = new HashMap<>();
        Set<String> ambiguousIds = new HashSet<>(), ambiguousAliases = new HashSet<>();
        Set<String> knownUuids = new HashSet<>(), ambiguousUuids = new HashSet<>();
        Set<String> knownNames = new HashSet<>(), ambiguousNames = new HashSet<>();
        int rankedProfiles = 0;

        for (RankProfilesResponse.Profile profile : response.profiles()) {
            if (profile == null) continue;
            DiscordRank rank = resolveRank(profile, ranksByKey);
            ColorRamp individual = profileDisplayColors(profile.displayColors());
            RankProfilesResponse.MinecraftIdentity minecraft = profile.minecraft();
            RankProfilesResponse.DiscordIdentity discord = profile.discord();
            if (minecraft != null) {
                String uuid = PlayerNameCache.formatUUID(minecraft.uuid());
                String name = normalizeKey(minecraft.username());
                if (uuid != null && !knownUuids.add(uuid)) ambiguousUuids.add(uuid);
                if (name != null && !knownNames.add(name)) ambiguousNames.add(name);
            }
            if (discord != null) {
                BridgeIdentity sender = new BridgeIdentity(rank, individual,
                        minecraft == null ? null : minecraft.username());
                putUnique(bridgeById, ambiguousIds, discord.id(), sender);
                for (String alias : new String[] { discord.id(), discord.username(), discord.displayName(),
                        stripRankPrefix(discord.displayName(), ranksByKey) })
                    putUnique(bridgeByAlias, ambiguousAliases, alias, sender);
            }
            if (rank == null) continue;
            rankedProfiles++;
            if (minecraft != null) {
                String uuid = PlayerNameCache.formatUUID(minecraft.uuid());
                if (uuid != null) {
                    byUuid.put(uuid, rank);
                    colorsByMinecraftUuid.put(uuid, individual);
                    putIdentity(uuidByMinecraftUsername, minecraft.username(), uuid);
                    putColors(colorsByIdentity, uuid, individual);
                }
                putIdentity(byMinecraftUsername, minecraft.username(), rank);
                putIdentity(colorsByMinecraftUsername, minecraft.username(), individual);
                putColors(colorsByIdentity, minecraft.username(), individual);
            }

            if (discord != null) {
                putColors(colorsByIdentity, discord.id(), individual);
                putColors(colorsByIdentity, discord.username(), individual);
                putColors(colorsByIdentity, discord.displayName(), individual);
                putColors(colorsByIdentity, stripRankPrefix(discord.displayName(), ranksByKey), individual);

            }
        }

        ambiguousUuids.forEach(uuid -> { byUuid.remove(uuid); colorsByMinecraftUuid.remove(uuid); });
        ambiguousNames.forEach(name -> {
            byMinecraftUsername.remove(name); colorsByMinecraftUsername.remove(name); uuidByMinecraftUsername.remove(name);
        });
        bridgeByAlias.forEach((alias, sender) -> { if (sender.rank() != null) byDiscordIdentity.put(alias, sender.rank()); });
        return new Index(
                Map.copyOf(byUuid),
                Map.copyOf(uuidByMinecraftUsername),
                Map.copyOf(colorsByMinecraftUuid),
                Map.copyOf(byMinecraftUsername),
                Map.copyOf(colorsByMinecraftUsername),
                Map.copyOf(byDiscordIdentity),
                roleColors(response.catalog()),
                Map.copyOf(colorsByIdentity),
                Map.copyOf(bridgeById),
                Map.copyOf(bridgeByAlias),
                Set.copyOf(ambiguousAliases),
                Set.copyOf(knownUuids),
                rankedProfiles);
    }

    static Map<String, ColorRamp> roleColors(RankProfilesResponse.Catalog catalog) {
        Map<String, ColorRamp> colors = new HashMap<>();
        if (catalog.roles() == null) {
            return Map.of();
        }
        for (RankProfilesResponse.RoleDefinition role : catalog.roles()) {
            if (role == null || role.key() == null || role.key().isBlank()) {
                continue;
            }
            List<Integer> ramp = colorRamp(role.colors());
            if (!ramp.isEmpty()) {
                colors.put(role.key(), ColorRamp.of(ramp));
            }
        }
        return Map.copyOf(colors);
    }

    private static void putColors(Map<String, ColorRamp> target, String identity, ColorRamp colors) {
        String key = normalizeKey(identity);
        if (key != null && !colors.isEmpty()) {
            target.put(key, colors);
        }
    }

    static Map<String, DiscordRank> progressionRanks(RankProfilesResponse.Catalog catalog) {
        Map<String, DiscordRank> ranks = new HashMap<>();
        if (catalog.roles() == null) {
            return ranks;
        }
        for (RankProfilesResponse.RoleDefinition role : catalog.roles()) {
            if (role == null
                    || !DiscordRank.PROGRESSION_CATEGORY.equalsIgnoreCase(role.category())
                    || role.key() == null
                    || role.key().isBlank()
                    || role.label() == null
                    || role.label().isBlank()) {
                continue;
            }
            ranks.put(role.key(), new DiscordRank(role.key(), role.label().trim(), role.position()));
        }
        return ranks;
    }

    public SeqBadgeTier insigniaForMinecraftUsername(String username) {
        return LeaderboardBadgeService.getInstance().badgeForUsername(username, SeqBadgeType.INSIGNIA);
    }

    public SeqBadgeTier insigniaForBridgeSender(String senderName) {
        return insigniaForBridgeSender(senderName, null);
    }

    public SeqBadgeTier insigniaForBridgeSender(String senderName, String discordId) {
        BridgeIdentity sender = bridgeIdentity(senderName, discordId);
        String gameName = sender == null ? (normalizeKey(discordId) == null && !ambiguousBridgeName(senderName)
                && rankForMinecraftUsername(senderName) != null ? senderName : null) : sender.minecraftUsername();
        return gameName == null ? null : insigniaForMinecraftUsername(gameName);
    }

    static List<Integer> colorRamp(RankProfilesResponse.RoleColors colors) {
        if (colors == null) {
            return List.of();
        }
        List<Integer> ramp = new ArrayList<>(3);
        for (String stop : List.of(
                nullToEmpty(colors.primary()), nullToEmpty(colors.secondary()), nullToEmpty(colors.tertiary()))) {
            Integer parsed = parseHexColor(stop);
            if (parsed != null) {
                ramp.add(parsed);
            }
        }
        return List.copyOf(ramp);
    }

    private static ColorRamp profileDisplayColors(RankProfilesResponse.RoleColors colors) {
        if (colors == null || !isContractColor(colors.primary())) {
            return ColorRamp.empty();
        }

        List<Integer> ramp = new ArrayList<>(3);
        ramp.add(parseHexColor(colors.primary()));
        if (colors.secondary() != null) {
            if (!isContractColor(colors.secondary())) {
                return ColorRamp.empty();
            }
            ramp.add(parseHexColor(colors.secondary()));
        }
        if (colors.tertiary() != null) {
            if (colors.secondary() == null || !isContractColor(colors.tertiary())) {
                return ColorRamp.empty();
            }
            ramp.add(parseHexColor(colors.tertiary()));
        }
        return ColorRamp.of(ramp);
    }

    private static boolean isContractColor(String value) {
        return value != null && value.matches("(?i)#[0-9a-f]{6}");
    }

    static Integer parseHexColor(String value) {
        if (value == null) {
            return null;
        }
        String hex = value.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (!hex.matches("(?i)[0-9a-f]{6}")) {
            return null;
        }
        return Integer.parseInt(hex, 16);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static DiscordRank resolveRank(RankProfilesResponse.Profile profile, Map<String, DiscordRank> ranksByKey) {
        if (profile == null) {
            return null;
        }

        if (profile.summary() != null && profile.summary().progressionRank() != null) {
            DiscordRank summarised = ranksByKey.get(profile.summary().progressionRank());
            if (summarised != null) {
                return summarised;
            }
        }

        List<String> roleKeys = profile.roleKeys();
        if (roleKeys == null) {
            return null;
        }
        DiscordRank best = null;
        for (String roleKey : roleKeys) {
            DiscordRank candidate = ranksByKey.get(roleKey);
            if (candidate != null && (best == null || candidate.position() > best.position())) {
                best = candidate;
            }
        }
        return best;
    }

    static String stripRankPrefix(String displayName, Map<String, DiscordRank> ranksByKey) {
        if (displayName == null) {
            return null;
        }
        String trimmed = displayName.trim();
        for (DiscordRank rank : ranksByKey.values()) {
            String prefix = rank.label() + " ";
            if (trimmed.regionMatches(true, 0, prefix, 0, prefix.length())) {
                String remainder = trimmed.substring(prefix.length()).trim();
                return remainder.isEmpty() ? null : remainder;
            }
        }
        return null;
    }

    private static void putUnique(Map<String, BridgeIdentity> map, Set<String> ambiguous,
                                  String identity, BridgeIdentity sender) {
        String key = normalizeKey(identity);
        if (key == null || ambiguous.contains(key)) return;
        BridgeIdentity previous = map.putIfAbsent(key, sender);
        if (previous != null && previous != sender) { map.remove(key); ambiguous.add(key); }
    }

    private static <T> void putIdentity(Map<String, T> target, String identity, T value) {
        String key = normalizeKey(identity);
        if (key != null) {
            target.put(key, value);
        }
    }

    private static <T> T lookup(Map<String, T> index, String identity) {
        String key = normalizeKey(identity);
        return key == null ? null : index.get(key);
    }

    private static String normalizeKey(String identity) {
        if (identity == null) {
            return null;
        }
        String normalized = identity.trim().replaceAll("\\s+", " ");
        return normalized.isEmpty() ? null : normalized.toLowerCase(Locale.ROOT);
    }

    record Index(
            Map<String, DiscordRank> byMinecraftUuid,
            Map<String, String> uuidByMinecraftUsername,
            Map<String, ColorRamp> colorsByMinecraftUuid,
            Map<String, DiscordRank> byMinecraftUsername,
            Map<String, ColorRamp> colorsByMinecraftUsername,
            Map<String, DiscordRank> byDiscordIdentity,
            Map<String, ColorRamp> colorsByRoleKey,
            Map<String, ColorRamp> colorsByIdentity,
            Map<String, BridgeIdentity> bridgeById,
            Map<String, BridgeIdentity> bridgeByAlias,
            Set<String> ambiguousBridgeAliases,
            Set<String> knownMinecraftUuids,
            int rankedProfiles) {

        Map<String, String> minecraftUsernameByDiscordIdentity() {
            Map<String, String> links = new HashMap<>();
            bridgeByAlias.forEach((name, sender) -> { if (sender.minecraftUsername() != null) links.put(name, sender.minecraftUsername()); });
            return Map.copyOf(links);
        }

        static Index empty() {
            return new Index(
                    Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), 0);
        }
    }

    private record BridgeIdentity(DiscordRank rank, ColorRamp colors, String minecraftUsername) {}
}
