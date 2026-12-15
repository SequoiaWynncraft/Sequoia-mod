package com.seqwawa.seq.managers;

import com.seqwawa.seq.model.Member;
import com.seqwawa.seq.model.PartyRole;
import com.seqwawa.seq.model.ReservedSlot;
import com.seqwawa.seq.utils.PlayerNameCache;
import com.seqwawa.seq.utils.WynnClassCache;
import java.util.function.Function;

public class PartyMember {

    private static final String RESERVED_LABEL = "<RESERVED>";

    private final String fixedName;
    private final String backendClassIcon;
    public final boolean isLeader;
    public final boolean isReserved;
    public final boolean isObserved;
    public final String role;
    public final String playerUUID;

    public PartyMember(Member member, String leaderUUID) {
        this.playerUUID = member.playerUUID();
        this.fixedName = null;
        this.isLeader = member.playerUUID().equals(leaderUUID);
        this.isReserved = false;
        this.isObserved = false;

        this.role = formatRole(member.role());

        this.backendClassIcon = WynnClassCache.toAssetKey(member.classType());
    }

    private PartyMember(ReservedSlot reservedSlot) {
        this.playerUUID = reservedSlot != null ? reservedSlot.playerUUID() : null;
        this.isLeader = false;
        this.isObserved = reservedSlot != null && reservedSlot.isObservedWynnMember();
        this.isReserved = !isObserved;
        this.fixedName = isObserved ? reservedSlot.observedUsername()
                : playerUUID == null || playerUUID.isBlank() ? RESERVED_LABEL : null;
        this.role = formatRole(reservedSlot != null ? reservedSlot.role() : null);
        this.backendClassIcon = null;
    }

    public static PartyMember reserved(ReservedSlot reservedSlot) {
        return new PartyMember(reservedSlot);
    }

    public boolean isUnassigned() {
        return isReserved && (playerUUID == null || playerUUID.isBlank());
    }

    public String classIconKey() {
        return classIconKey(WynnClassCache::resolve);
    }

    String classIconKey(Function<String, String> localClassResolver) {
        if (isReserved) return null;
        String localClass = playerUUID == null ? null : localClassResolver.apply(playerUUID);
        return localClass != null ? localClass : backendClassIcon;
    }

    public String displayName() {
        return displayName(PlayerNameCache::resolve);
    }

    String displayName(Function<String, String> resolve) {
        return fixedName != null ? fixedName : resolve.apply(playerUUID);
    }

    static String formatRole(PartyRole partyRole) {
        if (partyRole == null)
            return "DPS";
        return switch (partyRole) {
            case DPS -> "DPS";
            case HEALER -> "Healer";
            case TANK -> "Tank";
            case OTHER -> "Other";
        };
    }
}
