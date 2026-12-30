package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectionReportsTest {
    private static final String RAID = "guild_raid_announcement";

    @TempDir
    Path config;
    private ConnectionHarness harness;

    @BeforeEach
    void start() {
        harness = new ConnectionHarness(config);
    }

    @AfterEach
    void stop() {
        harness.close();
    }

    private void restart(long elapsed) {
        long now = harness.nowMs.get();
        harness.close();
        start();
        harness.nowMs.set(now + elapsed);
    }

    private void raid() {
        harness.connection().sendRaidAnnouncement(List.of("Sequoian", "Bravo"), "The Nameless Anomaly",
                2, 2048, 5.183, 220, Map.of("Bravo", 3), List.of("Sequoian", "Bravo", "Ally"), true,
                harness.nowMs.get() - 1_500);
    }

    private void tick(long ms) {
        harness.advance(ms);
        ConnectionManager.flushPendingOutbound();
        harness.settle();
    }

    @Test
    void aRestartKeepsTheOriginalTimeAndEvidenceAndSendsRaidsBeforeOtherReports() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        var cm = harness.connection();
        cm.sendGuildBankEvent("deposited", "Bravo", 1, "Potion", null, "Everyone", "Bravo deposited a Potion");
        cm.sendGuildMembershipEvent("invited", "Bravo", "NewMember");
        raid();

        restart(3_600_000);
        harness.connectAutomatically();
        var socket = harness.open();
        harness.signIn();
        tick(50);
        assertEquals(List.of("get_connected"), harness.sentTypes());
        harness.confirmMembership();
        JsonObject report = socket.lastSent(RAID);
        assertEquals("2026-11-18T13:23:18.500Z", report.get("completed_at").getAsString());
        assertTrue(report.get("completion_title").getAsBoolean());
        assertEquals(3, report.getAsJsonObject("gambit_counts").get("Bravo").getAsInt());
        assertEquals(3, report.getAsJsonArray("party_usernames").size());
        tick(50);
        tick(50);
        assertEquals(List.of("get_connected", RAID, "guild_bank_event", "guild_membership_event"),
                socket.sentTypes());

        restart(100);
        assertNull(harness.connectAsMember().lastSent(RAID));
        tick(50);
        assertEquals(List.of("get_connected"), harness.sentTypes());
    }

    @Test
    void storageRewardsGoLiveOnOlderServersButReplayOnlyWithReceipts() {
        var socket = harness.connectAsMember();
        Instant window = Instant.parse("2026-11-18T13:23:20Z");
        harness.connection().sendGuildStorageReward("Bravo", "Sequoian", "emeralds", 10, 1, window);
        harness.settle();
        assertEquals(10, socket.lastSent("guild_storage_reward").get("amount").getAsInt());
        harness.closeFromBackend(1006, "");
        harness.connection().sendGuildStorageReward("Bravo", "Sequoian", "emeralds", 20, 1, window);
        raid();

        restart(180_000);
        harness.connectAsMember();
        tick(50);
        assertEquals(List.of("get_connected", RAID), harness.sentTypes());

        restart(100);
        harness.connectAutomatically();
        var upgraded = harness.open();
        harness.receive("{\"type\":\"authenticated\",\"report_receipts_supported\":true}");
        harness.confirmMembership();
        assertEquals(20, upgraded.lastSent("guild_storage_reward").get("amount").getAsInt());
    }

    @Test
    void turningOffAnnouncementsBeforeReconnectDiscardsTheQueuedRaid() {
        var previous = SeqClient.raidAutoAnnounceSetting;
        try {
            SeqClient.raidAutoAnnounceSetting = new Setting.BooleanSetting("auto_announce", "raids", true);
            harness.connectAsMember();
            harness.closeFromBackend(1006, "");
            raid();
            assertTrue(Files.exists(config.resolve("reports.json")));
            SeqClient.raidAutoAnnounceSetting.setValue(false);

            restart(180_000);
            harness.connectAsMember();
            tick(50);
            assertNull(harness.socket().lastSent(RAID));

            SeqClient.raidAutoAnnounceSetting.setValue(true);
            restart(100);
            assertNull(harness.connectAsMember().lastSent(RAID));
        } finally {
            SeqClient.raidAutoAnnounceSetting = previous;
        }
    }

    @Test
    void aWriteInterruptedByDisconnectRetriesWithTheSameIdOnAnOlderServer() {
        var socket = harness.connectAsMember();
        socket.stallWrites = true;
        raid();
        JsonObject first = socket.lastSent(RAID);
        UUID.fromString(first.get("report_id").getAsString());
        tick(100);
        assertEquals(List.of("get_connected", RAID), socket.sentTypes());
        harness.closeFromBackend(1006, "");
        harness.advance(1_000);
        harness.open();
        harness.signIn();
        harness.confirmMembership();
        assertEquals(first, harness.socket().lastSent(RAID));
        tick(60_000);
        assertEquals(List.of("get_connected", RAID), harness.sentTypes());
    }

    @Test
    void anAcknowledgingServerCanLoseAReplyWithoutLosingOrChangingTheFact() {
        harness.connectAutomatically();
        var socket = harness.open();
        harness.receive("{\"type\":\"authenticated\",\"report_receipts_supported\":true}");
        harness.confirmMembership();
        raid();
        var first = socket.lastSent(RAID);
        harness.receive("{\"type\":\"report_recorded\",\"report_id\":\"" + UUID.randomUUID() + "\"}");
        tick(9_999);
        assertEquals(List.of("get_connected", RAID), socket.sentTypes());
        tick(1);
        assertEquals(List.of("get_connected", RAID, RAID), socket.sentTypes());
        assertEquals(first, socket.lastSent(RAID));
        harness.receive("{\"type\":\"report_recorded\",\"report_id\":" + first.get("report_id") + "}");
        restart(60_000);
        assertNull(harness.connectAsMember().lastSent(RAID));
    }

    @Test
    void reportsWaitForTheOriginalProfileAndConfirmedMembership() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        raid();
        restart(100);
        harness.game.profileId = UUID.randomUUID();
        harness.tokens.signedInProfile = harness.game.profileId;
        assertNull(harness.connectAsMember().lastSent(RAID));
        restart(100);
        harness.tokens.signedInProfile = UUID.randomUUID();
        assertNull(harness.connectAsMember().lastSent(RAID));
        restart(100);
        harness.connectAutomatically();
        harness.open();
        harness.signIn();
        harness.rejectMembership();
        raid();
        tick(100);
        assertNull(harness.socket().lastSent(RAID));
        restart(100);
        harness.connectAsMember();
        tick(100);
        assertEquals(List.of("get_connected", RAID), harness.sentTypes());
    }

    @Test
    void manualDisconnectSignOutAndOtherServersDoNotCollectReports() {
        harness.connectAsMember();
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;
        raid();
        harness.scope = WynncraftServerPolicy.Scope.MAIN;
        harness.connection().disconnectManually();
        raid();
        restart(100);
        harness.connectAsMember();
        harness.signOut();
        raid();
        restart(100);
        assertNull(harness.connectAsMember().lastSent(RAID));
    }

    @Test
    void anExpiredRaidIsDiscardedEvenIfTheGameStayedOpen() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        raid();
        harness.advance(7_200_001);
        harness.open();
        harness.signIn();
        harness.confirmMembership();
        assertNull(harness.socket().lastSent(RAID));
        assertFalse(Files.exists(config.resolve("reports.json")));
    }

    @Test
    void aFullQueueDropsOlderBankReportsBeforeRaids() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        raid();
        for (int i = 0; i < 128; i++) {
            harness.connection().sendGuildBankEvent("deposited", "Bravo", i + 1, "Potion", null, "Everyone", "Deposit");
        }
        restart(100);
        var socket = harness.connectAsMember();
        assertEquals(List.of("get_connected", RAID), socket.sentTypes());
        tick(50);
        assertEquals(2, socket.lastSent("guild_bank_event").get("quantity").getAsInt());
    }

    @Test
    void theQueueCannotReplayCommandsOrChatFromDisk() throws Exception {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        raid();
        Path file = config.resolve("reports.json");
        Files.writeString(file, Files.readString(file).replace("GUILD_RAID_ANNOUNCEMENT", "GUILD_CHAT"));
        restart(100);
        assertEquals(List.of("get_connected"), harness.connectAsMember().sentTypes());
    }
}
