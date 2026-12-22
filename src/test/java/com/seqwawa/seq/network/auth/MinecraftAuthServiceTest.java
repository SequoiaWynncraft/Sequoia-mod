package com.seqwawa.seq.network.auth;

import com.seqwawa.seq.network.ApiClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftAuthServiceTest {

    @Test
    void anAccountThatIsNotLinkedReadsTheModsOwnWordsWhateverTheServerSays() {
        AuthException refused = MinecraftAuthService.mapApiException(new ApiClient.ApiException(403,
                "{\"code\":\"not_linked\",\"message\":\"Use /link with the Sierra bot in Discord, then reconnect.\"}"));

        assertEquals(AuthErrorCode.ACCOUNT_NOT_LINKED, refused.getCode());
        assertEquals("This Minecraft account is not linked to Sequoia. Link it on the website "
                        + "or with /link in Discord. Alts work too.", refused.getMessage());
        assertFalse(refused.isRetryable());
    }

    @Test
    void anyOtherRefusalKeepsTheServersWords() {
        AuthException refused = MinecraftAuthService.mapApiException(new ApiClient.ApiException(410,
                "{\"code\":\"challenge_expired\",\"message\":\"That challenge expired.\"}"));

        assertEquals("That challenge expired.", refused.getMessage());
    }

    @Test
    void validateChallengeAcceptsFreshHexServerId() {
        MinecraftAuthChallengeResponse response = new MinecraftAuthChallengeResponse(
                "123e4567-e89b-12d3-a456-426614174000",
                "0123456789abcdef0123456789abcdef01234567",
                Instant.now().plusSeconds(45), 2);

        assertEquals(response, MinecraftAuthService.validateChallenge(response));
    }

    @Test
    void validateChallengeRejectsMalformedServerId() {
        MinecraftAuthChallengeResponse response =
                new MinecraftAuthChallengeResponse("123e4567-e89b-12d3-a456-426614174000", "not-a-server-id", Instant.now().plusSeconds(45), 2);

        AuthException exception = assertThrows(AuthException.class, () -> MinecraftAuthService.validateChallenge(response));

        assertEquals(AuthErrorCode.MALFORMED_RESPONSE, exception.getCode());
    }

    @Test
    void validateChallengeRejectsExpiredChallenge() {
        MinecraftAuthChallengeResponse response = new MinecraftAuthChallengeResponse(
                "123e4567-e89b-12d3-a456-426614174000",
                "0123456789abcdef0123456789abcdef01234567",
                Instant.now().minusSeconds(1), 2);

        AuthException exception = assertThrows(AuthException.class, () -> MinecraftAuthService.validateChallenge(response));

        assertEquals(AuthErrorCode.CHALLENGE_EXPIRED, exception.getCode());
    }

    @Test
    void toStoredSessionUsesAuthoritativeBackendIdentity() {
        MinecraftAuthCompleteResponse response = new MinecraftAuthCompleteResponse(
                "backend-token",
                Instant.now().plusSeconds(300),
                new AuthenticatedMinecraftUser("123e4567-e89b-12d3-a456-426614174000", "VerifiedPlayer"));

        StoredAuthSession session = MinecraftAuthService.toStoredSession(response);

        assertEquals("backend-token", session.token());
        assertEquals("123e4567-e89b-12d3-a456-426614174000", session.minecraftUuid());
        assertEquals("VerifiedPlayer", session.minecraftUsername());
    }

    @Test
    void clearedSessionInvalidatesADeferredAuthenticationAttempt() {
        long startedFor = 7;

        assertTrue(MinecraftAuthService.isCurrentAuthenticationAttempt(startedFor, 7));
        assertFalse(MinecraftAuthService.isCurrentAuthenticationAttempt(startedFor, 8));
    }
    @Test
    void rejectsLegacyBackendBeforeSessionJoin() {
        var legacy = new MinecraftAuthChallengeResponse("123e4567-e89b-12d3-a456-426614174000",
                "0123456789abcdef0123456789abcdef01234567", Instant.now().plusSeconds(45), 0);
        assertThrows(AuthException.class, () -> MinecraftAuthService.validateChallenge(legacy));
    }

    @Test
    void actualSessionServiceReceivesOnlyDerivedProofForMainAndRaidOrigins() {
        String seed = "0123456789abcdef0123456789abcdef01234567";
        String id = "123e4567-e89b-12d3-a456-426614174000";
        var joined = new java.util.concurrent.atomic.AtomicReference<String>();
        var minecraftService = (com.mojang.authlib.minecraft.MinecraftSessionService)
                java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] {com.mojang.authlib.minecraft.MinecraftSessionService.class},
                        (proxy, method, args) -> {
                            if (!method.getName().equals("joinServer")) {
                                throw new AssertionError("Unexpected session-service operation");
                            }
                            joined.set((String) args[2]);
                            return null;
                        });
        var user = new net.minecraft.client.User("SyntheticPlayer", java.util.UUID.fromString(id),
                "synthetic-offline-fixture", java.util.Optional.empty(), java.util.Optional.empty());
        var auth = new MinecraftAuthService() {
            @Override
            net.minecraft.client.User requireLoggedInUser() { return user; }

            @Override
            com.mojang.authlib.minecraft.MinecraftSessionService resolveSessionService() {
                return minecraftService;
            }
        };
        for (String endpoint : new String[] {"https://api.seqwawa.com/api", "https://staging.seqwawa.com/api"}) {
            var challenge = new MinecraftAuthChallengeResponse(id, seed, Instant.now().plusSeconds(45), 2);
            var completion = auth.joinServer(challenge, endpoint);
            org.junit.jupiter.api.Assertions.assertNotEquals(seed, joined.get());
            assertEquals(MinecraftSessionProof.derive(endpoint, "account", id, seed, completion.client_nonce()),
                    joined.get());
            assertEquals(id, completion.challengeId());
            assertEquals("SyntheticPlayer", completion.username());
        }
        joined.set(null);
        assertThrows(AuthException.class, () -> auth.joinServer(new MinecraftAuthChallengeResponse(
                id, seed, Instant.now().minusSeconds(1), 2), "https://api.seqwawa.com/api"));
        org.junit.jupiter.api.Assertions.assertNull(joined.get());
    }

    private static final StoredAuthSession SESSION = new StoredAuthSession(
            "session-token", Instant.now().plusSeconds(86_400), "123e4567-e89b-12d3-a456-426614174000", "Player");

    @Test
    void aRequestFromAClearedSessionNeitherSignsInNorGetsAToken() {
        AtomicInteger starts = new AtomicInteger();
        var auth = new MinecraftAuthService(SESSION) {
            @Override
            public CompletableFuture<String> ensureValidToken(boolean forceRefresh) {
                starts.incrementAndGet();
                return CompletableFuture.completedFuture("token");
            }
        };
        long session = auth.sessionGeneration();
        assertEquals("token", auth.ensureSessionToken(false, session).join());

        auth.clearSession();

        assertTrue(auth.ensureSessionToken(false, session).isCompletedExceptionally());
        assertTrue(auth.ensureSessionToken(true, session).isCompletedExceptionally(),
                "nor the fresh sign-in a 401 asks for");
        assertEquals(1, starts.get());
    }

    @Test
    void aClearCannotLandBetweenTheSessionCheckAndTheStartOfASignIn() throws Exception {
        AtomicReference<Thread> clearing = new AtomicReference<>();
        var auth = new MinecraftAuthService(SESSION) {
            @Override
            public CompletableFuture<String> ensureValidToken(boolean forceRefresh) {
                Thread clear = new Thread(this::clearSession);
                clearing.set(clear);
                clear.start();
                long deadline = System.nanoTime() + 5_000_000_000L;
                while (clear.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.onSpinWait();
                assertEquals(Thread.State.BLOCKED, clear.getState(), "the clear waits for the sign-in to start");
                return CompletableFuture.completedFuture("token");
            }
        };
        long session = auth.sessionGeneration();

        auth.ensureSessionToken(false, session).join();
        clearing.get().join(5_000);

        assertFalse(clearing.get().isAlive());
        assertFalse(MinecraftAuthService.isCurrentAuthenticationAttempt(session, auth.sessionGeneration()),
                "the clear went ahead once the sign-in had started");
    }

    @Test
    void aRequestWithNoSessionNeverSignsIn() {
        AtomicInteger starts = new AtomicInteger();
        var auth = new MinecraftAuthService() {
            @Override
            public CompletableFuture<String> ensureValidToken(boolean forceRefresh) {
                starts.incrementAndGet();
                return CompletableFuture.completedFuture("token");
            }
        };

        var token = auth.ensureSessionToken(false, auth.sessionGeneration());

        var failure = assertThrows(java.util.concurrent.CompletionException.class, token::join);
        org.junit.jupiter.api.Assertions.assertInstanceOf(NotSignedInException.class, failure.getCause());
        assertEquals(0, starts.get());
    }

    @Test
    void aPlayerWhoSignedOutIsNotSignedInAgainByAnyFeature() throws Exception {
        var auth = new MinecraftAuthService(SESSION);

        auth.signOut();

        org.junit.jupiter.api.Assertions.assertNull(auth.getCurrentSession());
        assertTrue(auth.isSignedOutByUser());
        assertNotSignedIn(auth.ensureValidToken(false));
        assertNotSignedIn(auth.ensureValidToken(true));
        assertNotSignedIn(auth.beginAuthentication());
        assertNotSignedIn(auth.authenticateAgainst("https://staging.seqwawa.com/api"));
        assertEquals(AuthState.IDLE, auth.getState());
    }

    @Test
    void connectingExplicitlyEndsASignOut() throws Exception {
        var auth = new MinecraftAuthService(SESSION);
        auth.signOut();

        auth.allowSignIn();

        assertFalse(auth.isSignedOutByUser());
    }

    @Test
    void anAccountChangeLeavesTheNextAccountFreeToSignIn() throws Exception {
        var auth = new MinecraftAuthService(SESSION);
        auth.signOut();

        auth.clearSession();

        assertFalse(auth.isSignedOutByUser(), "the next account signs in as usual");
        org.junit.jupiter.api.Assertions.assertNull(auth.getCurrentSession());
    }

    @Test
    void clearingOrInvalidatingASessionIsNotASignOut() throws Exception {
        var auth = new MinecraftAuthService(SESSION);

        auth.clearSession();
        assertFalse(auth.isSignedOutByUser());

        var rejected = new MinecraftAuthService(SESSION);
        rejected.invalidateSession("session-token", AuthErrorCode.TOKEN_INVALID, "Backend rejected the stored token.");
        assertFalse(rejected.isSignedOutByUser(), "a rejected token signs in afresh");
    }

    @Test
    void aRefusalOfATokenTheSignInNoLongerHoldsEndsNothing() {
        var auth = new MinecraftAuthService(SESSION);
        assertTrue(auth.invalidateSession("session-token", AuthErrorCode.TOKEN_INVALID, "Rejected."));
        SignIn next = auth.currentSignIn();

        assertFalse(auth.invalidateSession("session-token", AuthErrorCode.TOKEN_INVALID, "Rejected."));
        assertTrue(next == auth.currentSignIn(), "the sign-in that replaced it carries on");
        assertFalse(auth.invalidateSession(null, AuthErrorCode.TOKEN_INVALID, "Rejected."), "a socket with no token");
    }

    @Test
    void aTokenSpeaksForTheSignInOnlyUntilItEnds() {
        var auth = new MinecraftAuthService(SESSION);
        assertTrue(auth.holdsToken("session-token"));
        assertFalse(auth.holdsToken("another-token"));
        assertFalse(auth.holdsToken(null), "a socket with no token holds none");

        auth.clearSession();

        assertFalse(auth.holdsToken("session-token"));
    }

    private static void assertNotSignedIn(CompletableFuture<?> future) {
        assertTrue(future.isCompletedExceptionally(), "fails at once, without starting a sign-in");
        var failure = assertThrows(java.util.concurrent.CompletionException.class, future::join);
        org.junit.jupiter.api.Assertions.assertInstanceOf(NotSignedInException.class, failure.getCause());
    }
}
