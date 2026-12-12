package com.seqwawa.seq.model;

import com.google.gson.annotations.SerializedName;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record LeafQuests(
        Daily daily,
        Timed timed,
        List<Quest> quests,
        @SerializedName("recently_completed") List<Quest> recentlyCompleted) {

    public static final LeafQuests EMPTY = new LeafQuests(new Daily(0, 0, null), null, List.of(), List.of());

    public static final String DAILY = "daily";
    public static final String WEEKLY = "weekly";
    public static final String TIMED = "timed";

    public record Daily(
            int charges,
            @SerializedName("charge_cap") int chargeCap,
            @SerializedName("next_charge_at") Instant nextChargeAt) {}

    public record Timed(@SerializedName("ends_at") Instant endsAt, @SerializedName("next_at") Instant nextAt) {}

    public record Objective(String type, String raid) {}

    public record Reward(long leaf, long xp) {}

    public record Goal(String type, String raid, String title, long progress, long target) {

        public boolean met() {
            return target > 0 && progress >= target;
        }
    }

    public record Quest(
            String id,
            String slot,
            String title,
            Objective objective,
            long progress,
            long target,
            List<Goal> goals,
            Reward reward,
            @SerializedName("started_at") Instant startedAt,
            @SerializedName("expires_at") Instant expiresAt,
            @SerializedName("completed_at") Instant completedAt,
            @SerializedName("reroll_leaf") Long rerollLeaf) {

        public boolean completed() {
            return completedAt != null;
        }

        public boolean rerollable() {
            return rerollLeaf != null && rerollLeaf >= 0 && !completed() && id != null;
        }

        public List<Goal> goalsOrObjective() {
            List<Goal> listed = goals == null ? List.of() : goals.stream().filter(Objects::nonNull).toList();
            if (!listed.isEmpty()) return listed;
            return List.of(new Goal(objective == null ? null : objective.type(),
                    objective == null ? null : objective.raid(), title, progress, target));
        }
    }

    public record Rerolled(long leaf, long spent, Quest quest) {}

    public LeafQuests withQuest(Quest quest) {
        List<Quest> current = quests == null ? List.of() : quests;
        List<Quest> changed = new java.util.ArrayList<>(current.size() + 1);
        boolean placed = false;
        for (Quest each : current) {
            if (each != null && quest.slot().equals(each.slot())) {
                changed.add(quest);
                placed = true;
            } else {
                changed.add(each);
            }
        }
        if (!placed) changed.add(quest);
        return new LeafQuests(daily, timed, List.copyOf(changed), recentlyCompleted);
    }

    public Quest quest(String slot) {
        if (quests == null) return null;
        for (Quest quest : quests) {
            if (quest != null && slot.equals(quest.slot())) return quest;
        }
        return null;
    }

    public Daily dailyOrEmpty() {
        return daily == null ? EMPTY.daily() : daily;
    }
}
