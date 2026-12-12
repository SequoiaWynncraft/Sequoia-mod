package com.seqwawa.seq.ui;

import com.seqwawa.seq.managers.LeafQuestService.Reroll;
import com.seqwawa.seq.model.LeafQuests.Quest;

final class QuestRerolls {

    static final long ARM_MS = 4_000;
    static final long NOTICE_MS = 5_000;

    private String armed;
    private Long armedCost;
    private long armedUntil;
    private String noticeSlot;
    private String notice;
    private long noticeUntil;

    QuestCard.RerollLook look(Quest quest, boolean hovered, String rerolling, long now) {
        if (quest == null || !quest.rerollable()) return null;
        if (quest.id().equals(rerolling)) return QuestCard.RerollLook.PENDING;
        if (isArmed(quest, now)) return QuestCard.RerollLook.ARMED;
        return hovered ? QuestCard.RerollLook.HOVERED : QuestCard.RerollLook.IDLE;
    }

    boolean press(Quest quest, String rerolling, long now) {
        if (rerolling != null || quest == null || !quest.rerollable()) return false;
        notice = null;
        if (isArmed(quest, now)) {
            armed = null;
            return true;
        }
        armed = quest.id();
        armedCost = quest.rerollLeaf();
        armedUntil = now + ARM_MS;
        return false;
    }

    private boolean isArmed(Quest quest, long now) {
        return quest.id().equals(armed) && quest.rerollLeaf().equals(armedCost) && now < armedUntil;
    }

    void finished(Quest quest, Reroll outcome, long now) {
        String said = switch (outcome) {
            case DONE -> null;
            case NOT_ENOUGH_LEAF -> "Not enough Leaf";
            case CHANGED -> "That quest changed";
            case COST_CHANGED -> "The cost changed";
            case BUSY -> "Another is rerolling";
            case FAILED -> "Couldn't reroll";
        };
        noticeSlot = quest.slot();
        notice = said;
        noticeUntil = now + NOTICE_MS;
    }

    String notice(String slot, long now) {
        return notice != null && slot != null && slot.equals(noticeSlot) && now < noticeUntil ? notice : null;
    }
}
