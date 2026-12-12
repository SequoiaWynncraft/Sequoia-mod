package com.seqwawa.seq.managers;

import com.wynntils.core.components.Models;

final class WynntilsCombat {

    private WynntilsCombat() {}

    static boolean inRaidOrWar() {
        return Models.Raid.getCurrentRaid() != null || Models.War.isWarActive();
    }
}
