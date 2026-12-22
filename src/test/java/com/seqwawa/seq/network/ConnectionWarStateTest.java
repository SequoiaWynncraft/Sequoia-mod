package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.seqwawa.seq.managers.LiveWarState.Standing;
import com.seqwawa.seq.model.war.WarState;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectionWarStateTest {
    @TempDir
    Path config;

    private ConnectionHarness harness;

    @BeforeEach
    void start() {
        harness = new ConnectionHarness(config);
        harness.connectAsMember();
    }

    @AfterEach
    void stop() {
        harness.close();
    }

    @Test
    void aPushedStateIsCurrentUntilTheBackendGoesAwayAndAgainOnceTheNextBuildSpeaks() {
        push(812);
        assertEquals(Standing.CURRENT, standing());
        assertEquals(812, revision(ConnectionManager.warState().current()));

        harness.closeFromBackend(1012, "restarting");
        assertEquals(Standing.OUTDATED, standing());
        assertEquals(812, revision(ConnectionManager.warState().lastKnown()));

        harness.advance(1_000);
        harness.open();
        harness.signIn();
        assertEquals(Standing.OUTDATED, standing(), "a connection alone tells nothing about the queues");

        push(3);
        assertEquals(Standing.CURRENT, standing());
        assertEquals(3, revision(ConnectionManager.warState().current()));
    }

    @Test
    void beingToldNoHidesWhatWasKnown() {
        push(812);
        harness.receive("{\"type\":\"war_state\",\"denied\":{\"code\":\"not_in_guild\",\"message\":\"Members only.\"}}");
        assertEquals(Standing.DENIED, standing());
        assertNull(ConnectionManager.warState().lastKnown());
    }

    @Test
    void signingOutForgetsItEvenWhileReconnecting() {
        push(812);
        harness.closeFromBackend(1012, "restarting");
        harness.signOut();
        assertEquals(Standing.WAITING, standing());
    }

    @Test
    void aPlayerWhoDisconnectsIsShownNothing() {
        push(812);
        harness.connection().disconnectManually();
        assertEquals(Standing.WAITING, standing());
    }

    @Test
    void aServerTransferThatDropsTheConnectionKeepsTheLastState() {
        push(812);
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;
        ConnectionManager.disconnectForBlockedServer();
        assertEquals(Standing.OUTDATED, standing());
        harness.echoClientClose();
        assertEquals(Standing.OUTDATED, standing());
    }

    @Test
    void aStateForAnAccountNoLongerPlayingIsIgnored() {
        harness.game.profileId = UUID.fromString("f1000000-0000-0000-0000-000000000009");
        push(812);
        assertEquals(Standing.WAITING, standing());
    }

    private void push(long revision) {
        harness.receive(("{\"type\":\"war_state\","
                + "\"access\":{\"schema_version\":1,\"server_time\":\"2026-12-22T12:00:00Z\",\"player_uuid\":\"self\","
                + "\"available_until\":null},"
                + "\"territory_queues\":{\"schema_version\":1,\"revision\":%d,"
                + "\"server_time\":\"2026-12-22T12:00:00Z\",\"queues\":[]},"
                + "\"guild_state\":{\"schema_version\":1,\"revision\":1,\"server_time\":\"2026-12-22T12:00:00Z\"}}")
                .formatted(revision));
    }

    private static long revision(WarState state) {
        return state.territoryQueues().revision();
    }

    private static Standing standing() {
        return ConnectionManager.warState().standing();
    }
}
