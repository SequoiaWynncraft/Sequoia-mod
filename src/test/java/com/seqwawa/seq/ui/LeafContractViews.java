package com.seqwawa.seq.ui;

import com.seqwawa.seq.model.LeafEvents;
import java.util.List;

public final class LeafContractViews {

    private LeafContractViews() {}

    public static Object firstRecentRow(LeafEvents events) {
        List<RecentLeaf.Row> rows = RecentLeaf.rows(events, RecentLeaf.SHOWN);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public static Object recentRow(LeafEvents.Event event) {
        return RecentLeaf.row(event);
    }
}
