package com.seqwawa.seq.model;

public record WarTowerUpdate(String territory, float health, long ehp, long dps, Stats stats) {
    public record Stats(long health, double defensePercent, long damageLow, long damageHigh, double attackSpeed) {}

    public WarTowerUpdate {
        territory = territory == null ? null : territory.trim();
        if (territory == null || territory.isEmpty()) {
            throw new IllegalArgumentException("A tower update requires a territory.");
        }
        if (!Float.isFinite(health) || health < 0.0f || health > 1.0f) {
            throw new IllegalArgumentException("Tower health must be finite and between 0 and 1.");
        }
        if (ehp < 0L || dps < 0L) {
            throw new IllegalArgumentException("Tower EHP and DPS must be nonnegative.");
        }
        if (stats == null) {
            throw new IllegalArgumentException("A tower update requires boss-bar stats.");
        }
    }
}
