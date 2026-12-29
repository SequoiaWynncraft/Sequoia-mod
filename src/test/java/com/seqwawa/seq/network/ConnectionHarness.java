package com.seqwawa.seq.network;

import com.google.gson.JsonObject;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.config.ConfigManager;
import com.seqwawa.seq.config.TestConfigs;
import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.network.auth.AuthErrorCode;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

final class ConnectionHarness implements AutoCloseable {

    static final UUID PROFILE = UUID.fromString("f1000000-0000-0000-0000-000000000001");
    static final String MEMBER = "Sequoian";
    static final String TREASURY = "cinfrascitizen";
    static final String TREASURY_NONCE = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYX";

    final AtomicLong nowMs = new AtomicLong(5_000_000L);
    final TickQueue gameThread = new TickQueue(nowMs::get);
    final List<String> told = new ArrayList<>();
    final List<Notice> notices = new ArrayList<>();
    final Tokens tokens = new Tokens();
    final Game game = new Game();
    final List<FakeBackendSocket> sockets = new ArrayList<>();
    final List<Runnable> heldProofs = new ArrayList<>();
    boolean holdProofs;
    RuntimeException nextConnectFailure;
    volatile WynncraftServerPolicy.Scope scope = WynncraftServerPolicy.Scope.MAIN;

    final ConfigManager config;
    private final ConfigManager previousConfig;

    ConnectionHarness(Path configDirectory) {
        previousConfig = SeqClient.configManager;
        config = TestConfigs.in(configDirectory);
        SeqClient.configManager = config;
        ConnectionManager.useEnvironment(environment(configDirectory));
    }

    @Override
    public void close() {
        ConnectionManager.resetForTest();
        SeqClient.configManager = previousConfig;
    }

    private ConnectionEnvironment environment(Path configDirectory) {
        return new ConnectionEnvironment(
                () -> scope,
                nowMs::get,
                new FollowingClock(),
                configDirectory.resolve("reports.json"),
                new ConnectionEnvironment.Scheduler() {
                    @Override
                    public void execute(Runnable task) {
                        gameThread.execute(task);
                    }

                    @Override
                    public ConnectionEnvironment.Cancellable after(long delayMs, Runnable task) {
                        return gameThread.after(delayMs, task)::cancel;
                    }
                },
                notice -> {
                    notices.add(notice);
                    told.add(notice.text());
                },
                tokens,
                (uri, listener) -> {
                    FakeBackendSocket socket = new FakeBackendSocket(uri, listener);
                    socket.connectFailure = nextConnectFailure;
                    nextConnectFailure = null;
                    sockets.add(socket);
                    return socket;
                },
                game,
                task -> {
                    if (holdProofs) {
                        heldProofs.add(task);
                    } else {
                        task.run();
                    }
                });
    }

    ConnectionManager connection() {
        return ConnectionManager.getInstance();
    }

    void settle() {
        for (int i = 0; i < 100; i++) {
            if (gameThread.runDue() == 0) {
                return;
            }
        }
        throw new AssertionError("The game thread never went quiet");
    }

    void advance(long ms) {
        nowMs.addAndGet(ms);
        settle();
    }

    void connectAutomatically() {
        connection().connect();
        settle();
    }

    void connectManually() {
        connection().connectManually();
        settle();
    }

    void connectOnJoin() {
        connection().connectOnJoin();
        settle();
    }

    void runHeldProofs() {
        List<Runnable> proofs = List.copyOf(heldProofs);
        heldProofs.clear();
        proofs.forEach(Runnable::run);
        settle();
    }

    FakeBackendSocket socket() {
        if (sockets.isEmpty()) {
            throw new AssertionError("No socket was made");
        }
        return sockets.getLast();
    }

    List<String> sentTypes() {
        return sockets.isEmpty() ? List.of() : socket().sentTypes();
    }

    void clearSent() {
        if (!sockets.isEmpty()) {
            socket().clearSent();
        }
    }

    FakeBackendSocket open() {
        FakeBackendSocket socket = socket();
        socket.open();
        settle();
        return socket;
    }

    void receive(String message) {
        socket().receive(message);
        settle();
    }

    void signIn() {
        receive("{\"type\":\"authenticated\",\"discord_username\":\"sequoian\",\"guild_rank_tracking_supported\":true,"
                + "\"guild_join_supported\":true}");
    }

    void confirmMembership(String... connectedUsers) {
        StringBuilder users = new StringBuilder();
        for (String user : connectedUsers) {
            if (!users.isEmpty()) users.append(',');
            users.append('"').append(user).append('"');
        }
        receive("{\"type\":\"connected_users\",\"users\":[" + users + "]}");
    }

    void rejectMembership() {
        receive("{\"type\":\"error\",\"code\":\"not_in_guild\",\"message\":\"This feature is limited to Sequoia members\"}");
    }

    void challengeTreasury() {
        receive("{\"type\":\"treasury_auth_challenge\",\"nonce\":\"" + TREASURY_NONCE + "\",\"proof_version\":2}");
    }

    void acceptTreasuryProof() {
        JsonObject response = socket().lastSent(TreasuryAuthResponse.TYPE);
        if (response == null) {
            throw new AssertionError("The client sent no Treasury session proof");
        }
        receive("{\"type\":\"treasury_authenticated\",\"nonce\":\"" + response.get("nonce").getAsString()
                + "\",\"client_nonce\":\"" + response.get("client_nonce").getAsString() + "\"}");
    }

    FakeBackendSocket connectAsTreasury() {
        game.username = TREASURY;
        connectAutomatically();
        FakeBackendSocket socket = open();
        challengeTreasury();
        acceptTreasuryProof();
        return socket;
    }

    void answerToken(String token) {
        tokens.pending.removeFirst().complete(token);
        settle();
    }

    void failToken(Throwable failure) {
        tokens.pending.removeFirst().completeExceptionally(failure);
        settle();
    }

    FakeBackendSocket connectAsMember() {
        connectAutomatically();
        FakeBackendSocket socket = open();
        signIn();
        confirmMembership(MEMBER);
        return socket;
    }

    void signOut() {
        tokens.signedOutByUser = true;
        tokens.endSession();
    }

    void switchAccount() {
        ConnectionManager.resetForAccountChange();
        tokens.endSession();
    }

    void closeFromBackend(int code, String reason) {
        socket().closeFromBackend(code, reason);
        settle();
    }

    void echoClientClose() {
        socket().echoClientClose();
        settle();
    }

    static final class Tokens implements ConnectionEnvironment.Tokens {
        final List<Boolean> requests = new ArrayList<>();
        final Deque<CompletableFuture<String>> pending = new ArrayDeque<>();
        final List<AuthErrorCode> invalidations = new ArrayList<>();
        String token = "session-token";
        boolean signedOutByUser;
        String signedInUsername;
        UUID signedInProfile = PROFILE;
        long session;
        int allowSignIns;
        private final java.util.Map<Long, List<Runnable>> sessionEnds = new java.util.HashMap<>();

        void endSession() {
            List<Runnable> ended = sessionEnds.getOrDefault(session, List.of());
            sessionEnds.remove(session);
            session++;
            ended.forEach(Runnable::run);
        }

        @Override
        public CompletableFuture<String> ensureValidToken(boolean forceRefresh) {
            requests.add(forceRefresh);
            if (token != null) {
                return CompletableFuture.completedFuture(token);
            }
            CompletableFuture<String> request = new CompletableFuture<>();
            pending.add(request);
            return request;
        }

        @Override
        public void invalidateSession(String token, AuthErrorCode code, String message) {
            invalidations.add(code);
            endSession();
        }

        @Override
        public void allowSignIn() {
            allowSignIns++;
            signedOutByUser = false;
        }

        @Override
        public boolean isSignedOutByUser() {
            return signedOutByUser;
        }

        @Override
        public String signedInUsername() {
            return signedInUsername;
        }

        @Override
        public boolean signedInAs(UUID account) {
            return account.equals(signedInProfile);
        }

        @Override
        public long sessionId() {
            return session;
        }

        @Override
        public void whenSessionEnds(long sessionId, Runnable action) {
            if (sessionId == session) {
                sessionEnds.computeIfAbsent(sessionId, ignored -> new ArrayList<>()).add(action);
            } else {
                action.run();
            }
        }
    }

    static final class Game implements ConnectionEnvironment.Game {
        String username = MEMBER;
        UUID profileId = PROFILE;
        Object serverConnection = new Object();
        Object account = new Object();
        boolean inServerQueue;
        WynnClassType classType;
        final List<String> partyFinderErrors = new ArrayList<>();
        final List<Object> partyFinderErrorConnections = new ArrayList<>();
        final List<long[]> storageSnapshots = new ArrayList<>();
        final List<String> joinedServerIds = new ArrayList<>();
        AuthenticationException joinFailure;

        @Override
        public String minecraftUsername() {
            return username;
        }

        @Override
        public UUID profileId() {
            return profileId;
        }

        @Override
        public Object serverConnection() {
            return serverConnection;
        }

        @Override
        public Object account() {
            return account;
        }

        @Override
        public boolean inServerQueue() {
            return inServerQueue;
        }

        @Override
        public WynnClassType localClassType() {
            return classType;
        }

        @Override
        public void showPartyFinderError(String message, Object heardOn) {
            partyFinderErrors.add(message);
            partyFinderErrorConnections.add(heardOn);
        }

        @Override
        public void applyGuildStorageSnapshot(long emeraldCurrent, long emeraldMax, long aspectCurrent, long aspectMax) {
            storageSnapshots.add(new long[] {emeraldCurrent, emeraldMax, aspectCurrent, aspectMax});
        }

        @Override
        public void joinMinecraftSession(String serverId) throws AuthenticationException {
            joinedServerIds.add(serverId);
            if (joinFailure != null) {
                throw joinFailure;
            }
        }
    }

    private final class FollowingClock extends Clock {
        private static final long EPOCH_OFFSET_MS = Instant.parse("2026-11-18T12:00:00Z").toEpochMilli();

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(EPOCH_OFFSET_MS + nowMs.get());
        }
    }
}
