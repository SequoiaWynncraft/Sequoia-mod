package com.seqwawa.seq.model;

import java.util.Locale;

public record MemberFilter(String raidKey, boolean aurasOnly, boolean availableOnly, String search) {

    private static final MemberFilter NONE = new MemberFilter(null, false, false, null);

    public MemberFilter {
        raidKey = blankToNull(raidKey == null ? null : raidKey.trim().toUpperCase(Locale.ROOT));
        search = blankToNull(search == null ? null : search.trim().toLowerCase(Locale.ROOT));
    }

    public static MemberFilter none() {
        return NONE;
    }

    public boolean isActive() {
        return raidKey != null || aurasOnly || availableOnly || search != null;
    }

    public boolean hasRaid() {
        return raidKey != null;
    }

    public MemberFilter withRaid(RaidType value) {
        return new MemberFilter(value == null ? null : value.key(), aurasOnly, availableOnly, search);
    }

    public MemberFilter withAurasOnly(boolean value) {
        return new MemberFilter(raidKey, value, availableOnly, search);
    }

    public MemberFilter withAvailableOnly(boolean value) {
        return new MemberFilter(raidKey, aurasOnly, value, search);
    }

    public MemberFilter withSearch(String value) {
        return new MemberFilter(raidKey, aurasOnly, availableOnly, value);
    }

    public RaidType raid(RaidCatalog catalog) {
        return catalog == null || raidKey == null ? null : catalog.raid(raidKey);
    }

    public boolean matches(
            GuildMemberPresence member, RaidTeamProfile profile, boolean busy, RaidCatalog catalog) {
        if (member == null) {
            return false;
        }
        if (availableOnly && busy) {
            return false;
        }
        if (search != null && !member.username().toLowerCase(Locale.ROOT).contains(search)) {
            return false;
        }

        RaidTeamProfile known = profile == null ? RaidTeamProfile.empty() : profile;

        if (aurasOnly && !known.canBringAuras()) {
            return false;
        }
        if (raidKey != null) {
            RaidType raid = raid(catalog);
            if (raid == null) {
                return true;
            }
            boolean declaredCover = known.isComplete() && known.coversRaid(raid);
            boolean measuredCover = !known.isComplete() && member.stats().completions(raid) > 0;
            return declaredCover || measuredCover;
        }
        return true;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
