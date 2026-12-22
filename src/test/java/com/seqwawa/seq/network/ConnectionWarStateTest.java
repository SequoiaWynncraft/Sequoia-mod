package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.seqwawa.seq.managers.LiveWarState.Standing;
import com.seqwawa.seq.model.war.WarState;
import com.seqwawa.seq.network.auth.AuthErrorCode;
import com.seqwawa.seq.network.auth.AuthException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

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

    private static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("a ban", 1008, "party_finder_banned"),
                Arguments.of("a version no longer supported", 1008, "mod_version_unsupported"),
                Arguments.of("a revoked account", 1008, "account_revoked"),
                Arguments.of("an account that left the guild", 1008, "guild_leave"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    void aRefusalThatClosesTheConnectionDropsItAtOnce(String name, int code, String reason) {
        push(812);
        harness.closeFromBackend(code, reason);
        assertDropped();
    }

    @ParameterizedTest(name = "HTTP {0}")
    @ValueSource(ints = {401, 403, 426})
    void aRefusalToReconnectDropsWhatWasKept(int status) {
        push(812);
        harness.closeFromBackend(1012, "restarting");
        assertEquals(Standing.OUTDATED, standing());
        harness.advance(1_000);
        harness.socket().closeLocally(
                BackendCloseClassifier.HANDSHAKE_FAILED, "Invalid status code received: " + status);
        harness.settle();
        assertDropped();
    }

    @Test
    void aReconnectThatFailsOnTheWayKeepsIt() {
        push(812);
        harness.closeFromBackend(1012, "restarting");
        harness.advance(1_000);
        harness.socket().closeLocally(BackendCloseClassifier.HANDSHAKE_FAILED, "Invalid status code received: 502");
        harness.settle();
        assertEquals(Standing.OUTDATED, standing());
    }

    @Test
    void aRefusedSignInDropsWhatWasKeptAndANetworkFailureDoesNot() {
        push(812);
        harness.tokens.token = null;
        harness.closeFromBackend(1012, "restarting");
        harness.advance(1_000);
        harness.failToken(new AuthException(AuthErrorCode.NETWORK_FAILURE, "No route", true));
        assertEquals(Standing.OUTDATED, standing());

        while (harness.tokens.pending.isEmpty()) {
            harness.advance(1_000);
        }
        harness.failToken(new AuthException(AuthErrorCode.ACCOUNT_NOT_LINKED, "Link this account first."));
        assertDropped();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"type\":\"error\",\"status\":400,\"message\":\"Invalid auth request\"}",
        "{\"type\":\"error\",\"code\":\"token_invalid\",\"message\":\"Token invalid\"}",
        "{\"type\":\"error\",\"status\":403,\"message\":\"Forbidden\"}"
    })
    void aRefusalSentAsAnErrorDropsItAtOnce(String error) {
        push(812);
        harness.receive(error);
        assertDropped();
    }

    @Test
    void aServerWithNothingFreshLeavesTheLastStateOutdatedUntilItSpeaksAgain() {
        push(812);
        harness.receive("{\"type\":\"war_state\",\"denied\":"
                + "{\"code\":\"war_state_unavailable\",\"message\":\"War data is temporarily unavailable.\"}}");
        assertEquals(Standing.OUTDATED, standing());
        assertNull(ConnectionManager.warState().current());
        assertEquals(812, revision(ConnectionManager.warState().lastKnown()));

        push(813);
        assertEquals(Standing.CURRENT, standing());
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

    private static void assertDropped() {
        assertEquals(Standing.WAITING, standing());
        assertNull(ConnectionManager.warState().lastKnown());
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
