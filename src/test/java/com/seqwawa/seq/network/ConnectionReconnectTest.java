package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import com.seqwawa.seq.chat.Notice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConnectionReconnectTest {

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

    private long waitForNextSocket() {
        int before = harness.sockets.size();
        long waited = 0;
        while (harness.sockets.size() == before || !harness.socket().connected()) {
            if (waited > 600_000) {
                throw new AssertionError("No reconnect within ten minutes");
            }
            harness.advance(100);
            waited += 100;
        }
        return waited;
    }

    @Test
    void aReconnectStartsWithinASecondAfterTheSocketDrops() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");

        harness.advance(749);
        assertEquals(1, harness.sockets.size(), "not yet");
        assertTrue(ConnectionManager.hasReconnectTask());

        harness.advance(251);
        assertEquals(2, harness.sockets.size());
        assertTrue(harness.socket().connected());
        assertFalse(ConnectionManager.hasReconnectTask(), "a reconnect that has started no longer waits");
    }

    @ParameterizedTest
    @ValueSource(longs = {10_000, 180_000, 3_600_000})
    void recoversQuietlyWhenTheBackendReturns(long downMs) {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        long elapsed = 0;
        while (true) {
            long delay = waitForNextSocket();
            assertTrue(delay <= 30_000);
            elapsed += delay;
            if (elapsed >= downMs) break;
            harness.socket().failToConnect("Unavailable");
            harness.settle();
            if (elapsed < 60_000) assertTrue(harness.notices.isEmpty());
        }

        harness.open();
        harness.signIn();
        harness.confirmMembership();
        assertTrue(ConnectionManager.isConnected());
        assertEquals(downMs < 60_000 ? 0 : 1, harness.notices.size());
        harness.notices.forEach(notice -> assertEquals(Notice.Tone.NORMAL, notice.tone()));

        harness.closeFromBackend(1006, "");
        assertTrue(waitForNextSocket() <= 1_000);
    }

    @Test
    void aSocketThatOpensButNeverSignsInTimesOutAndKeepsBackingOff() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        waitForNextSocket();
        harness.open();
        harness.advance(20_000);
        assertTrue(harness.socket().isClosing());
        harness.echoClientClose();
        assertTrue(waitForNextSocket() > 1_000);
        harness.socket().closeLocally(1002, "Invalid status code received: 403");
        harness.settle();
        harness.advance(3_600_000);
        assertFalse(ConnectionManager.hasReconnectTask());
        assertFalse(ConnectionManager.canAutoConnectNow());
        assertEquals(3, harness.sockets.size());
    }

    @Test
    void aReconnectDuringAServerTransferWaitsAgainWithoutUsingAnAttempt() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        harness.scope = WynncraftServerPolicy.Scope.UNKNOWN;

        harness.advance(1_000);
        assertEquals(1, harness.sockets.size());
        assertTrue(ConnectionManager.hasReconnectTask());
        harness.advance(1_000);
        assertEquals(1, harness.sockets.size(), "it keeps waiting while the host is unknown");

        harness.scope = WynncraftServerPolicy.Scope.MAIN;
        assertEquals(1_000L, waitForNextSocket(), "the same one-second wait: no attempt was used");
    }

    @Test
    void aReconnectThatComesDueOnABlockedServerIsDropped() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        harness.advance(1_000);

        assertFalse(ConnectionManager.hasReconnectTask());
        harness.scope = WynncraftServerPolicy.Scope.MAIN;
        harness.advance(60_000);
        assertEquals(1, harness.sockets.size());
    }

    @Test
    void aCloseOnABlockedServerSchedulesNoReconnect() {
        harness.connectAsMember();
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        harness.closeFromBackend(1006, "");

        assertFalse(ConnectionManager.hasReconnectTask());
    }

    @Test
    void aManualConnectReplacesAWaitingReconnectSoOnlyOneSocketOpens() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");

        harness.connectManually();
        harness.advance(60_000);

        assertEquals(2, harness.sockets.size());
        assertFalse(ConnectionManager.hasReconnectTask());
    }

    @Test
    void aReconnectThatFindsAConnectionAlreadyUnderWayLeavesItAlone() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");
        harness.tokens.token = null;
        harness.connection().connect();
        harness.settle();
        assertEquals(1, harness.tokens.pending.size());

        harness.advance(1_000);

        assertEquals(2, harness.sockets.size(), "the waiting reconnect made no third socket");
        assertEquals(1, harness.tokens.pending.size());
    }

    @Test
    void whileAReconnectWaitsAutomaticConnectsHoldOff() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");

        assertFalse(ConnectionManager.canAutoConnectNow());
    }

    @Test
    void aSignInThatMayWorkLaterReconnectsOnceTheSignInBackoffAllows() {
        harness.tokens.token = null;
        harness.connectAutomatically();
        harness.failToken(new com.seqwawa.seq.network.auth.AuthException(
                com.seqwawa.seq.network.auth.AuthErrorCode.BACKEND_UNAVAILABLE, "Backend unavailable", true));

        harness.advance(1_999);
        assertEquals(1, harness.tokens.requests.size());
        assertTrue(ConnectionManager.hasReconnectTask());
        harness.advance(1);
        assertEquals(2, harness.tokens.requests.size());
        assertEquals(2, harness.sockets.size(), "the reconnect starts from a new socket");
    }

    @Test
    void theClientsOwnCloseToSignInAgainReconnects() {
        FakeBackendSocket socket = harness.connectAsMember();
        harness.receive("{\"type\":\"error\",\"code\":\"token_expired\",\"message\":\"Token expired\"}");
        assertEquals(4001, socket.closeCode());

        harness.echoClientClose();

        assertEquals(2_000L, waitForNextSocket());
    }

    @Test
    void stoppingAllTrafficStopsTheReconnectToo() {
        harness.connectAsMember();
        harness.closeFromBackend(1006, "");

        harness.connection().disconnect();
        harness.advance(60_000);

        assertEquals(1, harness.sockets.size(), "no reconnect made another socket");
    }
}
