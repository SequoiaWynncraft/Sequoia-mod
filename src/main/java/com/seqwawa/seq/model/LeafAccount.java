package com.seqwawa.seq.model;

import com.google.gson.annotations.SerializedName;

public record LeafAccount(long leaf, long xp, Level level) {

    public static final LeafAccount EMPTY = new LeafAccount(0, 0, new Level(1, 0, 0));

    public record Level(
            int number,
            @SerializedName("xp_into_level") long xpIntoLevel,
            @SerializedName("xp_for_next_level") long xpForNextLevel) {}

    public LeafAccount withLeaf(long balance) {
        return new LeafAccount(balance, xp, level);
    }

    public Level levelOrFirst() {
        return level == null ? EMPTY.level() : level;
    }
}
