package com.seqwawa.seq.integrations;

import com.wynntils.models.gear.type.GearTier;

final class WynntilsGearColor {
    private WynntilsGearColor() {}

    static Integer rgb(GearTier tier) {
        return tier.getChatFormatting().getColor();
    }
}
