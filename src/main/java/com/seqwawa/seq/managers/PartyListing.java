package com.seqwawa.seq.managers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.seqwawa.seq.integrations.WynntilsWorldStateAccess;
import com.seqwawa.seq.model.Activity;
import com.seqwawa.seq.model.Member;
import com.seqwawa.seq.model.Listing;
import com.seqwawa.seq.model.PartyCloseReason;
import com.seqwawa.seq.model.PartyJoinPolicy;
import com.seqwawa.seq.model.PartyRegion;
import com.seqwawa.seq.model.PartyStatus;
import com.seqwawa.seq.model.ReservedSlot;
import com.seqwawa.seq.ui.PartyFinderScreen;

public class PartyListing {

    private static final Map<String, String> DISPLAY_TO_BACKEND = new LinkedHashMap<>();

    private static final Map<String, String> BACKEND_TO_DISPLAY = new LinkedHashMap<>();

    private static final Map<String, String> DISPLAY_TO_ASSET = new LinkedHashMap<>();

    private static final List<String> ACTIVITY_COMMAND_ALIASES;

    static {
        register("Nest of the Grootslangs", "NOTG", "notg");
        register("The Nameless Anomaly", "TNA", "tna");
        register("The Canyon Colossus", "TCC", "tcc");
        register("Nexus of Light", "NOL", "nol");
        register("The Wartorn Palace", "TWP", "twp");
        register("Prelude to Annihilation", "ANNI", "annihilation");

        BACKEND_TO_DISPLAY.put("The Orphion's Nexus of Light", "Nexus of Light");
        BACKEND_TO_DISPLAY.put("The Orphions Nexus of Light", "Nexus of Light");

        ACTIVITY_COMMAND_ALIASES = List.copyOf(new LinkedHashSet<>(DISPLAY_TO_BACKEND.values()));
    }

    private static void register(String displayName, String backendName, String assetKey) {
        DISPLAY_TO_BACKEND.put(displayName, backendName);
        BACKEND_TO_DISPLAY.put(backendName, displayName);
        if (assetKey != null) {
            DISPLAY_TO_ASSET.put(displayName, assetKey);
        }
    }

    public static String displayNameToAssetKey(String displayName) {
        if (displayName == null) {
            return null;
        }

        String trimmed = displayName.trim();
        String asset = lookupIgnoreCase(DISPLAY_TO_ASSET, trimmed);
        if (asset != null) {
            return asset;
        }

        String displayFromBackend = backendNameToDisplayName(trimmed);
        if (!displayFromBackend.equals(trimmed)) {
            return lookupIgnoreCase(DISPLAY_TO_ASSET, displayFromBackend);
        }

        return null;
    }

    public static String backendNameToDisplayName(String backendName) {
        if (backendName == null) {
            return null;
        }
        String trimmed = backendName.trim();
        String mapped = lookupIgnoreCase(BACKEND_TO_DISPLAY, trimmed);
        return mapped != null ? mapped : trimmed;
    }

    public static String displayNameToBackendName(String displayName) {
        if (displayName == null) {
            return null;
        }
        String trimmed = displayName.trim();
        String mapped = lookupIgnoreCase(DISPLAY_TO_BACKEND, trimmed);
        return mapped != null ? mapped : trimmed;
    }

    public static List<String> activityCommandAliases() {
        return ACTIVITY_COMMAND_ALIASES;
    }

    private static String lookupIgnoreCase(Map<String, String> map, String key) {
        String direct = map.get(key);
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public boolean expanded;
    public final List<PartyMember> members;
    public final int occupiedSlots;
    public final int maxSize;
    public final List<String> tags;
    public final long id;
    public final String leaderUUID;
    public final PartyStatus status;
    public final PartyCloseReason closeReason;
    public final PartyJoinPolicy joinPolicy;
    private final Listing backing;

    public PartyListing(Listing listing) {
        this.backing = listing;
        this.id = listing.id();
        this.leaderUUID = listing.leaderUUID();
        this.status = listing.status();
        this.closeReason = listing.closeReason();
        this.joinPolicy = listing.resolvedJoinPolicy();
        this.expanded = false;
        this.maxSize = listing.maxPartySize();
        this.occupiedSlots = listing.occupiedSlotCount();
        List<PartyMember> adaptedMembers = new ArrayList<>();
        safeMembers(listing).stream()
                .map(m -> new PartyMember(m, listing.leaderUUID()))
                .forEach(adaptedMembers::add);
        safeReservedSlots(listing).stream().map(PartyMember::reserved).forEach(adaptedMembers::add);
        this.members = List.copyOf(adaptedMembers);
        this.tags = buildTags(listing);
    }

    private static List<Member> safeMembers(Listing listing) {
        List<Member> members = listing.members();
        if (members == null) {
            return List.of();
        }
        return members.stream().filter(Objects::nonNull).toList();
    }

    private static List<ReservedSlot> safeReservedSlots(Listing listing) {
        List<ReservedSlot> reservedSlots = listing.reservedSlots();
        if (reservedSlots == null) {
            return List.of();
        }
        return reservedSlots.stream().filter(Objects::nonNull).toList();
    }

    private static List<String> buildTags(Listing listing) {
        List<String> t = new ArrayList<>();
        t.addAll(getDisplayActivityNames(listing));
        t.add(worldOrRegionLabel(listing));
        return Collections.unmodifiableList(t);
    }

    private static String worldOrRegionLabel(Listing listing) {
        String world = WynntilsWorldStateAccess.normalizeWorldName(listing.world()).orElse(null);
        if (world != null) {
            return world;
        }
        PartyRegion region = listing.region();
        return (region != null ? region : PartyRegion.NA).name();
    }

    private static List<String> getDisplayActivityNames(Listing listing) {
        List<String> displayNames = listing.resolvedActivities().stream()
                .filter(Objects::nonNull)
                .map(Activity::name)
                .filter(Objects::nonNull)
                .map(PartyListing::backendNameToDisplayName)
                .toList();

        if (displayNames.isEmpty()) {
            return List.of("Unknown Activity");
        }

        List<String> ordered = new ArrayList<>(displayNames.size());
        for (String knownDisplay : DISPLAY_TO_BACKEND.keySet()) {
            for (String name : displayNames) {
                if (knownDisplay.equalsIgnoreCase(name)) {
                    ordered.add(knownDisplay);
                    break;
                }
            }
        }
        for (String name : displayNames) {
            boolean alreadyAdded = false;
            for (String existing : ordered) {
                if (existing.equalsIgnoreCase(name)) {
                    alreadyAdded = true;
                    break;
                }
            }
            if (!alreadyAdded) {
                ordered.add(name);
            }
        }

        return ordered;
    }

    public List<String> getRaidTags() {
        return getDisplayActivityNames(backing);
    }

    public String displayLabel() {
        String displayNames = String.join(", ", getDisplayActivityNames(backing));
        return worldOrRegionLabel(backing) + " · " + displayNames;
    }

    public String displayShortLabel() {
        List<String> shortNames = getDisplayActivityNames(backing).stream()
                .map(PartyListing::displayNameToBackendName)
                .map(name -> name == null ? "" : name.trim())
                .filter(name -> !name.isEmpty())
                .toList();
        return worldOrRegionLabel(backing) + " · "
                + (shortNames.isEmpty() ? "Unknown Activity" : String.join(", ", shortNames));
    }

    public PartyMember getLeader() {
        return members.stream().filter(m -> m.isLeader).findFirst().orElse(members.isEmpty() ? null : members.get(0));
    }

    public boolean isJoinable() {
        return status == PartyStatus.OPEN && joinPolicy == PartyJoinPolicy.OPEN;
    }

}
