package com.seqwawa.seq.model;

import java.util.Locale;

public record DiscordRank(String key, String label, int position) {

    public static final String PROGRESSION_CATEGORY = "progression_rank";

    public DiscordRank {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Discord rank key must not be blank");
        }
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("Discord rank label must not be blank");
        }
    }

    public String pillLabel() {
        return label.toUpperCase(Locale.ROOT);
    }
}
