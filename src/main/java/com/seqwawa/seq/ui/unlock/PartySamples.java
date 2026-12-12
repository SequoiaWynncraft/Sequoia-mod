package com.seqwawa.seq.ui.unlock;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.Activity;
import com.seqwawa.seq.model.Listing;
import com.seqwawa.seq.model.Member;
import com.seqwawa.seq.model.PartyJoinPolicy;
import com.seqwawa.seq.model.PartyRegion;
import com.seqwawa.seq.model.PartyRole;
import com.seqwawa.seq.model.PartyStatus;
import com.seqwawa.seq.model.ReservedSlot;
import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.utils.PlayerNameCache;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;

public final class PartySamples {
    private PartySamples() {}

    public static void show() {
        var partyFinder = SeqClient.getPartyFinderManager();
        String me = Minecraft.getInstance().player.getUUID().toString();
        Instant at = Instant.parse("2026-11-19T00:00:00Z");
        String healer = "00000000-0000-4000-8000-000000000100";
        PlayerNameCache.put(healer, "Willowmere");
        partyFinder.handlePartyFinderUpdate("UPDATED", new Listing(40,
                List.of(new Activity(0, "NOTG", 4), new Activity(1, "TNA", 4)), null, me, PartyRegion.EU, null,
                PartyStatus.OPEN, null, null,
                List.of(new Member(me, PartyRole.TANK, WynnClassType.WARRIOR, at),
                        new Member(healer, PartyRole.HEALER, WynnClassType.SHAMAN, at)),
                List.of(new ReservedSlot(null, PartyRole.DPS, at)), at, PartyJoinPolicy.OPEN));
        String[] raids = {"NOTG", "TNA", "TCC", "NOL", "TWP", "ANNI"};
        WynnClassType[] classes = WynnClassType.values();
        for (int i = 1; i <= 9; i++) {
            String leader = String.format(Locale.ROOT, "00000000-0000-4000-8000-0000000000%02d", i);
            PlayerNameCache.put(leader, "Leader" + i);
            partyFinder.handlePartyFinderUpdate("UPDATED", new Listing(40 + i,
                    List.of(new Activity(i % raids.length, raids[i % raids.length], 4)), null, leader, PartyRegion.NA,
                    null, i % 3 == 0 ? PartyStatus.CLOSED : PartyStatus.OPEN, null, null,
                    List.of(new Member(leader, PartyRole.DPS, classes[i % classes.length], at)), List.of(), at,
                    i % 4 == 0 ? PartyJoinPolicy.INVITE_ONLY : PartyJoinPolicy.OPEN));
        }
        partyFinder.setExpanded(40, true);
        partyFinder.setExpanded(41, true);
    }
}
