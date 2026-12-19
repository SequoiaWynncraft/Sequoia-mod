package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.seqwawa.seq.model.ChatItemPreview;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.GuildWarSubmission;
import com.seqwawa.seq.model.WarStatusUpdate;
import com.seqwawa.seq.model.WarTowerUpdate;
import com.seqwawa.seq.model.WynnClassType;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectionManagerTest {

    @Test
    void delayedGuildChatIsDroppedWhenItsSessionExpiresBeforeDelivery() {
        var received = new java.util.ArrayList<ConnectionManager.GuildChatMessage>();
        var currentSession = new AtomicBoolean(true);
        var payload = JsonParser.parseString(
                "{\"username\":\"Sender\",\"message\":\"hello\",\"should_be_displayed\":true}").getAsJsonObject();
        ConnectionManager.listen(ConnectionManager.Inbound.GUILD_CHAT, received::add);
        try {
            Runnable delivery = ConnectionManager.guildChatDelivery(payload, currentSession::get, () -> {
                throw new AssertionError("Expired sessions must be rejected before reading queue state");
            });
            currentSession.set(false);
            delivery.run();
            assertTrue(received.isEmpty());
        } finally {
            ConnectionManager.resetForTest();
        }
    }

    @Test
    void delayedGuildChatUsesQueueStateAtDeliveryForTheCurrentSession() {
        var received = new java.util.ArrayList<ConnectionManager.GuildChatMessage>();
        var inQueue = new AtomicBoolean(false);
        var payload = JsonParser.parseString(
                "{\"username\":\"Sender\",\"message\":\"hello\",\"should_be_displayed\":false}").getAsJsonObject();
        ConnectionManager.listen(ConnectionManager.Inbound.GUILD_CHAT, received::add);
        try {
            Runnable delivery = ConnectionManager.guildChatDelivery(payload, () -> true, inQueue::get);
            assertTrue(received.isEmpty());
            inQueue.set(true);
            delivery.run();
            assertEquals(List.of(new ConnectionManager.GuildChatMessage("Sender", null, "hello")), received);
        } finally {
            ConnectionManager.resetForTest();
        }
    }

    private static void dispatchGuildChat(String payload, boolean inQueue) {
        ConnectionManager.dispatchGuildChat(JsonParser.parseString(payload).getAsJsonObject(), inQueue);
    }

    @Test
    void queuePayloadRequestsDisplayAndRetainsExistingValidation() {
        var payload = ConnectionManager.buildGuildChatPayload(
                "Sender", null, " hello ", "https://mc-heads.net/avatar/Sender/128", List.of(), true);
        assertTrue(payload.getAsJsonPrimitive("should_be_displayed").isBoolean());
        assertTrue(payload.get("should_be_displayed").getAsBoolean());
        assertEquals("Sender", payload.get("username").getAsString());
        assertEquals("hello", payload.get("message").getAsString());
        assertEquals("https://mc-heads.net/avatar/Sender/128", payload.get("avatar_url").getAsString());
        assertFalse(payload.has("nickname"));
        assertFalse(payload.has("item_previews"));
        assertEquals(400, ConnectionManager.buildGuildChatPayload(
                "Sender", null, "x".repeat(400), null, List.of(), true).get("message").getAsString().length());
        assertThrows(IllegalArgumentException.class, () -> ConnectionManager.buildGuildChatPayload(
                "Sender", null, "x".repeat(401), null, List.of(), true));
        assertThrows(IllegalArgumentException.class, () -> ConnectionManager.buildGuildChatPayload(
                "Sender", null, " ", null, List.of(), true));
    }

    @Test
    void queueDispatchIgnoresDisplayFlagButStillRequiresValidMessageFields() {
        var received = new java.util.ArrayList<ConnectionManager.GuildChatMessage>();
        ConnectionManager.listen(ConnectionManager.Inbound.GUILD_CHAT, received::add);
        try {
            for (String flag : List.of("true", "false", "null", "\"true\"", "1", "{}", "[]")) {
                String payload = "{\"username\":\"Sender\",\"message\":\"hello\",\"should_be_displayed\":" + flag + "}";
                received.clear();
                dispatchGuildChat(payload, true);
                assertEquals(List.of(new ConnectionManager.GuildChatMessage("Sender", null, "hello")), received, flag);
                received.clear();
                dispatchGuildChat(payload, false);
                assertEquals("true".equals(flag) ? 1 : 0, received.size(), flag);
            }
            received.clear();
            dispatchGuildChat("{\"username\":\"Sender\",\"message\":\"hello\"}", false);
            assertTrue(received.isEmpty());
            dispatchGuildChat("{\"username\":\"Sender\",\"message\":\"hello\"}", true);
            assertEquals(1, received.size());
            received.clear();
            for (String payload : List.of("{}", "{\"username\":true,\"message\":\"hello\"}",
                    "{\"username\":\"Sender\",\"message\":null}", "{\"username\":\"Sender\",\"message\":1}")) {
                dispatchGuildChat(payload, true);
            }
            assertTrue(received.isEmpty());
        } finally {
            ConnectionManager.resetForTest();
        }
    }

    @Test
    void outgoingGuildChatRequestsNoDisplayAndPreservesFields() {
        var payload = ConnectionManager.buildGuildChatPayload("Sender", "Nickname", "hello", "https://example.com", List.of());
        assertTrue(payload.getAsJsonPrimitive("should_be_displayed").isBoolean());
        assertFalse(payload.get("should_be_displayed").getAsBoolean());
        assertEquals("Sender", payload.get("username").getAsString());
        assertEquals("Nickname", payload.get("nickname").getAsString());
        assertEquals("hello", payload.get("message").getAsString());
        assertEquals("https://example.com", payload.get("avatar_url").getAsString());
    }

    @Test
    void guildChatOnlyDispatchesExplicitTrueAndValidStrings() {
        var received = new java.util.ArrayList<ConnectionManager.GuildChatMessage>();
        ConnectionManager.listen(ConnectionManager.Inbound.GUILD_CHAT, received::add);
        try {
            for (String flag : List.of("false", "null", "\"true\"", "1", "{}", "[]")) {
                dispatchGuildChat("{\"type\":\"guild_chat\",\"should_be_displayed\":" + flag + "}", false);
            }
            dispatchGuildChat("{\"type\":\"guild_chat\"}", false);
            for (String fields : List.of("", ",\"username\":true,\"message\":\"hello\"", ",\"username\":\"Sender\",\"message\":null")) {
                dispatchGuildChat("{\"type\":\"guild_chat\",\"should_be_displayed\":true" + fields + "}", false);
            }
            assertTrue(received.isEmpty());
            String echo = "{\"type\":\"guild_chat\",\"should_be_displayed\":true,\"username\":\"Sender\",\"message\":\"hello\"}";
            dispatchGuildChat(echo, false);
            dispatchGuildChat(echo, false);
            dispatchGuildChat("{\"type\":\"guild_chat\",\"should_be_displayed\":true,\"username\":\"Other\",\"nickname\":\"Nick\",\"message\":\"hi\"}", false);
            assertEquals(List.of(new ConnectionManager.GuildChatMessage("Sender", null, "hello"),
                    new ConnectionManager.GuildChatMessage("Sender", null, "hello"),
                    new ConnectionManager.GuildChatMessage("Other", "Nick", "hi")), received);
        } finally {
            ConnectionManager.resetForTest();
        }
    }

    @Test
    void itemPreviewPayloadIncludesV3Sections() {
        var sections = List.of(
                new ChatItemPreview.Section("Mount Stats", List.of("Speed: 12/20", "Jump Height: 4/8")),
                new ChatItemPreview.Section("Major ID: Hawkeye", List.of("Arrow Storm fires five arrows.")));
        var preview = new ChatItemPreview(
                "Gale's Force",
                "Mythic • Bow • Lv. 95",
                0xAA00AA,
                List.of("3 rerolls"),
                List.of("+26% Walk Speed"),
                List.of(),
                null,
                sections);

        var payload = ConnectionManager.itemPreviewArray(List.of(preview)).get(0).getAsJsonObject();

        assertEquals(2, payload.getAsJsonArray("sections").size());
        assertEquals("Mount Stats", payload.getAsJsonArray("sections").get(0).getAsJsonObject()
                .get("title")
                .getAsString());
        assertEquals("Jump Height: 4/8", payload.getAsJsonArray("sections")
                .get(0)
                .getAsJsonObject()
                .getAsJsonArray("lines")
                .get(1)
                .getAsString());
    }

    @Test
    void raidAnnouncementIncludesObservedPartyGambitCounts() {
        var payload = ConnectionManager.buildRaidAnnouncementPayload(
                List.of("Reporter"),
                "The Nameless Anomaly",
                2,
                2048,
                10.367,
                220,
                Map.of("Reporter", 0, "PartyMember", 3),
                List.of("Reporter", "PartyMember"),
                true);

        assertEquals(1, payload.getAsJsonArray("usernames").size());
        assertEquals("Reporter", payload.getAsJsonArray("usernames").get(0).getAsString());
        assertEquals("PartyMember", payload.getAsJsonArray("party_usernames").get(1).getAsString());
        assertTrue(payload.get("completion_title").getAsBoolean());

        assertEquals(0, payload.getAsJsonObject("gambit_counts").get("Reporter").getAsInt());
        assertEquals(3, payload.getAsJsonObject("gambit_counts").get("PartyMember").getAsInt());
        assertFalse(payload.has("gambit_count"));
    }

    @Test
    void raidAnnouncementOmitsUnavailablePartyGambitCounts() {
        var payload = ConnectionManager.buildRaidAnnouncementPayload(
                List.of("Reporter"), "The Nameless Anomaly", 2, 2048, 10.367, 220, Map.of(), List.of("Reporter"), false);

        assertFalse(payload.get("completion_title").getAsBoolean());
        assertFalse(payload.has("gambit_counts"));
    }

    @Test
    void raidObserverOmitsAllParticipantFields() {
        var payload = ConnectionManager.buildRaidAnnouncementPayload(
                List.of("Raider"), "The Nameless Anomaly", 2, 2048, 10.367, 220, Map.of("Raider", 1), null, true);

        assertFalse(payload.has("party_usernames"));
        assertFalse(payload.has("completion_title"));
        assertFalse(payload.has("gambit_counts"));
    }

    @Test
    void partySyncSnapshotPayloadIsBoundToListing() {
        var payload = ConnectionManager.buildPartySyncSnapshotPayload(
                1204L, true, "Leader", List.of("Leader", "Guest"));

        assertEquals(1204L, payload.get("listing_id").getAsLong());
        assertTrue(payload.get("active").getAsBoolean());
        assertEquals("Leader", payload.get("leader_username").getAsString());
        assertEquals(2, payload.getAsJsonArray("member_usernames").size());
    }

    @Test
    void guildMembershipEventPayloadIdentifiesActionActorAndTarget() {
        var payload = ConnectionManager.buildGuildMembershipEventPayload("uninvited", "GaztheCat", "NewMember");

        assertEquals("uninvited", payload.get("action").getAsString());
        assertEquals("GaztheCat", payload.get("actor").getAsString());
        assertEquals("NewMember", payload.get("target").getAsString());
    }

    @Test
    void websocketHandshakeUsesBearerTokenHeader() {
        Map<String, String> headers = ConnectionManager.buildHandshakeHeaders("abc123", "0.1.3");

        assertEquals(2, headers.size());
        assertEquals("Bearer abc123", headers.get("Authorization"));
        assertEquals("0.1.3", headers.get(ClientVersion.MOD_VERSION_HEADER));
    }

    @Test
    void blankTokenProducesNoHandshakeHeaders() {
        Map<String, String> headers = ConnectionManager.buildHandshakeHeaders("   ", "0.1.3");

        assertEquals(1, headers.size());
        assertEquals("0.1.3", headers.get(ClientVersion.MOD_VERSION_HEADER));
    }

    @Test
    void treasuryOnlyConnectionIsSelectedOnlyForCinfrascitizen() {
        assertTrue(ConnectionManager.shouldUseTreasuryOnlyConnection("cinfrascitizen"));
        assertTrue(ConnectionManager.shouldUseTreasuryOnlyConnection("CinfrasCitizen"));
        assertFalse(ConnectionManager.shouldUseTreasuryOnlyConnection("reyzhia"));
        assertFalse(ConnectionManager.shouldUseTreasuryOnlyConnection(null));
    }

    @Test
    void guildWarSubmissionPayloadUsesExpectedNestedShape() {
        GuildWarSubmission submission = new GuildWarSubmission(
                "Detlas Suburbs",
                "550e8400-e29b-41d4-a716-446655440000",
                "2026-03-28T01:00:00Z",
                "2026-03-28T00:55:00Z",
                java.util.List.of("Alpha", "Bravo"),
                new GuildWarSubmission.TowerStats(1200, 1800, 2.5, 450000, 0.35),
                410,
                "2026-03-28T00:58:00Z");

        var payload = ConnectionManager.buildGuildWarSubmissionPayload(submission);

        assertEquals("Detlas Suburbs", payload.get("territory").getAsString());
        assertEquals("550e8400-e29b-41d4-a716-446655440000", payload.get("submitted_by").getAsString());
        assertEquals("2026-03-28T01:00:00Z", payload.get("submitted_at").getAsString());
        assertEquals("2026-03-28T00:55:00Z", payload.get("start_time").getAsString());
        assertEquals("Alpha", payload.getAsJsonArray("warrers").get(0).getAsString());
        assertEquals(1200L, payload.getAsJsonObject("results")
                .getAsJsonObject("stats")
                .getAsJsonObject("damage")
                .get("low")
                .getAsLong());
        assertEquals(0.35, payload.getAsJsonObject("results").getAsJsonObject("stats").get("defence").getAsDouble());
        assertEquals(410, payload.get("sr").getAsInt());
        assertEquals("2026-03-28T00:58:00Z", payload.get("completed_at").getAsString());
    }

    @Test
    void liveWarStatusPayloadUsesStatusBecauseTypeIsTheWebsocketDiscriminator() {
        var world = ConnectionManager.buildWarStatusPayload(
                WarStatusUpdate.world(WynnClassType.MAGE, -1517, -5130));
        assertEquals("WORLD", world.get("status").getAsString());
        assertEquals("MAGE", world.get("class").getAsString());
        assertEquals(-1517, world.get("x").getAsInt());
        assertEquals(-5130, world.get("z").getAsInt());
        assertFalse(world.has("territory"));
        assertFalse(world.has("type"));

        var war = ConnectionManager.buildWarStatusPayload(
                WarStatusUpdate.war(WynnClassType.WARRIOR, "Entrance to Olux"));
        assertEquals("WAR", war.get("status").getAsString());
        assertEquals("Entrance to Olux", war.get("territory").getAsString());
        assertFalse(war.has("x"));
        assertFalse(war.has("z"));

        var remove = ConnectionManager.buildWarStatusPayload(WarStatusUpdate.remove());
        assertEquals("REMOVE", remove.get("status").getAsString());
        assertFalse(remove.has("class"));
        assertFalse(remove.has("territory"));
        assertFalse(remove.has("x"));
        assertFalse(remove.has("z"));
    }

    @Test
    void liveWarTowerPayloadPreservesLongMetrics() {
        var payload = ConnectionManager.buildWarTowerUpdatePayload(
                new WarTowerUpdate("Entrance to Olux", 0.8731f, 24_135_275L, 32_143L,
                        new WarTowerUpdate.Stats(4_294_967_296L, 50, 1200, 1800, 2.5)));

        assertEquals("Entrance to Olux", payload.get("territory").getAsString());
        assertEquals(0.8731f, payload.get("health").getAsFloat());
        assertEquals(24_135_275L, payload.get("ehp").getAsLong());
        assertEquals(32_143L, payload.get("dps").getAsLong());
        assertEquals(4_294_967_296L, payload.getAsJsonObject("stats").get("health").getAsLong());
    }

    @Test
    void liveWarTowerModelRejectsInvalidMetrics() {
        var stats = new WarTowerUpdate.Stats(1, 0, 1, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> new WarTowerUpdate("Olux", Float.NaN, 1L, 1L, stats));
        assertThrows(IllegalArgumentException.class, () -> new WarTowerUpdate("Olux", -0.1f, 1L, 1L, stats));
        assertThrows(IllegalArgumentException.class, () -> new WarTowerUpdate("Olux", 1.1f, 1L, 1L, stats));
        assertThrows(IllegalArgumentException.class, () -> new WarTowerUpdate("Olux", 0.5f, -1L, 1L, stats));
        assertThrows(IllegalArgumentException.class, () -> new WarTowerUpdate("Olux", 0.5f, 1L, -1L, stats));
    }

    @Test
    void discordUsernamePresenceTreatsBlankValuesAsUnlinked() {
        assertTrue(ConnectionManager.hasDiscordUsername("SequoiaUser"));
        assertEquals(false, ConnectionManager.hasDiscordUsername(""));
        assertEquals(false, ConnectionManager.hasDiscordUsername("   "));
    }

    @Test
    void aDiscordNameIsKeptForTheAccountTheSocketSignedInForWhoeverPlaysWhenItLands() {
        UUID previousAccount = UUID.fromString("20000000-0000-0000-0000-000000000001");
        Map<UUID, String> stored = new java.util.HashMap<>();
        var signInCurrent = new AtomicBoolean(true);
        Runnable delivery = ConnectionManager.discordNameDelivery(
                "previous-discord", previousAccount, signInCurrent::get, stored::put);

        delivery.run();

        assertEquals(Map.of(previousAccount, "previous-discord"), stored, "the new account's entry is untouched");
    }

    @Test
    void aDiscordNameFromASignInThatHasEndedChangesNoAccount() {
        UUID account = UUID.fromString("20000000-0000-0000-0000-000000000001");
        Map<UUID, String> stored = new java.util.HashMap<>();
        var signInCurrent = new AtomicBoolean(true);
        Runnable named = ConnectionManager.discordNameDelivery("discord", account, signInCurrent::get, stored::put);
        Runnable none = ConnectionManager.discordNameDelivery(null, account, signInCurrent::get, stored::put);

        signInCurrent.set(false);
        named.run();
        none.run();

        assertTrue(stored.isEmpty(), "neither stores nor erases a name");
    }

    @Test
    void aSignInReplyWithABlankDiscordNameNamesNoneLikeOneWithout() {
        assertEquals("SequoiaUser", ConnectionManager.discordUsernameIn(
                JsonParser.parseString("{\"discord_username\":\"SequoiaUser\"}").getAsJsonObject()));
        for (String reply : List.of("{}", "{\"discord_username\":\"\"}", "{\"discord_username\":\"  \"}",
                "{\"discord_username\":null}", "{\"discord_username\":{}}")) {
            assertNull(ConnectionManager.discordUsernameIn(JsonParser.parseString(reply).getAsJsonObject()), reply);
        }
    }

    @Test
    void discordChatIgnoreMatchesUsernameContainingIgnoredMinecraftName() {
        assertTrue(ConnectionManager.shouldIgnoreDiscordChatSender("SomeUser", List.of("someuser")));
        assertTrue(ConnectionManager.shouldIgnoreDiscordChatSender("[VIP] SomeUser", List.of("someuser")));
        assertTrue(ConnectionManager.shouldIgnoreDiscordChatSender("Guild | someuser", List.of("someuser")));
        assertFalse(ConnectionManager.shouldIgnoreDiscordChatSender("OtherUser", List.of("someuser")));
        assertFalse(ConnectionManager.shouldIgnoreDiscordChatSender(null, List.of("someuser")));
    }

    @Test
    void localCleanCloseDoesNotReconnect() {
        assertFalse(ConnectionManager.shouldReconnectAfterClose(1000, false));
    }

    @Test
    void remoteCloseStillReconnects() {
        assertTrue(ConnectionManager.shouldReconnectAfterClose(1000, true));
    }

    @Test
    void resetForTestClearsReconnectState() {
        ConnectionManager.resetForTest();

        assertFalse(ConnectionManager.hasReconnectTask());
        assertFalse(ConnectionManager.isConnected());
    }

    @Test
    void scopedGuildChatMembershipRejectsAreSilent() {
        assertTrue(BackendErrorClassifier.isSilentGuildChatMembershipReject(
                "not_in_guild", "guild_chat", "guild chat sender is not in sequoia"));
    }

    @Test
    void unscopedGuildMembershipRejectIdentifiesNonMemberSession() {
        assertTrue(BackendErrorClassifier.isSessionMembershipReject(
                "not_in_guild", null, "this feature is limited to sequoia members"));
        assertTrue(BackendErrorClassifier.isSessionMembershipReject(
                "not_in_guild", "", "you must be a member of sequoia guild to use this feature"));
    }

    @Test
    void scopedMembershipRejectDoesNotDisableWholeSession() {
        assertFalse(BackendErrorClassifier.isSessionMembershipReject(
                "not_in_guild", "guild_chat", "guild chat sender is not in sequoia"));
        assertFalse(BackendErrorClassifier.isSilentGuildChatMembershipReject(
                "not_in_guild", "guild_bank_event", "this feature is limited to sequoia members"));
    }

    @Test
    void capabilityValidationErrorDoesNotInvalidateAuthenticatedSession() {
        assertFalse(BackendErrorClassifier.isSessionAuthenticationError(
                400, "war_status", "invalid war status payload"));
        assertFalse(BackendErrorClassifier.isSessionAuthenticationError(
                400, "war_tower_update", "invalid war tower update payload"));

        assertFalse(BackendErrorClassifier.isSessionAuthenticationError(400, null, "invalid message format"));
        assertTrue(BackendErrorClassifier.isSessionAuthenticationError(
                0, null, "invalid auth request"));
    }

    @Test
    void capabilityVersionRejectionDoesNotDisableGlobalReconnect() {
        assertFalse(ConnectionManager.shouldDisableReconnectForVersionRejection("war_status"));
        assertFalse(ConnectionManager.shouldDisableReconnectForVersionRejection("war_tower_update"));

        assertTrue(ConnectionManager.shouldDisableReconnectForVersionRejection(null));
        assertTrue(ConnectionManager.shouldDisableReconnectForVersionRejection("   "));
    }

    @Test
    void treasuryOutUsesTypedGsonSerializationWithoutClaimedIdentity() {
        TreasuryOutRequest request = new TreasuryOutRequest(
                "550e8400-e29b-41d4-a716-446655440000",
                "2stx5le+1stx5le+4stx4le",
                "cinfrascitizen",
                "guild event prizes");

        var json = ConnectionManager.serializeTreasuryOutRequest(request);

        assertEquals("treasury_out", json.get("type").getAsString());
        assertEquals("550e8400-e29b-41d4-a716-446655440000", json.get("request_id").getAsString());
        assertEquals("2stx5le+1stx5le+4stx4le", json.get("amount").getAsString());
        assertEquals("cinfrascitizen", json.get("payouter").getAsString());
        assertEquals("guild event prizes", json.get("reason").getAsString());
        assertFalse(json.has("username"));
        assertFalse(json.has("minecraft_username"));
        assertFalse(json.has("uuid"));
        assertFalse(json.has("minecraft_uuid"));
    }

    @Test
    void treasuryAuthResponseContainsOnlyTypeAndBothNonces() {
        var json = ConnectionManager.serializeTreasuryAuthResponse(
                new TreasuryAuthResponse("7505801b-9e89-4ef8-a32e-8d55e2f4d011", "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"));

        assertEquals("treasury_auth_response", json.get("type").getAsString());
        assertEquals("7505801b-9e89-4ef8-a32e-8d55e2f4d011", json.get("nonce").getAsString());
        assertEquals(3, json.size());
        assertEquals("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8", json.get("client_nonce").getAsString());
        assertFalse(json.has("access_token"));
        assertFalse(json.has("minecraft_uuid"));
        assertFalse(json.has("username"));
    }

    @Test
    void dispatchesTreasuryOutRecordedWithItsRequestId(@TempDir Path config) {
        AtomicReference<TreasuryOutRecordedMessage> dispatched = new AtomicReference<>();
        try (var harness = new ConnectionHarness(config)) {
            ConnectionManager.listen(ConnectionManager.Inbound.TREASURY_OUT_RECORDED, dispatched::set);
            harness.connectAsMember();
            harness.receive("""
                    {
                      "type": "treasury_out_recorded",
                      "request_id": "550e8400-e29b-41d4-a716-446655440000",
                      "sheet_name": "Season 32",
                      "row": 7,
                      "amount": "2STX",
                      "payouter": "Solo",
                      "reason": "season payout",
                      "date": "2026-08-01"
                    }
                    """);

            assertEquals("550e8400-e29b-41d4-a716-446655440000", dispatched.get().requestId());
            assertEquals("Season 32", dispatched.get().sheetName());
            assertEquals(7, dispatched.get().row());
        }
    }

    @Test
    void dispatchesDiscordChatWithItsEmojisAndToleratesMalformedOnes(@TempDir Path config) {
        AtomicReference<ConnectionManager.DiscordChatMessage> dispatched = new AtomicReference<>();
        try (var harness = new ConnectionHarness(config)) {
            ConnectionManager.listen(ConnectionManager.Inbound.DISCORD_CHAT, dispatched::set);
            harness.connectAsMember();
            harness.receive("""
                    {"type":"discord_chat","username":"Alice","message":"gg :steamhappy: :seqHype: :bad:",
                     "emojis":[{"name":"steamhappy","id":"1221539839619633363","animated":false},
                               {"name":"seqHype","id":"1134143577438564402","animated":true},
                               {"name":"bad","id":"not-a-number"}, null, 5]}
                    """);
            assertEquals("gg :steamhappy: :seqHype: :bad:", dispatched.get().message());
            assertEquals(
                    List.of(new DiscordEmoji("steamhappy", 1221539839619633363L, false),
                            new DiscordEmoji("seqHype", 1134143577438564402L, true)),
                    dispatched.get().emojis());

            for (String emojis : List.of("null", "{}", "\"steamhappy\"", "[[]]")) {
                dispatched.set(null);
                harness.receive("{\"type\":\"discord_chat\",\"username\":\"Bob\",\"message\":\"hi\",\"emojis\":"
                        + emojis + "}");
                assertEquals("hi", dispatched.get().message(), emojis);
                assertEquals(List.of(), dispatched.get().emojis(), emojis);
            }
            dispatched.set(null);
            harness.receive("{\"type\":\"discord_chat\",\"username\":\"Old\",\"message\":\":steamhappy:\"}");
            assertEquals(List.of(), dispatched.get().emojis(), "an older backend sends none");
        }
    }

    @Test
    void dispatchesCorrelatedTreasuryErrorBeforeGenericStatusHandling(@TempDir Path config) {
        AtomicReference<TreasuryOutErrorMessage> dispatched = new AtomicReference<>();
        try (var harness = new ConnectionHarness(config)) {
            ConnectionManager.claim(ConnectionManager.Inbound.TREASURY_OUT_ERROR, error -> {
                dispatched.set(error);
                return true;
            });
            harness.connectAsMember();
            harness.receive("""
                    {
                      "type": "error",
                      "request_id": "550e8400-e29b-41d4-a716-446655440000",
                      "status": 400,
                      "code": "invalid_request",
                      "message": "amount must use a supported denomination"
                    }
                    """);

            assertEquals("550e8400-e29b-41d4-a716-446655440000", dispatched.get().requestId());
            assertEquals("invalid_request", dispatched.get().code());
            assertEquals("amount must use a supported denomination", dispatched.get().message());
        }
    }

    @Test
    void guildAllianceSnapshotPayloadNormalizesNamesAndUsesExpectedShape() {
        List<String> guildNames = ConnectionManager.normalizeGuildAllianceNames(
                List.of(" Avicia ", "avicia", "Nefarious Ravens"));

        assertEquals(List.of("Avicia", "Nefarious Ravens"), guildNames);

        var payload = ConnectionManager.buildGuildAllianceSnapshotPayload(guildNames);
        assertEquals(1, payload.size());
        assertEquals("Avicia", payload.getAsJsonArray("guild_names").get(0).getAsString());
        assertEquals("Nefarious Ravens", payload.getAsJsonArray("guild_names").get(1).getAsString());

        assertEquals(
                0,
                ConnectionManager.buildGuildAllianceSnapshotPayload(List.of())
                        .getAsJsonArray("guild_names")
                        .size());
    }

    @Test
    void guildAllianceSnapshotRejectsMalformedOrOversizedNames() {
        assertNull(ConnectionManager.normalizeGuildAllianceNames(List.of("")));
        assertNull(ConnectionManager.normalizeGuildAllianceNames(List.of("Guild: Name")));
        assertNull(ConnectionManager.normalizeGuildAllianceNames(List.of("A".repeat(65))));
        assertNull(ConnectionManager.normalizeGuildAllianceNames(
                java.util.stream.IntStream.range(0, 17)
                        .mapToObj(index -> "Guild " + index)
                        .toList()));
    }

    @Test
    void unlinkedWarningKeepsTheLinkGuidanceAndOffersDismissForThatAccountOnly() {
        UUID account = UUID.fromString("f1000000-0000-0000-0000-000000000002");
        String guidance = "No linked Sequoia account was found for this Minecraft account. Use /link with the"
                + " Sierra bot in Discord, then reconnect.";

        Component message = ConnectionManager.unlinkedAccountMessage(guidance, account).lines().getFirst();

        assertTrue(message.getString().contains(guidance));
        var clicks = new java.util.LinkedHashSet<ClickEvent>();
        message.visit(
                (style, run) -> {
                    if (style.getClickEvent() != null) clicks.add(style.getClickEvent());
                    return Optional.empty();
                },
                Style.EMPTY);
        assertEquals(java.util.Set.of(new ClickEvent.RunCommand("/seq _dismiss-unlinked " + account)), clicks);
    }

    @Test
    void reconnectingStopsAfterThreeSignInRejectionsInARow() {
        assertFalse(ConnectionManager.shouldStopAfterAuthRejections(1));
        assertFalse(ConnectionManager.shouldStopAfterAuthRejections(2));
        assertTrue(ConnectionManager.shouldStopAfterAuthRejections(ConnectionManager.MAX_CONSECUTIVE_AUTH_REJECTIONS));
    }
}
