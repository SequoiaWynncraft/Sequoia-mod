package com.seqwawa.seq.ui;

import com.seqwawa.seq.managers.WarPlannerManager;
import com.seqwawa.seq.model.war.WarPlannerDrafts.ZoneCategoryDraft;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.ZoneCategory;
import java.util.concurrent.CompletableFuture;

final class WarZoneCategoryEditorScreen extends WarPlannerTextEditor {
    private final ZoneCategory original;

    WarZoneCategoryEditorScreen(WarPlannerScreen parent, ZoneCategory original) {
        super(parent, Field.CATEGORY, original == null ? "New zone category" : "Rename zone category",
                original == null ? "New category" : original.name());
        this.original = original;
    }

    @Override
    CompletableFuture<WarPlannerManager.ActionResult> submit(WarPlannerManager manager, String value) {
        var draft = new ZoneCategoryDraft(value, original == null ? null : original.version());
        return manager.saveZoneCategory(original == null ? null : original.id(), draft);
    }
}
