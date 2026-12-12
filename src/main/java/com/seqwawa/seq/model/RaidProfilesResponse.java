package com.seqwawa.seq.model;

import com.google.gson.annotations.SerializedName;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record RaidProfilesResponse(
        @SerializedName("schema_version") int schemaVersion, Catalog catalog, List<Profile> profiles) {

    public static final int CURRENT_SCHEMA_VERSION = 1;

    public RaidProfilesResponse {
        profiles = profiles == null ? List.of() : profiles.stream().filter(Objects::nonNull).toList();
    }

    public record Catalog(List<Build> builds, List<Raid> raids) {}

    public record Build(String key, String label, int position) {}

    public record Raid(
            String key,
            @SerializedName("short_name") String shortName,
            @SerializedName("api_name") String apiName,
            int position,
            @SerializedName("build_keys") List<String> buildKeys) {}

    public record Profile(
            MinecraftIdentity minecraft,
            List<String> builds,
            @SerializedName("can_bring_auras") boolean canBringAuras,
            String region,
            String status,
            @SerializedName("updated_at") Instant updatedAt) {}

    public record MinecraftIdentity(String uuid, String username) {}

    public RaidCatalog toCatalog() {
        if (catalog == null) {
            return RaidCatalog.empty();
        }

        List<RaidBuild> builds = new ArrayList<>();
        if (catalog.builds() != null) {
            for (Build build : catalog.builds()) {
                if (build != null && build.key() != null && !build.key().isBlank()) {
                    builds.add(new RaidBuild(build.key(), build.label(), build.position()));
                }
            }
        }

        List<RaidType> raids = new ArrayList<>();
        if (catalog.raids() != null) {
            for (Raid raid : catalog.raids()) {
                if (raid == null || raid.key() == null || raid.key().isBlank()) {
                    continue;
                }
                Set<String> buildKeys = raid.buildKeys() == null
                        ? Set.of()
                        : new LinkedHashSet<>(raid.buildKeys());
                raids.add(new RaidType(
                        raid.key(), raid.shortName(), raid.apiName(), raid.position(), buildKeys));
            }
        }

        return new RaidCatalog(builds, raids);
    }

    public Map<String, RaidTeamProfile> toDomain() {
        return toDomain(toCatalog());
    }

    public Map<String, RaidTeamProfile> toDomain(RaidCatalog catalog) {
        Map<String, RaidTeamProfile> byUuid = new LinkedHashMap<>();
        for (Profile profile : profiles) {
            String uuid = identityKey(profile);
            if (uuid == null) {
                continue;
            }

            Set<String> buildKeys = new LinkedHashSet<>();
            if (profile.builds() != null) {
                for (String key : profile.builds()) {
                    String normalized = RaidBuild.normalizeKey(key);
                    if (!normalized.isEmpty()
                            && (catalog == null || catalog.isEmpty() || catalog.hasBuild(normalized))) {
                        buildKeys.add(normalized);
                    }
                }
            }

            PartyRegion region = null;
            if (profile.region() != null && !profile.region().isBlank()) {
                try {
                    region = PartyRegion.valueOf(profile.region().trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    region = null;
                }
            }

            long updatedAt = profile.updatedAt() != null
                    ? profile.updatedAt().toEpochMilli()
                    : System.currentTimeMillis();

            byUuid.put(
                    uuid,
                    new RaidTeamProfile(
                            Set.copyOf(buildKeys), profile.canBringAuras(), region, profile.status(), updatedAt));
        }
        return Map.copyOf(byUuid);
    }

    public Map<String, String> uuidByUsername() {
        Map<String, String> index = new LinkedHashMap<>();
        for (Profile profile : profiles) {
            String uuid = identityKey(profile);
            if (uuid == null) {
                continue;
            }
            String username = profile.minecraft().username();
            if (username != null && !username.isBlank()) {
                index.put(username.trim().toLowerCase(Locale.ROOT), uuid);
            }
        }
        return Map.copyOf(index);
    }

    public static String identityKey(Profile profile) {
        return profile == null || profile.minecraft() == null
                ? null
                : normalizeUuid(profile.minecraft().uuid());
    }

    public static String normalizeUuid(String uuid) {
        if (uuid == null) {
            return null;
        }
        String normalized = uuid.trim().replace("-", "").toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }
}
