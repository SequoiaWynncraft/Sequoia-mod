package com.seqwawa.seq.model;

import com.seqwawa.seq.utils.ColorRamp;

public record RankPresentation(DiscordRank rank, ColorRamp roleColors, ColorRamp individualColors) {

    public RankPresentation {
        if (rank == null) {
            throw new IllegalArgumentException("Rank presentation requires a rank");
        }
        roleColors = roleColors == null ? ColorRamp.empty() : roleColors;
        individualColors = individualColors == null ? ColorRamp.empty() : individualColors;
    }

    public RankPresentation(DiscordRank rank, ColorRamp roleColors) {
        this(rank, roleColors, ColorRamp.empty());
    }

    public ColorRamp colors() {
        return individualColors.isEmpty() ? roleColors : individualColors;
    }

    public String pillLabel() {
        return rank.pillLabel();
    }

    public String label() {
        return rank.label();
    }
}
