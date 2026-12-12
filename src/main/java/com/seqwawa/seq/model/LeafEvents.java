package com.seqwawa.seq.model;

import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class LeafEvents {

    public static final LeafEvents EMPTY = of(List.of());

    public record Event(long id, String type, @SerializedName("created_at") Instant createdAt, JsonObject data) {}

    private final List<Event> events;

    private LeafEvents(List<Event> events) {
        this.events = events;
    }

    public static LeafEvents of(Collection<Event> events) {
        return new LeafEvents(events == null ? List.of() : new ArrayList<>(events));
    }

    public List<Event> newestFirst() {
        if (events == null) return List.of();
        return events.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingLong(Event::id).reversed())
                .toList();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LeafEvents that && newestFirst().equals(that.newestFirst());
    }

    @Override
    public int hashCode() {
        return newestFirst().hashCode();
    }

    @Override
    public String toString() {
        return "LeafEvents" + newestFirst();
    }
}
