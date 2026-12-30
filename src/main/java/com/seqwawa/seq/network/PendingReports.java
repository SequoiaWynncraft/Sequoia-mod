package com.seqwawa.seq.network;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.seqwawa.seq.client.SeqClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

final class PendingReports {
    private static final Gson GSON = new Gson();
    private static final int LIMIT = 128;
    private static final long MAX_AGE = Duration.ofHours(2).toMillis();

    record Report(UUID id, UUID account, long observed, OutboundMessageType type, JsonObject payload) {
        boolean raid() {
            return type == OutboundMessageType.GUILD_RAID_ANNOUNCEMENT;
        }

        JsonObject frame() {
            JsonObject frame = payload.deepCopy();
            frame.addProperty("type", type.wireName());
            frame.addProperty("report_id", id.toString());
            frame.addProperty(raid() ? "completed_at" : "observed_at", Instant.ofEpochMilli(observed).toString());
            return frame;
        }

        void log(String outcome) {
            SeqClient.LOGGER.info("[WebSocket] Guild report {} type={}", outcome, type.wireName());
        }

        boolean expired(long now) {
            if (observed >= now - MAX_AGE && observed <= now) return false;
            log("expired");
            return true;
        }

        boolean valid(long now) {
            if (id == null || account == null || payload == null || type == null
                    || expired(now) || payload.toString().length() > 4096) return false;
            return switch (type) {
                case GUILD_RAID_ANNOUNCEMENT, GUILD_BANK_EVENT, GUILD_STORAGE_REWARD, GUILD_MEMBERSHIP_EVENT -> true;
                default -> false;
            };
        }
    }

    private final Map<UUID, Report> reports = new LinkedHashMap<>();
    private final Path file;
    private final Clock clock;

    PendingReports(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
        if (!Files.exists(file)) return;
        try {
            if (Files.size(file) > 2_097_152) throw new IOException();
            Report[] saved = GSON.fromJson(Files.readString(file), Report[].class);
            for (Report report : saved) {
                if (report != null && report.valid(clock.millis()) && reports.size() < LIMIT) {
                    reports.putIfAbsent(report.id(), report);
                }
            }
            if (reports.size() != saved.length) save();
        } catch (IOException | RuntimeException failure) {
            SeqClient.LOGGER.warn("[WebSocket] Could not read pending guild reports");
        }
    }

    Report add(UUID account, OutboundMessageType type, JsonObject payload, long observed) {
        Report report = new Report(UUID.randomUUID(), account, observed, type, payload);
        if (!report.valid(clock.millis())) return null;
        long now = clock.millis();
        reports.values().removeIf(r -> r.expired(now));
        if (reports.size() >= LIMIT) {
            Report oldest = reports.values().stream().filter(r -> !r.raid()).findFirst().orElse(null);
            if (oldest == null) oldest = report.raid() ? reports.values().iterator().next() : report;
            oldest.log("dropped for space");
            if (oldest == report) return null;
            reports.remove(oldest.id());
        }
        reports.put(report.id(), report);
        save();
        return report;
    }

    Report next(UUID account, Predicate<Report> eligible) {
        if (reports.isEmpty()) return null;
        long now = clock.millis();
        if (reports.values().removeIf(r -> r.expired(now))) save();
        Report first = null;
        for (Report report : reports.values()) {
            if (!report.account().equals(account) || !eligible.test(report)) continue;
            if (report.raid()) return report;
            if (first == null) first = report;
        }
        return first;
    }

    void discardRaids(UUID account) {
        if (reports.values().removeIf(r -> r.raid() && r.account().equals(account))) save();
    }

    boolean contains(UUID id) {
        return reports.containsKey(id);
    }

    void remove(UUID id) {
        if (reports.remove(id) != null) save();
    }

    private void save() {
        try {
            if (reports.isEmpty()) {
                Files.deleteIfExists(file);
                return;
            }
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "guild-reports-", ".tmp");
            try {
                Files.writeString(temp, GSON.toJson(reports.values()));
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException failure) {
            SeqClient.LOGGER.warn("[WebSocket] Could not save pending guild reports");
        }
    }
}
