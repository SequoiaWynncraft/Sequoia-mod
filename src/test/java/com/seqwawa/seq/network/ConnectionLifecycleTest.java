package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.network.auth.AuthErrorCode;
import com.seqwawa.seq.network.auth.AuthException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectionLifecycleTest {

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

    @Test
    void anAutomaticConnectSignsInWithTheStoredTokenAndSaysNothing() {
        harness.connectAutomatically();

        assertEquals(List.of(false), harness.tokens.requests, "an automatic connect uses the token it has");
        FakeBackendSocket socket = harness.socket();
        assertTrue(socket.connected());
        assertEquals("Bearer session-token", socket.headers().get("Authorization"));
        assertTrue(socket.headers().containsKey(ClientVersion.MOD_VERSION_HEADER));
        assertEquals(List.of(), harness.told);
    }

    @Test
    void theTokenIsHandedToTheGameThreadBeforeTheSocketConnects() {
        harness.connection().connect();

        assertFalse(harness.socket().connected(), "nothing connects inside the call that asked");
        harness.settle();
        assertTrue(harness.socket().connected());
    }

    @Test
    void anOpenSocketIsNotConnectedUntilTheBackendAcceptsTheToken() {
        harness.connectAutomatically();
        FakeBackendSocket socket = harness.open();

        assertTrue(harness.connection().isOpen());
        assertFalse(ConnectionManager.isConnected());
        assertNull(harness.connection().getConnectedSince());
        assertEquals(List.of(), socket.sentTypes());
    }

    @Test
    void signingInProbesMembershipAndRemembersTheLinkedDiscordName() {
        harness.connectAutomatically();
        FakeBackendSocket socket = harness.open();
        harness.signIn();

        assertTrue(ConnectionManager.isConnected());
        assertTrue(harness.connection().isAuthenticated());
        assertEquals(Instant.parse("2026-11-18T12:00:00Z").plusMillis(harness.nowMs.get()),
                harness.connection().getConnectedSince());
        assertEquals(List.of("get_connected"), socket.sentTypes());
        assertEquals("sequoian", harness.config.getDiscordUsername(ConnectionHarness.PROFILE));
        assertTrue(harness.connection().isDiscordLinked());
    }

    @Test
    void signingInWithoutADiscordNameForgetsTheOneStored() {
        harness.config.setDiscordUsername(ConnectionHarness.PROFILE, "someone-else");
        harness.connectAutomatically();
        harness.open();

        harness.receive("{\"type\":\"authenticated\"}");

        assertNull(harness.config.getDiscordUsername(ConnectionHarness.PROFILE));
        assertFalse(harness.connection().isDiscordLinked());
    }

    @Test
    void aTokenRenewedBeforeTheSignInReplyStillUpdatesTheDiscordName() {
        harness.config.setDiscordUsername(ConnectionHarness.PROFILE, "someone-else");
        harness.connectAutomatically();
        harness.open();

        harness.tokens.token = "renewed-token";
        harness.tokens.ensureValidToken(true);
        harness.receive("{\"type\":\"authenticated\"}");

        assertNull(harness.config.getDiscordUsername(ConnectionHarness.PROFILE), "the stale name still goes");
    }

    @Test
    void aSignInReplyThatLandsInTheNextSessionUpdatesNoDiscordName() {
        harness.connectAutomatically();
        harness.open();

        harness.tokens.session++;
        harness.signIn();

        assertNull(harness.config.getDiscordUsername(ConnectionHarness.PROFILE));
    }

    @Test
    void signingInSendsThePartyClassWhenTheGameKnowsIt() {
        harness.game.classType = WynnClassType.MAGE;
        harness.connectAutomatically();
        FakeBackendSocket socket = harness.open();

        harness.signIn();

        assertEquals(List.of("get_connected", "party_class_update"), socket.sentTypes());
        assertEquals("MAGE", socket.lastSent("party_class_update").get("class_type").getAsString());
    }

    @Test
    void aConfirmedMemberIsReadyForMemberTraffic() {
        harness.connectAsMember();

        assertTrue(ConnectionManager.isConnected());
        assertTrue(ConnectionManager.isLiveWarTelemetryReady());
        assertFalse(ConnectionManager.isTreasuryOutConnected());
        assertFalse(ConnectionManager.canAutoConnectNow());
        assertEquals(List.of(), harness.told);
    }

    @Test
    void theUptimeCountsFromSigningIn() {
        harness.connectAsMember();

        harness.advance(65_000);

        assertEquals("1m 5s", harness.connection().getUptimeString());
        harness.advance(3_600_000);
        assertEquals("1h 1m", harness.connection().getUptimeString());
    }

    @Test
    void aManualConnectRefreshesTheTokenAndReportsEachStepUntilItSignsIn() {
        harness.connectManually();

        assertEquals(List.of(true), harness.tokens.requests, "the player asked: sign in afresh");
        assertEquals(1, harness.tokens.allowSignIns);
        assertEquals(List.of("Connecting to production..."), harness.told);

        harness.open();
        assertEquals(List.of(
                "Connecting to production...",
                "Connected websocket to production. Waiting for backend authentication..."), harness.told);

        harness.signIn();
        assertEquals("Connected as sequoian", harness.told.getLast());
        assertEquals(3, harness.told.size());

        harness.socket().error(new java.io.IOException("Broken pipe"));
        harness.settle();
        assertEquals(3, harness.told.size(), "the flow the player started ended once it signed in");
    }

    @Test
    void theOpenNoticeNamesTheAccountTheSignInSpeaksFor() {
        harness.tokens.signedInUsername = "Sequoian";
        harness.connectManually();

        harness.open();

        assertEquals("Connected websocket for Sequoian. Waiting for backend authentication...", harness.told.getLast());
    }

    @Test
    void connectingAgainWhileOpenSaysSoAndMakesNoSecondSocket() {
        harness.connectAsMember();

        harness.connectManually();

        assertEquals(List.of("Already connected/connecting."), harness.told);
        assertEquals(1, harness.sockets.size());
    }

    @Test
    void connectingAgainWhileSigningInSaysSoAndAsksForNoSecondToken() {
        harness.tokens.token = null;
        harness.connectAutomatically();

        harness.connectManually();

        assertEquals(List.of("Already connected/connecting."), harness.told);
        assertEquals(1, harness.tokens.requests.size());
        assertEquals(1, harness.tokens.pending.size());
    }

    @Test
    void aNonMemberIsToldOnceAndKeepsOnlyTheTrafficEveryoneMaySend() {
        FakeBackendSocket socket = harness.connectAsMember();
        socket.clearSent();

        harness.rejectMembership();
        harness.rejectMembership();

        assertEquals(List.of("You are not a Sequoia member. Sequoia-only features are disabled for this session."),
                harness.told);
        assertTrue(ConnectionManager.isConnected(), "the session stays up for party finder traffic");
        assertFalse(ConnectionManager.isLiveWarTelemetryReady());
        harness.advance(50);
        assertFalse(harness.connection().sendGuildChat("Sequoian", null, "hello", null, List.of(), false));
        harness.advance(50);
        assertTrue(harness.connection().sendPartySyncMemberRemoved("Other", "left"));
        assertEquals(List.of("party_sync_member_removed"), socket.sentTypes());
    }

    @Test
    void aNonMemberAsksForConnectedUsersAndIsAnsweredWithNoOneAtOnce() {
        harness.connectAutomatically();
        FakeBackendSocket socket = harness.open();
        harness.signIn();
        harness.rejectMembership();
        socket.clearSent();
        List<List<String>> answers = new ArrayList<>();

        harness.connection().requestConnectedUsers(answers::add);

        assertEquals(List.of(List.of()), answers);
        assertEquals(List.of(), socket.sentTypes());
    }

    @Test
    void aNonMembersWarEventsAreAcceptedButNeverSent() {
        harness.connectAutomatically();
        FakeBackendSocket socket = harness.open();
        harness.signIn();
        harness.rejectMembership();
        socket.clearSent();

        assertTrue(harness.connection().sendGuildWarQueue(new com.seqwawa.seq.model.GuildWarQueueSubmission(
                "Olux", "a9e1132c-c13f-4fd4-abea-812ebf35d5c3", "2026-11-18T12:00:00Z", "Low", 5)));
        harness.advance(1_000);
        ConnectionManager.flushPendingOutbound();

        assertEquals(List.of(), socket.sentTypes());
    }

    @Test
    void theTreasuryAccountConnectsWithoutABearerToken() {
        harness.game.username = ConnectionHarness.TREASURY;

        harness.connectAutomatically();

        assertEquals(List.of(), harness.tokens.requests);
        assertTrue(harness.socket().connected(), "it connects within the call: there is no token to wait for");
        assertNull(harness.socket().headers().get("Authorization"));
        assertTrue(harness.socket().headers().containsKey(ClientVersion.MOD_VERSION_HEADER));
    }

    @Test
    void theTreasuryAccountIsReadyOnceItsSessionProofIsAccepted() {
        harness.game.username = ConnectionHarness.TREASURY;
        harness.connectManually();
        FakeBackendSocket socket = harness.open();
        assertFalse(ConnectionManager.isTreasuryOutConnected());

        harness.challengeTreasury();
        assertEquals(1, harness.game.joinedServerIds.size());
        assertNotNull(socket.lastSent(TreasuryAuthResponse.TYPE));
        assertFalse(ConnectionManager.isTreasuryOutConnected(), "the backend has yet to check the proof");

        harness.acceptTreasuryProof();

        assertTrue(ConnectionManager.isTreasuryOutConnected());
        assertFalse(ConnectionManager.isConnected(), "a Treasury socket never signs in with a token");
        assertNotNull(harness.connection().getConnectedSince());
        assertEquals(List.of(
                "Connecting to production...",
                "Connected for Treasury OUT. Verifying the cinfrascitizen Minecraft session...",
                "Treasury OUT identity verified as cinfrascitizen."), harness.told);
    }

    @Test
    void aManualConnectDuringAServerTransferWaitsAndSaysSo() {
        harness.scope = WynncraftServerPolicy.Scope.UNKNOWN;

        harness.connectManually();

        assertEquals(List.of("Waiting until Wynncraft server transfer finishes."), harness.told);
        assertEquals(List.of(), harness.tokens.requests);
        assertFalse(ConnectionManager.hasReconnectTask());
        assertTrue(ConnectionManager.canAutoConnectNow(), "the next automatic connect may try again");
    }

    @Test
    void aManualConnectOffTheMainServerIsRefusedAndStopsReconnecting() {
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        harness.connectManually();

        assertEquals(List.of(WynncraftServerPolicy.MAIN_SERVER_ONLY_MESSAGE), harness.told);
        assertEquals(List.of(), harness.tokens.requests);
    }

    @Test
    void anAutomaticConnectOffTheMainServerDoesNothingQuietly() {
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        harness.connectAutomatically();

        assertEquals(List.of(), harness.told);
        assertEquals(List.of(), harness.tokens.requests);
    }

    @Test
    void leavingForABlockedServerClosesTheSocketAndSaysWhy() {
        FakeBackendSocket socket = harness.connectAsMember();
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        ConnectionManager.disconnectForBlockedServer();
        harness.settle();

        assertEquals(1, socket.closes());
        assertEquals(List.of(WynncraftServerPolicy.MAIN_SERVER_ONLY_MESSAGE), harness.told);
        assertFalse(ConnectionManager.isConnected());
        harness.echoClientClose();
        assertFalse(ConnectionManager.hasReconnectTask());
    }

    @Test
    void leavingForABlockedServerWithNothingConnectedSaysNothing() {
        harness.connection();
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        ConnectionManager.disconnectForBlockedServer();

        assertEquals(List.of(), harness.told);
    }

    @Test
    void onTheMainServerTheBlockedServerHookLeavesTheConnectionAlone() {
        FakeBackendSocket socket = harness.connectAsMember();

        ConnectionManager.disconnectForBlockedServer();

        assertEquals(0, socket.closes());
        assertTrue(ConnectionManager.isConnected());
    }

    @Test
    void aManualDisconnectClosesTheSocketAndHoldsOffAutomaticConnects() {
        FakeBackendSocket socket = harness.connectAsMember();

        harness.connection().disconnectManually();
        harness.settle();

        assertEquals(List.of("Disconnected"), harness.told);
        assertEquals(1000, socket.closeCode());
        assertFalse(ConnectionManager.isConnected());
        assertNull(harness.connection().getConnectedSince());
        harness.echoClientClose();
        assertFalse(ConnectionManager.hasReconnectTask());
        assertTrue(ConnectionManager.isAutoConnectSuppressedByManualDisconnect());
        assertFalse(ConnectionManager.canAutoConnectNow());

        harness.connectAutomatically();
        assertEquals(1, harness.sockets.size(), "an automatic connect waits for the player");
        harness.connectManually();
        assertEquals(2, harness.sockets.size());
        assertTrue(harness.socket().connected());
        assertFalse(ConnectionManager.isAutoConnectSuppressedByManualDisconnect());
    }

    @Test
    void aManualDisconnectWithNothingConnectedSaysSo() {
        harness.connection().disconnectManually();

        assertEquals(List.of("Not connected"), harness.told);
    }

    @Test
    void anAutomaticDisconnectClosesQuietlyAndDoesNotHoldOffTheNextConnect() {
        FakeBackendSocket socket = harness.connectAsMember();

        harness.connection().disconnect();
        harness.echoClientClose();

        assertEquals(1, socket.closes());
        assertEquals(List.of(), harness.told);
        assertFalse(ConnectionManager.hasReconnectTask());
        assertTrue(ConnectionManager.canAutoConnectNow());
    }

    @Test
    void aDisconnectBeforeTheTokenArrivesStopsThatSignInFromConnecting() {
        harness.tokens.token = null;
        harness.connectAutomatically();
        ConnectionManager first = harness.connection();

        first.disconnect();
        harness.answerToken("late-token");

        assertFalse(harness.sockets.getFirst().connected());
        harness.tokens.token = "token";
        harness.connectAutomatically();
        assertEquals(2, harness.sockets.size(), "the next connect starts on a socket of its own");
        assertTrue(harness.socket().connected());
    }

    @Test
    void signingOutClosesTheSocketAndNothingConnectsUntilThePlayerAsks() {
        FakeBackendSocket socket = harness.connectAsMember();

        harness.signOut();
        harness.echoClientClose();

        assertEquals(1, socket.closes());
        assertEquals(List.of(), harness.told);
        assertFalse(ConnectionManager.canAutoConnectNow());
        harness.connectAutomatically();
        assertEquals(1, harness.sockets.size());

        harness.connectManually();
        assertEquals(2, harness.sockets.size());
        assertTrue(harness.socket().connected());
        assertFalse(harness.tokens.signedOutByUser);
    }

    @Test
    void clearingTheSessionDropsAConnectHeldForTheClose() {
        harness.connectAsMember();
        harness.connection().disconnectManually();
        harness.connectManually();
        harness.signOut();

        harness.echoClientClose();

        assertTrue(harness.tokens.signedOutByUser, "the sign-out holds");
        assertEquals(1, harness.sockets.size(), "nothing signs in again");
        assertFalse(ConnectionManager.hasReconnectTask());
    }

    @Test
    void clearingTheSessionDropsAConnectWaitingOutTheSignInBackoff() {
        harness.tokens.token = null;
        harness.connectAutomatically();
        harness.failToken(new AuthException(AuthErrorCode.MINECRAFT_SESSION_INVALID, "Restart Minecraft", false));
        harness.connectManually();
        assertTrue(ConnectionManager.hasReconnectTask(), "the player's connect waits out the backoff");

        harness.signOut();
        harness.advance(2_000);

        assertTrue(harness.tokens.signedOutByUser, "the sign-out holds");
        assertEquals(1, harness.tokens.requests.size(), "nothing signs in again");
        assertFalse(ConnectionManager.hasReconnectTask());
    }

    @Test
    void aSessionThatEndsWhileItsSocketConnectsCutsTheHandshakeShortAndTheNextWaitsForItsClose() {
        harness.connectAutomatically();
        FakeBackendSocket first = harness.socket();
        assertTrue(first.connected());

        harness.switchAccount();
        harness.connection().connect();

        assertEquals(1, first.closes(), "the handshake is cut short");
        assertEquals(1, harness.sockets.size(), "no second handshake until the first has closed");
        harness.settle();
        harness.connectAutomatically();
        assertEquals(2, harness.sockets.size());
        assertTrue(harness.socket().connected());
    }

    @Test
    void anAccountChangeDropsTheConnection() {
        FakeBackendSocket socket = harness.connectAsMember();

        harness.switchAccount();

        assertEquals(1, socket.closes());
        assertFalse(ConnectionManager.isConnected());
        harness.echoClientClose();
        assertFalse(ConnectionManager.hasReconnectTask());
        assertTrue(ConnectionManager.canAutoConnectNow());
        harness.connectAutomatically();
        assertEquals(2, harness.sockets.size(), "the next account connects on a socket of its own");
    }

    @Test
    void anErrorThatLeavesTheSocketOpenEndsTheSignInButKeepsTheSocket() {
        FakeBackendSocket socket = harness.connectAsMember();

        socket.error(new RuntimeException("handler failed"));
        harness.settle();

        assertFalse(ConnectionManager.isConnected());
        assertNull(harness.connection().getConnectedSince());
        assertTrue(harness.connection().isOpen());
        assertEquals(List.of(), harness.told);
        harness.connectManually();
        assertEquals(List.of("Already connected/connecting."), harness.told);
    }

    @Test
    void anErrorForgetsTheWholeSessionAsACloseDoes() {
        FakeBackendSocket socket = harness.connectAsMember();
        harness.receive("{\"type\":\"error\",\"code\":\"token_invalid\",\"message\":\"Token invalid\"}");
        assertTrue(harness.connection().isAuthFailed());

        socket.error(new java.io.IOException("Broken pipe"));
        harness.settle();

        assertFalse(harness.connection().isAuthFailed());
        assertFalse(harness.connection().isNotInGuild());
        assertFalse(ConnectionManager.isConnected());
    }

    @Test
    void aSignInThatMayWorkLaterRetriesQuietly() {
        harness.tokens.token = null;
        harness.connectAutomatically();

        harness.failToken(new AuthException(AuthErrorCode.NETWORK_FAILURE, "Backend unreachable", true));

        assertEquals(List.of(), harness.told);
        assertTrue(harness.connection().isAuthFailed());
        assertTrue(ConnectionManager.hasReconnectTask());
        assertFalse(harness.socket().connected());
    }

    @Test
    void aSignInThatCannotWorkIsShownEvenWhenNobodyAsked() {
        harness.tokens.token = null;
        harness.connectAutomatically();

        harness.failToken(new AuthException(AuthErrorCode.MINECRAFT_SESSION_INVALID, "Restart Minecraft", false));

        assertEquals(List.of("Restart Minecraft"), harness.told);
        assertFalse(ConnectionManager.hasReconnectTask());
    }

    @Test
    void anUnexpectedSignInFailureCountsAsANetworkFailureAndRetries() {
        harness.tokens.token = null;
        harness.connectAutomatically();

        harness.failToken(new IllegalStateException("socket reset"));

        assertEquals(List.of(), harness.told);
        assertTrue(ConnectionManager.hasReconnectTask());
    }

    @Test
    void anAccountThatIsNotLinkedGetsOneNoticeHoweverOftenTheModRetries() {
        harness.tokens.token = null;
        refuseAsNotLinked();

        refuseAsNotLinked();
        refuseAsNotLinked();

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
    }

    @Test
    void theLinkNoticeWaitsUntilThePlayerIsInAWorldToReadIt() {
        harness.tokens.token = null;
        Object world = harness.game.serverConnection;
        harness.game.serverConnection = null;
        refuseAsNotLinked();
        assertEquals(List.of(), linkNotices());

        harness.game.serverConnection = world;
        refuseAsNotLinked();

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
    }

    @Test
    void anAccountLinkedWhileInGameSignsInByItself() {
        harness.tokens.token = null;
        refuseAsNotLinked();

        harness.advance(RETRY_MS);
        harness.connectAutomatically();
        harness.answerToken("token");
        harness.open();
        harness.signIn();

        assertTrue(ConnectionManager.isConnected());
        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
        assertEquals("This Minecraft account is now linked to Sequoia.", harness.told.getLast());
    }

    @Test
    void aDismissedLinkNoticeStaysHiddenAfterARestart() {
        harness.tokens.token = null;
        harness.config.setLinkNoticeDismissed(ConnectionHarness.PROFILE, true);

        restart();
        refuseAsNotLinked();

        assertEquals(List.of(), linkNotices());
    }

    @Test
    void anUndismissedLinkNoticeShowsAgainAfterARestart() {
        harness.tokens.token = null;
        refuseAsNotLinked();

        restart();
        refuseAsNotLinked();

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
    }

    @Test
    void dismissingOneAccountStillTellsTheOtherOneOnThisComputer() {
        harness.tokens.token = null;
        harness.config.setLinkNoticeDismissed(ConnectionHarness.PROFILE, true);
        restart();
        refuseAsNotLinked();

        harness.switchAccount();
        harness.game.profileId = ALT;
        refuseAsNotLinked();

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
        assertTrue(harness.config.isLinkNoticeDismissed(ConnectionHarness.PROFILE));
        assertFalse(harness.config.isLinkNoticeDismissed(ALT));
    }

    @Test
    void joiningWynncraftKeepsADismissedLinkNoticeHidden() {
        harness.tokens.token = null;
        harness.config.setLinkNoticeDismissed(ConnectionHarness.PROFILE, true);

        harness.connectOnJoin();
        harness.failToken(NOT_LINKED);

        assertEquals(List.of(), harness.told);
        assertTrue(harness.config.isLinkNoticeDismissed(ConnectionHarness.PROFILE));
    }

    @Test
    void joiningWynncraftDoesNotRepeatTheLinkNotice() {
        harness.tokens.token = null;
        refuseAsNotLinked();
        harness.advance(RETRY_MS);

        harness.connectOnJoin();
        harness.failToken(NOT_LINKED);

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
    }

    @Test
    void joiningWynncraftDuringAnOutageIsQuiet() {
        harness.connectOnJoin();

        harness.socket().failToConnect("Unavailable");
        harness.settle();
        assertTrue(harness.told.isEmpty());
        assertTrue(ConnectionManager.hasReconnectTask());
    }

    @Test
    void joiningWynncraftLeavesAPlayerWhoDisconnectedAlone() {
        harness.connection().disconnectManually();
        harness.settle();
        harness.told.clear();

        harness.connectOnJoin();

        assertEquals(List.of(), harness.told);
        assertTrue(harness.tokens.pending.isEmpty());
    }

    @Test
    void pressingConnectShowsADismissedLinkNoticeAgain() {
        harness.tokens.token = null;
        harness.config.setLinkNoticeDismissed(ConnectionHarness.PROFILE, true);

        harness.connectManually();
        harness.failToken(NOT_LINKED);

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
        assertFalse(harness.config.isLinkNoticeDismissed(ConnectionHarness.PROFILE));
    }

    @Test
    void anAccountUnlinkedAfterSigningInIsToldAgainThoughItOnceDismissedTheNotice() {
        harness.tokens.token = null;
        refuseAsNotLinked();
        harness.config.setLinkNoticeDismissed(ConnectionHarness.PROFILE, true);
        harness.advance(RETRY_MS);
        harness.connectAutomatically();
        harness.answerToken("token");
        harness.open();
        harness.signIn();
        assertFalse(harness.config.isLinkNoticeDismissed(ConnectionHarness.PROFILE));

        harness.closeFromBackend(1008, "account_unlinked");
        harness.told.clear();
        refuseAsNotLinked();

        assertEquals(List.of(NOT_LINKED.getMessage()), linkNotices());
    }

    private static final java.util.UUID ALT = java.util.UUID.fromString("f1000000-0000-0000-0000-000000000002");
    private static final long RETRY_MS = 60_000;
    private static final AuthException NOT_LINKED =
            new AuthException(AuthErrorCode.ACCOUNT_NOT_LINKED, "This account is not linked", false);

    private void refuseAsNotLinked() {
        harness.advance(RETRY_MS);
        if (harness.tokens.pending.isEmpty()) {
            harness.connectAutomatically();
        }
        harness.failToken(NOT_LINKED);
    }

    private void restart() {
        harness.close();
        harness = new ConnectionHarness(config);
        harness.config.load();
        harness.tokens.token = null;
    }

    private List<String> linkNotices() {
        return harness.told.stream()
                .filter(line -> line.startsWith(NOT_LINKED.getMessage()))
                .map(line -> NOT_LINKED.getMessage())
                .toList();
    }

    @Test
    void aConnectRightAfterARefusedSignInWaitsOutTheBackoffThenRetriesByItself() {
        harness.tokens.token = null;
        harness.connectAutomatically();
        harness.failToken(new AuthException(AuthErrorCode.MINECRAFT_SESSION_INVALID, "Restart Minecraft", false));
        harness.told.clear();

        harness.connectManually();

        assertEquals(List.of("Connecting to production...", "Auth throttled. Retrying in 2s."), harness.told);
        assertEquals(1, harness.tokens.requests.size());
        assertEquals(1, harness.tokens.allowSignIns, "only the player's own Connect lifts a sign-out");
        assertTrue(ConnectionManager.hasReconnectTask(), "the retry waits");
        assertFalse(ConnectionManager.canAutoConnectNow());

        harness.advance(1_999);
        assertEquals(1, harness.tokens.requests.size());
        harness.advance(1);
        assertEquals(List.of(false, true), harness.tokens.requests, "the player's connect signs in afresh, unasked");
        assertEquals(1, harness.tokens.allowSignIns, "the held connect lifts no sign-out of its own");
        assertEquals("Connecting to production...", harness.told.getLast());
    }

    @Test
    void theSignInBackoffSpansReconnects() {
        harness.tokens.token = null;
        harness.connectAutomatically();
        harness.failToken(new AuthException(AuthErrorCode.BACKEND_UNAVAILABLE, "Backend unavailable", true));
        harness.advance(2_000);
        harness.failToken(new AuthException(AuthErrorCode.BACKEND_UNAVAILABLE, "Backend unavailable", true));

        harness.advance(3_999);
        assertEquals(2, harness.tokens.requests.size());
        harness.advance(1);
        assertEquals(3, harness.tokens.requests.size(), "four seconds after the second refusal");

        harness.answerToken("token");
        harness.open();
        harness.signIn();
        harness.closeFromBackend(1006, "");
        harness.tokens.token = "token";
        harness.advance(1_000);
        assertEquals(4, harness.tokens.requests.size(), "an accepted sign-in clears it");
    }

    @Test
    void aTokenThatArrivesAfterLeavingTheMainServerWaitsForTheTransfer() {
        harness.tokens.token = null;
        harness.connectAutomatically();
        harness.scope = WynncraftServerPolicy.Scope.UNKNOWN;

        harness.answerToken("token");

        assertFalse(harness.socket().connected());
        assertTrue(ConnectionManager.hasReconnectTask());
        harness.scope = WynncraftServerPolicy.Scope.MAIN;
        harness.tokens.token = "token";
        harness.advance(1_000);
        assertEquals(2, harness.sockets.size());
        assertTrue(harness.socket().connected());
    }

    @Test
    void aTokenThatArrivesOnABlockedServerIsDropped() {
        harness.tokens.token = null;
        harness.connectManually();
        harness.scope = WynncraftServerPolicy.Scope.BLOCKED;

        harness.answerToken("token");

        assertFalse(harness.socket().connected());
        assertFalse(ConnectionManager.hasReconnectTask());
        assertEquals(WynncraftServerPolicy.MAIN_SERVER_ONLY_MESSAGE, harness.told.getLast());
    }

    @Test
    void aSocketThatFailsToStartIsDroppedAndRetried() {
        harness.nextConnectFailure = new IllegalStateException("no route to host");

        harness.connectManually();

        assertEquals("Failed to connect: no route to host", harness.told.getLast());
        assertTrue(ConnectionManager.hasReconnectTask());
        harness.advance(1_000);
        assertEquals(2, harness.sockets.size(), "the failed socket is dropped");
        assertTrue(harness.socket().connected());
    }
}
