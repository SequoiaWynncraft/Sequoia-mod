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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class DiscordRankService {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static DiscordRankService instance;

    private static final Index WAITING = Index.empty();
    private final Supplier<Index> source;

    private DiscordRankService(Supplier<Index> source) {
        this.source = source;
    }

    static DiscordRankService withIndex(Index index) {
        return new DiscordRankService(() -> index);
    }

    public static synchronized DiscordRankService getInstance() {
        if (instance == null) {
            var roster = RankProfileRoster.getInstance();
            instance = new DiscordRankService(() -> {
                var current = roster.current();
                return current == null ? WAITING : current.ranks();
            });
        }
        return instance;
    }

    public boolean hasRanks() {
        Index index = source.get();
        return !index.byMinecraftUuid().isEmpty() || index.rankedAliases() > 0;
    }

    private static DiscordRank rankOf(RankPresentation presentation) {
        return presentation == null ? null : presentation.rank();
    }

    public DiscordRank rankForUuid(UUID uuid) {
        return rankOf(presentationForMinecraftUuid(uuid));
    }

    public DiscordRank rankForMinecraftUsername(String username) {
        return rankOf(presentationForVerifiedMinecraftUsername(username));
    }

    public DiscordRank rankForDiscordIdentity(String identity) {
        return rankOf(presentation(lookup(source.get().bridgeByAlias(), identity)));
    }

    public DiscordRank rankForBridgeSender(String senderName) {
        return rankForBridgeSender(senderName, null);
    }

    public DiscordRank rankForBridgeSender(String senderName, String discordId) {
        return rankOf(presentationForBridgeSender(senderName, discordId));
    }

    public RankPresentation presentationForVerifiedMinecraftUsername(String username) {
        return presentation(lookup(source.get().byMinecraftUsername(), username));
    }

    public RankPresentation presentationForMinecraftAccount(UUID uuid, String username) {
        Index current = source.get();
        if (uuid != null) {
            String key = uuid.toString();
            if (current.knownMinecraftUuids().contains(key)) return current.byMinecraftUuid().get(key);
        }
        Member member = lookup(current.byMinecraftUsername(), username);
        if (member == null || (uuid != null && member.uuid() != null)) return null;
        return member.presentation();
    }

    public RankPresentation presentationForMinecraftUuid(UUID uuid) {
        return uuid == null ? null : source.get().byMinecraftUuid().get(uuid.toString());
    }

    public RankPresentation presentationForBridgeSender(String senderName) {
        return presentationForBridgeSender(senderName, null);
    }

    public RankPresentation presentationForBridgeSender(String senderName, String discordId) {
        return presentation(bridgeMember(senderName, discordId));
    }

    private Member bridgeMember(String senderName, String discordId) {
        Index current = source.get();
        String id = normalizeKey(discordId);
        if (id != null) return current.bridgeById().get(id);
        String name = normalizeKey(senderName);
        if (name == null || current.ambiguousBridgeAliases().contains(name)) return null;
        Member sender = current.bridgeByAlias().get(name);
        return sender != null ? sender : current.byMinecraftUsername().get(name);
    }

    public String minecraftNameForDiscordId(String id) {
        Member sender = lookup(source.get().bridgeById(), id);
        return sender == null ? null : sender.minecraftUsername();
    }

    private static RankPresentation presentation(Member member) {
        return member == null ? null : member.presentation();
    }

    public String status() {
        Index index = source.get();
        return "Discord ranks: "
                + index.rankedProfiles()
                + " ranked members ("
                + index.byMinecraftUsername().size()
                + " game names, "
                + index.rankedAliases()
                + " discord aliases)"
                + (index == WAITING ? " | awaiting first roster snapshot" : "")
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
        Map<String, ColorRamp> colors = roleColors(response.catalog());
        Map<String, RankPresentation> byUuid = new HashMap<>();
        Map<String, Member> byName = new HashMap<>();
        Map<String, Member> bridgeById = new HashMap<>(), bridgeByAlias = new HashMap<>();
        Set<String> ambiguousIds = new HashSet<>(), ambiguousAliases = new HashSet<>();
        Set<String> knownUuids = new HashSet<>(), knownNames = new HashSet<>();
        int rankedProfiles = 0;

        for (var profile : response.profiles()) {
            if (profile == null) continue;
            DiscordRank rank = resolveRank(profile, ranksByKey);
            RankPresentation presentation = rank == null ? null
                    : new RankPresentation(rank, colors.get(rank.key()), profileDisplayColors(profile.displayColors()));
            if (rank != null) rankedProfiles++;

            var minecraft = profile.minecraft();
            String uuid = minecraft == null ? null : PlayerNameCache.formatUUID(minecraft.uuid());
            String username = minecraft == null ? null : minecraft.username();
            Member member = new Member(uuid, username, presentation);
            String name = normalizeKey(username);
            if (uuid != null) {
                if (!knownUuids.add(uuid)) byUuid.remove(uuid);
                else if (rank != null) byUuid.put(uuid, presentation);
            }
            if (name != null) {
                if (!knownNames.add(name)) byName.remove(name);
                else if (rank != null) byName.put(name, member);
            }

            var discord = profile.discord();
            if (discord != null) {
                putUnique(bridgeById, ambiguousIds, discord.id(), member);
                putUnique(bridgeByAlias, ambiguousAliases, discord.id(), member);
                putUnique(bridgeByAlias, ambiguousAliases, discord.username(), member);
                putUnique(bridgeByAlias, ambiguousAliases, discord.displayName(), member);
                putUnique(bridgeByAlias, ambiguousAliases, stripRankPrefix(discord.displayName(), ranksByKey), member);
            }
        }

        long rankedAliases = bridgeByAlias.values().stream().filter(member -> member.presentation() != null).count();
        return new Index(Map.copyOf(byUuid), Map.copyOf(byName), Map.copyOf(bridgeById), Map.copyOf(bridgeByAlias),
                Set.copyOf(ambiguousAliases), Set.copyOf(knownUuids), rankedProfiles, rankedAliases);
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
        String gameName = minecraftNameForBridgeSender(senderName, discordId);
        return gameName == null ? null : insigniaForMinecraftUsername(gameName);
    }

    String minecraftNameForBridgeSender(String senderName, String discordId) {
        Member sender = bridgeMember(senderName, discordId);
        return sender == null ? null : sender.minecraftUsername();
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

    private static void putUnique(Map<String, Member> map, Set<String> ambiguous, String identity, Member sender) {
        String key = normalizeKey(identity);
        if (key == null || ambiguous.contains(key)) return;
        Member previous = map.putIfAbsent(key, sender);
        if (previous != null && previous != sender) {
            map.remove(key);
            ambiguous.add(key);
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
        String normalized = WHITESPACE.matcher(identity.trim()).replaceAll(" ");
        return normalized.isEmpty() ? null : normalized.toLowerCase(Locale.ROOT);
    }

    private record Member(String uuid, String minecraftUsername, RankPresentation presentation) {}

    record Index(
            Map<String, RankPresentation> byMinecraftUuid,
            Map<String, Member> byMinecraftUsername,
            Map<String, Member> bridgeById,
            Map<String, Member> bridgeByAlias,
            Set<String> ambiguousBridgeAliases,
            Set<String> knownMinecraftUuids,
            int rankedProfiles,
            long rankedAliases) {

        static Index empty() {
            return new Index(Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), 0, 0);
        }
    }
}
