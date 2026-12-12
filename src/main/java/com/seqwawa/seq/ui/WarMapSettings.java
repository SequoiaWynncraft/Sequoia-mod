package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import static com.seqwawa.seq.ui.WarPlannerDialogUi.*;
import static com.seqwawa.seq.ui.WarPingPicker.pingCandidates;

import com.seqwawa.seq.client.SeqClient;

final class WarMapSettings {

    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;

    static final int RESOURCE_FILL_ALPHA = 96;

    static boolean onlyMyWarQueuesEnabled() {
        return WarTerritoryQueueHudRenderer.onlyOwnedOrJoined(
                SeqClient.warQueueHudOnlyOwnedOrJoinedSetting);
    }

    static boolean resourceColorsEnabled() {
        return SeqClient.warPlannerResourceColorsSetting != null
                && SeqClient.warPlannerResourceColorsSetting.getValue();
    }

    static boolean warMapPlayersEnabled() {
        return SeqClient.warPlannerShowPlayersSetting == null
                || SeqClient.warPlannerShowPlayersSetting.getValue();
    }

    static boolean territoriesLocked() {
        return SeqClient.warPlannerLockTerritoriesSetting != null
                && SeqClient.warPlannerLockTerritoriesSetting.getValue();
    }
}
