package com.seqwawa.seq.network;

import com.mojang.authlib.exceptions.AuthenticationException;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.GuildStorageTracker;
import com.seqwawa.seq.managers.ServerQueueDetector;
import com.seqwawa.seq.managers.TreasuryOutManager;
import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.network.auth.AuthErrorCode;
import com.seqwawa.seq.network.auth.MinecraftAuthService;
import com.seqwawa.seq.network.auth.StoredAuthSession;
import com.seqwawa.seq.session.EndReason;
import com.seqwawa.seq.session.Session;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.utils.WynnClassCache;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.player.LocalPlayer;

record ConnectionEnvironment(
        Supplier<WynncraftServerPolicy.Scope> serverScope,
        LongSupplier clockMs,
        Clock wallClock,
        Path reportsFile,
        Scheduler scheduler,
        Notifier notifier,
        Tokens tokens,
        BackendSocket.Factory sockets,
        Game game,
        Executor sessionProofs) {

    ConnectionEnvironment {
        Objects.requireNonNull(serverScope, "serverScope");
        Objects.requireNonNull(clockMs, "clockMs");
        Objects.requireNonNull(wallClock, "wallClock");
        Objects.requireNonNull(scheduler, "scheduler");
        Objects.requireNonNull(notifier, "notifier");
        Objects.requireNonNull(tokens, "tokens");
        Objects.requireNonNull(sockets, "sockets");
        Objects.requireNonNull(game, "game");
        Objects.requireNonNull(sessionProofs, "sessionProofs");
    }

    @FunctionalInterface
    interface Cancellable {
        void cancel();
    }

    interface Scheduler {

        void execute(Runnable task);

        Cancellable after(long delayMs, Runnable task);
    }

    interface Notifier {

        void show(Notice notice);
    }

    interface Tokens {

        CompletableFuture<String> ensureValidToken(boolean forceRefresh);

        void invalidateSession(String token, AuthErrorCode code, String message);

        void allowSignIn();

        boolean isSignedOutByUser();

        String signedInUsername();

        boolean signedInAs(UUID account);

        long sessionId();

        void whenSessionEnds(long sessionId, Runnable action);
    }

    interface Game {

        String minecraftUsername();

        UUID profileId();

        Object serverConnection();

        Object account();

        boolean inServerQueue();

        WynnClassType localClassType();

        void showPartyFinderError(String message, Object heardOn);

        void applyGuildStorageSnapshot(long emeraldCurrent, long emeraldMax, long aspectCurrent, long aspectMax);

        void joinMinecraftSession(String serverId) throws AuthenticationException;
    }

    static ConnectionEnvironment inGame() {
        return new ConnectionEnvironment(
                WynncraftServerPolicy::currentScope,
                Clocks::monotonicMillis,
                Clock.systemUTC(),
                Path.of("config", "sequoia-reports-" + BuildConfig.ENVIRONMENT + ".json"),
                new GameScheduler(),
                new ChatNotifier(),
                new AuthServiceTokens(),
                JdkBackendSocket::new,
                new MinecraftGame(),
                Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "seq-treasury-auth");
                    t.setDaemon(true);
                    return t;
                }));
    }

    private static final class GameScheduler implements Scheduler {

        @Override
        public void execute(Runnable task) {
            ClientThread.execute(task);
        }

        @Override
        public Cancellable after(long delayMs, Runnable task) {
            return ClientThread.after(Duration.ofMillis(delayMs), task)::cancel;
        }
    }

    private static final class ChatNotifier implements Notifier {

        @Override
        public void show(Notice notice) {
            NoticeLines.show(notice);
        }
    }

    private static final class AuthServiceTokens implements Tokens {

        @Override
        public CompletableFuture<String> ensureValidToken(boolean forceRefresh) {
            return SeqClient.authService.ensureValidToken(forceRefresh);
        }

        @Override
        public void invalidateSession(String token, AuthErrorCode code, String message) {
            SessionManager.getInstance().end(new EndReason.TokenRejected(token, code, message));
        }

        @Override
        public void allowSignIn() {
            MinecraftAuthService auth = SeqClient.authService;
            if (auth != null) {
                auth.allowSignIn();
            }
        }

        @Override
        public boolean isSignedOutByUser() {
            MinecraftAuthService auth = SeqClient.authService;
            return auth != null && auth.isSignedOutByUser();
        }

        @Override
        public String signedInUsername() {
            StoredAuthSession signedIn = SeqClient.authService.getCurrentSession();
            return signedIn == null ? null : signedIn.minecraftUsername();
        }

        @Override
        public boolean signedInAs(UUID account) {
            StoredAuthSession session = SeqClient.authService.getCurrentSession();
            return session != null && account != null && account.toString().equalsIgnoreCase(session.minecraftUuid());
        }

        @Override
        public long sessionId() {
            return SeqClient.authService.sessionGeneration();
        }

        @Override
        public void whenSessionEnds(long sessionId, Runnable action) {
            Session session = SessionManager.getInstance().current();
            if (session.id() == sessionId) {
                session.whenEnded("connection", action);
            } else {
                ClientThread.execute(action);
            }
        }
    }

    private static final class MinecraftGame implements Game {

        @Override
        public String minecraftUsername() {
            User user = Minecraft.getInstance().getUser();
            return user == null ? null : user.getName();
        }

        @Override
        public UUID profileId() {
            User user = Minecraft.getInstance().getUser();
            return user == null ? null : user.getProfileId();
        }

        @Override
        public Object serverConnection() {
            // Called on the socket's thread for every frame. getConnection() reads the player
            // twice, and the world can be torn down in between; read it once.
            LocalPlayer player = Minecraft.getInstance().player;
            return player == null ? null : player.connection;
        }

        @Override
        public Object account() {
            return Minecraft.getInstance().getUser();
        }

        @Override
        public boolean inServerQueue() {
            return ServerQueueDetector.isInQueue();
        }

        @Override
        public WynnClassType localClassType() {
            return WynnClassCache.resolveLocalClassType();
        }

        @Override
        public void showPartyFinderError(String message, Object heardOn) {
            SeqClient.getPartyFinderManager().pushUiError(message, heardOn);
        }

        @Override
        public void applyGuildStorageSnapshot(long emeraldCurrent, long emeraldMax, long aspectCurrent, long aspectMax) {
            GuildStorageTracker.getInstance().applyRemoteSnapshot(emeraldCurrent, emeraldMax, aspectCurrent, aspectMax);
        }

        @Override
        public void joinMinecraftSession(String serverId) throws AuthenticationException {
            Minecraft minecraft = Minecraft.getInstance();
            User user = minecraft.getUser();
            if (user == null
                    || !TreasuryOutManager.isTreasuryMinecraftAccount(user.getName())
                    || user.getProfileId() == null
                    || user.getAccessToken() == null
                    || user.getAccessToken().isBlank()) {
                throw new IllegalStateException("The active Minecraft session is not eligible for Treasury OUT.");
            }
            minecraft.services()
                    .sessionService()
                    .joinServer(user.getProfileId(), user.getAccessToken(), serverId);
        }
    }
}
