package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.managers.RaidTracker.ParsedRaidCompletion;
import com.seqwawa.seq.managers.RaidTracker.ResolvedRaidCompletion;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

final class RaidEvidence {
    private static final long TITLE_WINDOW_MS = 2_000;

    record Reporter(long sessionId, String authenticatedPlayer) {}

    record Report(ParsedRaidCompletion announcement, List<String> party, Map<String, Integer> gambits, boolean title, long observedMs) {}

    private record Pending(Report report, Reporter owner, TickQueue.Timer timer) {}

    private final TickQueue ticks;
    private final LongSupplier clock;
    private final Supplier<Reporter> reporter;
    private final Consumer<Report> send;
    private Reporter titleOwner;
    private long titleUntil;
    private ParsedRaidCompletion lastLocal;
    private long localUntil;
    private Pending pending;

    RaidEvidence(TickQueue ticks, LongSupplier clock, Supplier<Reporter> reporter, Consumer<Report> send) {
        this.ticks = ticks;
        this.clock = clock;
        this.reporter = reporter;
        this.send = send;
    }

    boolean announce(ParsedRaidCompletion announcement, ResolvedRaidCompletion resolved) {
        long now = clock.getAsLong();
        Reporter current = reporter.get();
        if (!resolved.localCompletion()) {
            if (current != null) {
                send.accept(new Report(announcement, null, Map.of(), false, now));
            }
            return true;
        }

        if (announcement.equals(lastLocal) && now <= localUntil) return false;
        flush(false);
        lastLocal = announcement;
        localUntil = now + TITLE_WINDOW_MS;
        boolean sawTitle = current != null && current.equals(titleOwner) && now <= titleUntil;
        titleOwner = null;
        if (current == null) return true;
        if (!RaidTracker.isLocalCompletion(announcement.partyMembers(), current.authenticatedPlayer())) {
            send.accept(new Report(announcement, null, Map.of(), false, now));
            return true;
        }

        List<String> party = announcement.partyMembers().stream()
                .allMatch(name -> resolved.partyMembers().stream().anyMatch(name::equalsIgnoreCase))
                ? resolved.partyMembers() : announcement.partyMembers();
        boolean active = RaidPartySnapshotTracker.inRaidWith(announcement.partyMembers());
        Report report = new Report(announcement, party, RaidGambitRosterTracker.snapshotForParty(party), active && sawTitle, now);
        if (!active || sawTitle) {
            send.accept(report);
        } else {
            pending = new Pending(report, current, ticks.after(TITLE_WINDOW_MS, () -> flush(false)));
        }
        return true;
    }

    void completed() {
        long now = clock.getAsLong();
        if (pending != null) {
            flush(now <= localUntil);
            return;
        }
        Reporter current = reporter.get();
        if (current != null && current.authenticatedPlayer() != null
                && RaidPartySnapshotTracker.inRaidWith(List.of(current.authenticatedPlayer()))) {
            titleOwner = current;
            titleUntil = now + TITLE_WINDOW_MS;
        }
    }

    void reset() {
        titleOwner = null;
        lastLocal = null;
        flush(false);
    }

    private void flush(boolean title) {
        if (pending == null) return;
        Pending ready = pending;
        pending = null;
        ready.timer().cancel();
        if (ready.owner().equals(reporter.get())) {
            Report report = ready.report();
            send.accept(new Report(report.announcement(), report.party(), report.gambits(), title, report.observedMs()));
        }
    }
}
