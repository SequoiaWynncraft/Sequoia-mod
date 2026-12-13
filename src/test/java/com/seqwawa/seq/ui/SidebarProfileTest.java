package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seqwawa.seq.managers.LeafQuestService.State;
import com.seqwawa.seq.model.SeqBadgeTier;
import org.junit.jupiter.api.Test;

class SidebarProfileTest {

    @Test
    void theBalanceIsShortenedOnlyWhenItWouldNotFit() {
        java.util.function.Function<String, Float> width = text -> text.length() * 6f + 11;

        assertEquals("12,480", SidebarProfile.balanceText(12_480, 60, width));
        assertEquals("1.2M", SidebarProfile.balanceText(1_234_567, 60, width));
    }

    @Test
    void saysWhyThereIsNoBalanceYet() {
        assertEquals("Connect for Leaf", SidebarProfile.leafStatus(State.LOADING, false));
        assertEquals("Loading Leaf...", SidebarProfile.leafStatus(State.LOADING, true));
        assertEquals("Leaf is for members", SidebarProfile.leafStatus(State.NOT_MEMBER, true));
        assertEquals("Leaf is unavailable", SidebarProfile.leafStatus(State.UNAVAILABLE, true));
    }

    @Test
    void findsTheInsigniaArtTheBadgesAreLoadedUnder() {
        assertEquals("badge:insignia_gold", SidebarProfile.insigniaKey(SeqBadgeTier.GOLD));
    }

    @Test
    void aLongRankStopsShortOfTheStaleMark() {
        assertEquals(80f, SidebarProfile.rankRoom(80, 0, 2), "the whole row while the balance is fresh");
        assertEquals(80f - 6 - 2, SidebarProfile.rankRoom(80, 6, 2), "the mark and an art pixel before it");
    }
}
