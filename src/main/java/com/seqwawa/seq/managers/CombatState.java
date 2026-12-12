package com.seqwawa.seq.managers;

import net.fabricmc.loader.api.FabricLoader;

public final class CombatState {

    private static volatile boolean fighting;

    private CombatState() {}

    public static boolean inCombat() {
        return fighting;
    }

    public static void tick() {
        fighting = readFighting();
    }

    private static boolean readFighting() {
        if (FabricLoader.getInstance().isModLoaded("wynntils")) {
            try {
                if (WynntilsCombat.inRaidOrWar()) return true;
            } catch (Throwable unavailable) {
            }
        }
        return WynnPartyScoreboardReader.raidSidebarActive() || MinecraftWarWorldDetector.isWarInstance();
    }
}
