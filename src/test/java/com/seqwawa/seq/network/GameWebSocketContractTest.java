package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.seqwawa.seq.model.ChatItemPreview;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.DiscordReply;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.time.Instant;
import java.util.HashMap;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameWebSocketContractTest {
    private static final Gson FIXTURE_GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    private static JsonObject fixture() throws Exception {
        try (var stream = GameWebSocketContractTest.class.getResourceAsStream(
                "/contracts/game-websocket-v1.json")) {
            assertNotNull(stream, "backend wire fixture is missing");
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    @Test
    void guildChatPayloadsMatchTheBackendContract() throws Exception {
        JsonObject fixture = fixture();
        assertEquals(1, fixture.get("fixture_version").getAsInt());
        for (var element : fixture.getAsJsonObject("guild_chat").getAsJsonArray("cases")) {
            JsonObject example = element.getAsJsonObject();
            String id = example.get("id").getAsString();
            JsonObject payload = example.getAsJsonObject("payload");
            List<ChatItemPreview> previews = FIXTURE_GSON.fromJson(
                    payload.get("item_previews"), new TypeToken<List<ChatItemPreview>>() {}.getType());
            if (example.get("accepted").getAsBoolean()) {
                assertEquals(
                        example.getAsJsonObject("client_payload"),
                        ConnectionManager.buildGuildChatPayload(
                                string(payload, "username"), string(payload, "nickname"), string(payload, "message"),
                                string(payload, "avatar_url"), previews),
                        id);
            } else {
                var exception = assertThrows(IllegalArgumentException.class, () ->
                        ConnectionManager.buildGuildChatPayload(
                                string(payload, "username"), string(payload, "nickname"), string(payload, "message"),
                                string(payload, "avatar_url"), previews), id);
                assertEquals(example.getAsJsonObject("error").get("message").getAsString(), exception.getMessage(), id);
            }
        }
    }

    @Test
    void joinsAreReportedAsTheBackendReadsThemOnceItSaysItDoes(@TempDir Path config) throws Exception {
        JsonObject contract = fixture().getAsJsonObject("guild_join");
        JsonObject signedIn = JsonParser.parseString(
                "{\"type\":\"authenticated\",\"discord_username\":\"sequoian\"}").getAsJsonObject();
        signedIn.addProperty(string(contract, "supported_field"), true);
        try (var harness = new ConnectionHarness(config)) {
            harness.connectAutomatically();
            var socket = harness.open();
            harness.receive(signedIn.toString());
            harness.confirmMembership(ConnectionHarness.MEMBER);
            for (var element : contract.getAsJsonArray("cases")) {
                JsonObject example = element.getAsJsonObject();
                JsonObject payload = example.getAsJsonObject("payload");
                boolean accepted = example.get("accepted").getAsBoolean();
                socket.clearSent();
                assertEquals(accepted, harness.connection().sendGuildJoin(string(payload, "username")),
                        string(example, "id"));
                assertEquals(accepted ? payload : null, socket.lastSent("guild_join"), string(example, "id"));
            }
        }
    }

    @Test
    void raidReportsKeepTheGuildRosterSeparateFromPartyDetails(@TempDir Path config) throws Exception {
        for (var element : fixture().getAsJsonObject("guild_raid_announcement").getAsJsonArray("cases")) {
            JsonObject example = element.getAsJsonObject();
            JsonObject payload = example.getAsJsonObject("payload");
            List<String> party = FIXTURE_GSON.fromJson(
                    payload.get("party_usernames"), new TypeToken<List<String>>() {}.getType());
            Map<String, Integer> gambits = FIXTURE_GSON.fromJson(
                    payload.get("gambit_counts"), new TypeToken<Map<String, Integer>>() {}.getType());
            try (var harness = new ConnectionHarness(config)) {
                harness.game.username = string(example, "reporter");
                harness.connectAutomatically();
                var socket = harness.open();
                harness.signIn();
                harness.confirmMembership(harness.game.username);
                harness.advance(50);
                harness.connection().sendRaidAnnouncement(
                        List.of("Alpha", "Bravo"), "The Nameless Anomaly", 2, 2048, 5.183, 220,
                        gambits == null ? Map.of() : gambits, party,
                        payload.has("completion_title") && payload.get("completion_title").getAsBoolean(), harness.nowMs.get());
                JsonObject sent = socket.lastSent("guild_raid_announcement");
                java.util.UUID.fromString(sent.remove("report_id").getAsString());
                Instant.parse(sent.remove("completed_at").getAsString());
                assertEquals(payload, sent, string(example, "id"));
            }
        }
    }

    @Test
    void warStatesReadAsTheBackendSendsThem(@TempDir Path config) throws Exception {
        try (var harness = new ConnectionHarness(config)) {
            harness.connectAsMember();
            Map<String, JsonObject> cases = new HashMap<>();
            for (var element : fixture().getAsJsonObject("war_state").getAsJsonArray("cases")) {
                JsonObject example = element.getAsJsonObject();
                cases.put(string(example, "id"), example.getAsJsonObject("server_payload"));
            }
            assertEquals(Set.of("current", "denied", "unavailable"), cases.keySet());

            harness.receive(cases.get("current").toString());
            var state = ConnectionManager.warState().current();
            assertEquals(Instant.parse("2026-12-22T12:00:00Z"), ConnectionManager.warState().serverNow());
            assertEquals(Instant.parse("2026-12-22T13:00:00Z"), state.access().availableUntil());
            var queue = state.territoryQueues().queues().getFirst();
            assertEquals("Detlas", queue.territory());
            assertEquals(Instant.parse("2026-12-22T12:05:00Z"), queue.expiresAt());
            assertEquals("Queuer", queue.participants().getFirst().minecraftUsername());
            assertEquals("Ragni", state.guildState().hqTerritory());
            assertEquals("cheapest", state.guildState().hqStyle());

            harness.receive(cases.get("unavailable").toString());
            assertNull(ConnectionManager.warState().current());
            assertSame(state, ConnectionManager.warState().lastKnown());

            harness.receive(cases.get("denied").toString());
            assertEquals("not_in_guild", ConnectionManager.warState().denied().code());
        }
    }

    @Test
    void discordChatDispatchPreservesLegacyAndAdditiveFields(@TempDir Path config) throws Exception {
        AtomicReference<ConnectionManager.DiscordChatMessage> dispatched = new AtomicReference<>();
        try (var harness = new ConnectionHarness(config)) {
            ConnectionManager.listen(ConnectionManager.Inbound.DISCORD_CHAT, dispatched::set);
            harness.connectAsMember();
            for (var element : fixture().getAsJsonObject("discord_chat").getAsJsonArray("cases")) {
                JsonObject example = element.getAsJsonObject();
                String id = example.get("id").getAsString();
                dispatched.set(null);
                harness.receive(example.getAsJsonObject("payload").toString());
                assertNotNull(dispatched.get(), id);
                JsonObject expected = example.getAsJsonObject("expected");
                assertEquals(string(expected, "username"), dispatched.get().username(), id);
                assertEquals(string(expected, "message"), dispatched.get().message(), id);
                assertEquals(string(expected, "discord_id"), dispatched.get().discordId(), id);
                assertEquals(emojis(expected), dispatched.get().emojis(), id);
                assertEquals(reply(expected), dispatched.get().reply(), id);
            }
        }
    }

    private static List<DiscordEmoji> emojis(JsonObject expected) {
        if (!expected.has("emojis")) return List.of();
        List<DiscordEmoji> emojis = new ArrayList<>();
        for (var element : expected.getAsJsonArray("emojis")) {
            JsonObject emoji = element.getAsJsonObject();
            emojis.add(new DiscordEmoji(
                    emoji.get("name").getAsString(),
                    Long.parseLong(emoji.get("id").getAsString()),
                    emoji.get("animated").getAsBoolean()));
        }
        return emojis;
    }

    private static DiscordReply reply(JsonObject expected) {
        if (!expected.has("reply")) return null;
        JsonObject reply = expected.getAsJsonObject("reply");
        return new DiscordReply(string(reply, "name"), string(reply, "excerpt"), emojis(reply));
    }

    private static String string(JsonObject object, String field) {
        return object.has(field) && !object.get(field).isJsonNull() ? object.get(field).getAsString() : null;
    }

    @Test
    void invalidOrUnknownEnvelopesDoNotDispatchChatAndLeaveValidMessagesUsable(@TempDir Path config) throws Exception {
        AtomicReference<ConnectionManager.DiscordChatMessage> dispatched = new AtomicReference<>();
        try (var harness = new ConnectionHarness(config)) {
            ConnectionManager.listen(ConnectionManager.Inbound.DISCORD_CHAT, dispatched::set);
            harness.connectAsMember();
            JsonObject fixture = fixture();
            for (var element : fixture.getAsJsonObject("rejected_envelopes").getAsJsonArray("cases")) {
                JsonObject example = element.getAsJsonObject();
                harness.receive(example.getAsJsonObject("payload").toString());
                assertNull(dispatched.get(), example.get("id").getAsString());
            }
            JsonObject valid = fixture.getAsJsonObject("discord_chat").getAsJsonArray("cases")
                    .get(0).getAsJsonObject().getAsJsonObject("payload");
            harness.receive(valid.toString());
            assertNotNull(dispatched.get());
            assertEquals("hello", dispatched.get().message());
        }
    }
}
