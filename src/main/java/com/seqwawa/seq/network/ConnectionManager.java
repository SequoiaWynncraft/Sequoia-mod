package com.seqwawa.seq.network;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.seqwawa.seq.accessors.NotificationAccessor;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.ConfigManager;
import com.seqwawa.seq.images.BridgeMedia;
import com.seqwawa.seq.managers.GuildRankEventParser;
import com.seqwawa.seq.managers.LiveWarState;
import com.seqwawa.seq.managers.TreasuryOutManager;
import com.seqwawa.seq.model.BombShareType;
import com.seqwawa.seq.model.ChatItemPreview;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.DiscordMention;
import com.seqwawa.seq.model.DiscordReply;
import com.seqwawa.seq.model.DiscordSticker;
import com.seqwawa.seq.model.GuildWarQueueCancellation;
import com.seqwawa.seq.model.GuildWarQueueSubmission;
import com.seqwawa.seq.model.GuildWarSubmission;
import com.seqwawa.seq.model.WarStatusUpdate;
import com.seqwawa.seq.model.WarTowerUpdate;
import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.model.war.WarState;
import com.seqwawa.seq.network.auth.AuthErrorCode;
import com.seqwawa.seq.network.auth.AuthException;
import com.seqwawa.seq.utils.SeqPalette;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

public final class ConnectionManager {

    private static final Gson GSON = new Gson();
    private static final Gson WAR_GSON = ApiClient.newGson();
    private static final URI LINKED_ACCOUNTS_PAGE = URI.create("https://seqwawa.com/account/settings");
    private static final String DISMISS_LINK_NOTICE_COMMAND = "/seq _dismiss-unlinked";
    // Java UTF-16 units after trim(), matching the backend guild_chat contract.
    private static final int MAX_GUILD_CHAT_MESSAGE_LENGTH = 400;
    private static final long PRIVILEGED_SEND_THROTTLE_MS = 50;
    private static final Pattern MC_USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final Pattern URL_PATTERN = Pattern.compile("^(https?://).+", Pattern.CASE_INSENSITIVE);
    private static final Pattern INVITE_TOKEN =
            Pattern.compile("(\"invite_?token\"\\s*:\\s*\")(?:[^\"\\\\]|\\\\.)*", Pattern.CASE_INSENSITIVE);
    static final int MAX_CONSECUTIVE_AUTH_REJECTIONS = 3;
    private static final int NORMAL_CLOSE = 1000;
    private static final int CLOSE_TO_REAUTHENTICATE = 4001;
    private static final long NO_SESSION = -1;

    private static final ConnectionEnvironment GAME = ConnectionEnvironment.inGame();
    private static volatile ConnectionManager instance;
    private static final Map<Inbound<?>, List<Predicate<Object>>> listeners = new ConcurrentHashMap<>();

    private final ConnectionEnvironment env;

    private volatile State state = State.IDLE;
    private volatile Attempt attempt;
    private ConnectionEnvironment.Cancellable waiting;
    private Hold hold = Hold.NONE;
    private int reconnects;
    private long outageStarted;
    private boolean outageReported;
    private int authRejections;
    private long watchedSession = NO_SESSION;
    private long heldConnectFor = NO_SESSION;
    private final Set<UUID> toldNotLinked = new HashSet<>();

    private final SignInBackoff signInBackoff;
    private final RepeatedNotice otherErrors;
    private final LiveWarState warState;
    private final PendingReports reports;
    private final GuildWarOutboundQueue pendingGuildWarEvents = new GuildWarOutboundQueue();
    private final GuildRankObservationQueue guildRankObservations = new GuildRankObservationQueue();
    private final Map<String, Integer> versionRejectionCounts = new ConcurrentHashMap<>();
    private volatile long nextPrivilegedSendAtMs;

    public static ConnectionManager getInstance() {
        ConnectionManager current = instance;
        if (current != null) {
            return current;
        }
        synchronized (ConnectionManager.class) {
            if (instance == null) {
                instance = new ConnectionManager(GAME);
            }
            return instance;
        }
    }

    private ConnectionManager(ConnectionEnvironment env) {
        this.env = env;
        reports = new PendingReports(env.reportsFile(), env.wallClock());
        signInBackoff = new SignInBackoff(env.clockMs());
        warState = new LiveWarState(env.clockMs());
        otherErrors = new RepeatedNotice(Duration.ofMinutes(10).toMillis(), env.clockMs());
    }

    public static LiveWarState warState() {
        return getInstance().warState;
    }

    static void useEnvironment(ConnectionEnvironment env) {
        listeners.clear();
        instance = new ConnectionManager(Objects.requireNonNull(env, "env"));
    }

    static void resetForTest() {
        listeners.clear();
        instance = null;
    }

    public void connect() {
        step(new Event.Connect(false));
    }

    public void connectOnJoin() {
        if (canAutoConnectNow()) {
            connect();
        }
    }

    public void connectManually() {
        env.tokens().allowSignIn();
        SeqClient.configManager.setLinkNoticeDismissed(env.game().profileId(), false);
        step(new Event.Connect(true));
    }

    public void disconnect() {
        step(new Event.Disconnect(Stop.CODE));
    }

    public void disconnectManually() {
        step(new Event.Disconnect(Stop.PLAYER));
    }

    public static void disconnectForBlockedServer() {
        ConnectionManager current = getInstance();
        if (current.state != State.IDLE && current.currentScope() == WynncraftServerPolicy.Scope.BLOCKED) {
            current.step(new Event.Disconnect(Stop.BLOCKED_SERVER));
        }
    }

    public static void resetForAccountChange() {
        ConnectionManager current = getInstance();
        current.pendingGuildWarEvents.clear();
        if (current.hold == Hold.BACKEND) {
            current.hold = Hold.NONE;
        }
        current.reconnects = 0;
        current.authRejections = 0;
        current.signInBackoff.reset();
        Attempt latest = current.attempt;
        if (latest != null) {
            latest.bombSharePrompts.clear();
        }
    }

    public static void dropPendingWarEvents() {
        getInstance().pendingGuildWarEvents.clear();
    }

    public static boolean canAutoConnectNow() {
        ConnectionManager current = getInstance();
        return current.state == State.IDLE && !current.isAutomaticConnectSuppressed();
    }

    public static boolean isAutoConnectSuppressedByManualDisconnect() {
        return getInstance().hold == Hold.PLAYER;
    }

    static boolean hasReconnectTask() {
        return getInstance().state == State.WAITING;
    }

    private boolean isAutomaticConnectSuppressed() {
        return hold != Hold.NONE || env.tokens().isSignedOutByUser();
    }

    private WynncraftServerPolicy.Scope currentScope() {
        return env.serverScope().get();
    }

    private enum State {
        IDLE,
        SIGNING_IN,
        CONNECTING,
        OPEN,
        CLOSING,
        WAITING
    }

    private enum Hold { NONE, PLAYER, BACKEND }

    private enum Standing {
        NONE,
        PROBING,
        MEMBER,
        NON_MEMBER,
        REFUSED,
        NOT_IN_GUILD
    }

    private enum Stop { PLAYER, BLOCKED_SERVER, CODE }

    private sealed interface Event {
        record Connect(boolean playerAsked) implements Event {}

        record Disconnect(Stop why) implements Event {}

        record TokenReady(Attempt attempt, String token, Throwable failure) implements Event {}

        record Opened(Attempt attempt) implements Event {}

        record Frame(Attempt attempt, String text, Object serverConnection, Object account) implements Event {}

        record Failed(Attempt attempt, Exception error) implements Event {}

        record Closed(Attempt attempt, int code, String reason, boolean remote, boolean byClient) implements Event {}

        record SessionEnded(long session) implements Event {}

        record TimeUp(Runnable then) implements Event {}
    }

    private void step(Event event) {
        ClientThread.check("ConnectionManager");
        switch (event) {
            case Event.Connect connect -> connect(connect.playerAsked());
            case Event.Disconnect disconnect -> disconnect(disconnect.why());
            case Event.TokenReady ready when isCurrent(ready.attempt(), State.SIGNING_IN) ->
                    tokenReady(ready.attempt(), ready.token(), ready.failure());
            case Event.Opened opened when isCurrent(opened.attempt(), State.CONNECTING) -> opened(opened.attempt());
            case Event.Frame frame when isCurrent(frame.attempt(), State.OPEN) ->
                    handleMessage(frame.attempt(), frame.text(), frame.serverConnection(), frame.account());
            case Event.Frame frame -> settleTreasuryReply(frame.text());
            case Event.Failed failed when isLive(failed.attempt()) -> failed(failed.attempt(), failed.error());
            case Event.Closed closed when isLive(closed.attempt()) ->
                    closed(closed.attempt(), closed.code(), closed.reason(), closed.remote(), closed.byClient());
            case Event.SessionEnded ended -> {
                warState.clear();
                if (heldConnectFor == ended.session()) {
                    heldConnectFor = NO_SESSION;
                    cancelWait();
                }
                if (isLive(attempt) && attempt.session == ended.session()) {
                    SeqClient.LOGGER.info("[WebSocket] Closing the connection of a session that ended");
                    end(attempt);
                }
            }
            case Event.TimeUp timeUp when state == State.WAITING -> {
                waiting = null;
                state = State.IDLE;
                timeUp.then().run();
            }
            default -> SeqClient.LOGGER.debug(
                    "[WebSocket] {} changes nothing in state {}", event.getClass().getSimpleName(), state);
        }
    }

    private boolean isCurrent(Attempt candidate, State expected) {
        return candidate == attempt && state == expected;
    }

    private boolean isLive(Attempt candidate) {
        return candidate != null && candidate == attempt && state != State.IDLE && state != State.WAITING;
    }

    private void connect(boolean playerAsked) {
        if (playerAsked) {
            hold = Hold.NONE;
            authRejections = 0;
        } else if (isAutomaticConnectSuppressed()) {
            SeqClient.LOGGER.info("[WebSocket] Skipping automatic connect until the player connects explicitly");
            return;
        }
        WynncraftServerPolicy.Scope scope = currentScope();
        if (scope != WynncraftServerPolicy.Scope.MAIN) {
            if (state == State.SIGNING_IN) {
                state = State.IDLE;
            }
            if (scope == WynncraftServerPolicy.Scope.BLOCKED) {
                cancelWait();
                if (isLive(attempt)) {
                    attempt.reconnect = false;
                }
                if (playerAsked) {
                    notify(NoticeTopic.CONNECTION.normal(WynncraftServerPolicy.MAIN_SERVER_ONLY_MESSAGE));
                }
                SeqClient.LOGGER.info("[WebSocket] Blocking connection outside main Wynncraft host");
            } else {
                if (playerAsked) {
                    notify(NoticeTopic.CONNECTION.normal("Waiting until Wynncraft server transfer finishes."));
                }
                SeqClient.LOGGER.info("[WebSocket] Delaying connection until Wynncraft host is confirmed");
            }
            return;
        }
        Attempt live = isLive(attempt) ? attempt : null;
        if (live != null && (state == State.CLOSING || live.socket.isClosing())) {
            if (playerAsked) {
                holdConnect();
            }
            SeqClient.LOGGER.info("[WebSocket] Holding connect until the socket's close is handled playerAsked={}", playerAsked);
            return;
        }
        SeqClient.LOGGER.info("[WebSocket] connect playerAsked={} state={} configuredUrl={}", playerAsked, state, BuildConfig.WS_URL);
        if (live != null) {
            if (state != State.OPEN) {
                live.reporting = playerAsked;
            }
            if (playerAsked) {
                notify(NoticeTopic.CONNECTION.normal("Already connected/connecting."));
            }
            return;
        }
        cancelWait();
        if (playerAsked) {
            notify(NoticeTopic.CONNECTION.normal("Connecting to " + BuildConfig.ENVIRONMENT + "..."));
        }
        boolean treasury = shouldUseTreasuryOnlyConnection(env.game().minecraftUsername());
        long throttledMs = treasury ? 0 : signInBackoff.waitMs();
        if (throttledMs > 0) {
            SeqClient.LOGGER.warn("[WebSocket] Auth attempt throttled waitMs={}", throttledMs);
            if (playerAsked) {
                notify(NoticeTopic.CONNECTION.normal("Auth throttled. Retrying in " + Math.max(1, throttledMs / 1000) + "s."));
                holdConnect();
            }
            waitThen(throttledMs, playerAsked ? this::runHeldConnect : () -> connect(false));
            return;
        }
        Attempt next = new Attempt(treasury, playerAsked);
        attempt = next;
        next.session = env.tokens().sessionId();
        next.account = env.game().profileId();
        watch(next.session);
        if (treasury) {
            state = State.CONNECTING;
            connectSocket(next, null);
            return;
        }
        state = State.SIGNING_IN;
        env.tokens()
                .ensureValidToken(playerAsked)
                .whenComplete((token, failure) ->
                        env.scheduler().execute(() -> step(new Event.TokenReady(next, token, failure))));
    }

    private void holdConnect() {
        heldConnectFor = env.tokens().sessionId();
        watch(heldConnectFor);
    }

    private void runHeldConnect() {
        if (heldConnectFor != NO_SESSION) {
            heldConnectFor = NO_SESSION;
            connect(true);
        }
    }

    private void watch(long session) {
        if (session != watchedSession) {
            watchedSession = session;
            env.tokens().whenSessionEnds(session, () -> step(new Event.SessionEnded(session)));
        }
    }

    private void disconnect(Stop why) {
        reconnects = 0;
        if (why == Stop.PLAYER) {
            hold = Hold.PLAYER;
        }
        Attempt live = isLive(attempt) ? attempt : null;
        boolean open = live != null && live.socket.isOpen();
        boolean connecting = state == State.SIGNING_IN || state == State.CONNECTING;
        SeqClient.LOGGER.info("[WebSocket] disconnect why={} state={} open={}", why, state, open);
        cancelWait();
        if (live != null) {
            end(live);
        }
        if (why == Stop.PLAYER) {
            warState.clear();
            notify(NoticeTopic.CONNECTION.normal(open ? "Disconnected" : "Not connected"));
        } else if (why == Stop.BLOCKED_SERVER && (open || connecting)) {
            notify(NoticeTopic.CONNECTION.normal(WynncraftServerPolicy.MAIN_SERVER_ONLY_MESSAGE));
        }
    }

    private void end(Attempt ended) {
        ended.retired = true;
        ended.reconnect = false;
        ended.reporting = false;
        heldConnectFor = NO_SESSION;
        ended.drop();
        if (state == State.CONNECTING || state == State.OPEN && ended.socket.isOpen()) {
            closeFromClient(ended, NORMAL_CLOSE, "");
        } else if (state != State.CLOSING) {
            state = State.IDLE;
        }
    }

    private void closeFromClient(Attempt closing, int code, String reason) {
        state = State.CLOSING;
        endWarState(closing.standing == Standing.REFUSED || closing.standing == Standing.NOT_IN_GUILD);
        closing.socket.close(code, reason);
    }

    private void tokenReady(Attempt signingIn, String token, Throwable failure) {
        if (failure != null) {
            AuthException authException = unwrapAuthException(failure);
            signingIn.standing = Standing.REFUSED;
            signInBackoff.recordFailure();
            SeqClient.LOGGER.warn(
                    "[WebSocket] Failed to obtain backend auth token code={} message={}",
                    authException.getStableCode(),
                    authException.getMessage(),
                    authException);
            if (authException.getCode() == AuthErrorCode.ACCOUNT_NOT_LINKED) {
                notifyNotLinked(signingIn, authException.getMessage());
            } else {
                signingIn.reportFailure(authException.getMessage(), !authException.isRetryable());
            }
            signingIn.reporting = false;
            state = State.IDLE;
            if (!authException.isRetryable()) {
                warState.clear();
            } else if (signingIn.reconnect) {
                scheduleReconnect();
            }
            return;
        }
        notifyLinked(env.game().profileId());
        WynncraftServerPolicy.Scope scope = currentScope();
        if (scope != WynncraftServerPolicy.Scope.MAIN) {
            state = State.IDLE;
            if (scope == WynncraftServerPolicy.Scope.BLOCKED) {
                signingIn.report(NoticeTopic.CONNECTION.normal(WynncraftServerPolicy.MAIN_SERVER_ONLY_MESSAGE));
            } else if (signingIn.reconnect) {
                scheduleReconnect();
            }
            signingIn.reporting = false;
            return;
        }
        signingIn.token = token;
        signingIn.reporterVerified = env.tokens().signedInAs(signingIn.account);
        state = State.CONNECTING;
        connectSocket(signingIn, token);
    }

    private void connectSocket(Attempt connecting, String token) {
        try {
            connecting.socket.connect(buildHandshakeHeaders(token));
        } catch (RuntimeException exception) {
            SeqClient.LOGGER.error("[WebSocket] Failed to connect", exception);
            connecting.report(NoticeTopic.CONNECTION.error("Failed to connect: " + exception.getMessage()));
            connecting.reporting = false;
            state = State.IDLE;
            scheduleReconnect();
        }
    }

    private void opened(Attempt opened) {
        SeqClient.LOGGER.info("[WebSocket] onOpen configuredUrl={} clientUri={}", BuildConfig.WS_URL, opened.socket.uri());
        state = State.OPEN;
        env.scheduler().after(20_000, () -> {
            if (isCurrent(opened, State.OPEN) && opened.connectedSince == null && opened.reconnect) {
                closeFromClient(opened, NORMAL_CLOSE, "Sign-in timed out");
            }
        });
        if (opened.treasury) {
            opened.report(NoticeTopic.CONNECTION.normal("Connected for Treasury OUT. Verifying the cinfrascitizen Minecraft session..."));
            return;
        }
        String username = env.tokens().signedInUsername();
        opened.report(NoticeTopic.CONNECTION.normal(username != null && !username.isBlank()
                ? "Connected websocket for " + username + ". Waiting for backend authentication..."
                : "Connected websocket to " + BuildConfig.ENVIRONMENT + ". Waiting for backend authentication..."));
    }

    private void failed(Attempt failing, Exception error) {
        SeqClient.LOGGER.error(
                "[WebSocket] onError state={} standing={} message={}",
                state,
                failing.standing,
                error != null ? error.getMessage() : "null",
                error);
        failing.resetSession();
        failing.report(NoticeTopic.CONNECTION.error("Connection error: " + (error != null ? error.getMessage() : "unknown")));
        failing.reporting = false;
    }

    private void closed(Attempt closing, int code, String reason, boolean remote, boolean byClient) {
        SeqClient.LOGGER.info(
                "[WebSocket] onClose code={} reason='{}' remote={} byClient={} retired={} reconnect={}",
                code,
                reason,
                remote,
                byClient,
                closing.retired,
                closing.reconnect);
        closing.drop();
        state = State.IDLE;
        BackendCloseClassifier.Kind kind = BackendCloseClassifier.classify(code, reason, byClient || closing.retired);
        endWarState(kind.isRefusal());
        handleBackendClose(closing, kind);
        if (closing.reconnect && (byClient || shouldReconnectAfterClose(code, remote))) {
            SeqClient.LOGGER.info("[WebSocket] Scheduling reconnect after close code={} remote={}", code, remote);
            scheduleReconnect();
        } else {
            SeqClient.LOGGER.info("[WebSocket] Reconnect not scheduled code={} remote={}", code, remote);
            closing.reporting = false;
        }
        runHeldConnect();
    }

    private void endWarState(boolean refused) {
        if (refused) {
            warState.clear();
        } else {
            warState.outdate();
        }
    }

    private void handleBackendClose(Attempt closing, BackendCloseClassifier.Kind kind) {
        switch (kind) {
            case AUTH_REJECTED -> {
                closing.standing = Standing.REFUSED;
                String message = "Backend rejected websocket authentication. Re-authenticating.";
                if (!closing.refusalCounted) {
                    closing.report(NoticeTopic.CONNECTION.normal(message));
                    signInBackoff.recordFailure();
                    recordAuthRejection(closing);
                }
                if (!closing.tokenDropped) {
                    env.tokens().invalidateSession(closing.token, AuthErrorCode.WEBSOCKET_AUTH_REJECTED, message);
                }
            }
            case VERSION_UNSUPPORTED -> pauseAutoConnect(closing, closing.versionRejectionShown
                    ? null
                    : NoticeTopic.UPDATE.error(
                            "This version of Sequoia is no longer supported. Update the mod, then run /seq connect."));
            case PARTY_FINDER_BANNED -> pauseAutoConnect(closing, NoticeTopic.CONNECTION.error(
                    "Sequoia closed the connection: this account is banned from the party finder. "
                            + "Run /seq connect to try again."));
            case HANDSHAKE_FORBIDDEN -> pauseAutoConnect(closing, NoticeTopic.CONNECTION.error(
                    "Sequoia refused to connect this account. Run /seq connect to try again."));
            case TREASURY_AUTH_FAILED -> closing.reconnect = false;
            case CLIENT_INITIATED, OTHER -> {}
        }
    }

    static boolean shouldReconnectAfterClose(int code, boolean remote) {
        if (remote) {
            return true;
        }
        return code != NORMAL_CLOSE;
    }

    private void recordAuthRejection(Attempt refused) {
        authRejections++;
        if (shouldStopAfterAuthRejections(authRejections)) {
            pauseAutoConnect(refused, NoticeTopic.CONNECTION.error("Sequoia keeps rejecting this session. Run /seq connect to try again."));
        }
    }

    static boolean shouldStopAfterAuthRejections(int consecutiveRejections) {
        return consecutiveRejections >= MAX_CONSECUTIVE_AUTH_REJECTIONS;
    }

    private void pauseAutoConnect(Attempt refused, Notice message) {
        refused.reconnect = false;
        if (hold == Hold.NONE) {
            hold = Hold.BACKEND;
        }
        SeqClient.LOGGER.warn("[WebSocket] Backend refused this client; automatic connects paused until /seq connect");
        if (message != null) {
            notify(message);
        }
    }

    private void scheduleReconnect() {
        if (currentScope() == WynncraftServerPolicy.Scope.BLOCKED) {
            SeqClient.LOGGER.info("[WebSocket] Auto reconnect suppressed outside main Wynncraft host");
            return;
        }
        long now = env.clockMs().getAsLong();
        if (reconnects == 0) {
            outageStarted = now;
            outageReported = false;
        } else if (!outageReported && now - outageStarted >= 60_000) {
            outageReported = true;
            notify(NoticeTopic.CONNECTION.normal("Sequoia is offline. Retrying automatically."));
        }
        long delay = ReconnectBackoff.delayMs(reconnects);
        reconnects++;
        SeqClient.LOGGER.info("[WebSocket] Reconnecting in {}ms (attempt {})", delay, reconnects);
        waitThen(delay, this::reconnectNow);
    }

    private void reconnectNow() {
        WynncraftServerPolicy.Scope scope = currentScope();
        if (scope == WynncraftServerPolicy.Scope.BLOCKED) {
            SeqClient.LOGGER.info("[WebSocket] Cancelled reconnect because current host is blocked");
            return;
        }
        if (scope != WynncraftServerPolicy.Scope.MAIN) {
            waitThen(1_000, this::reconnectNow);
            return;
        }
        SeqClient.LOGGER.info("[WebSocket] Running scheduled reconnect attempt {}", reconnects);
        connect(false);
    }

    private void waitThen(long delayMs, Runnable then) {
        cancelWait();
        state = State.WAITING;
        waiting = env.scheduler().after(delayMs, () -> step(new Event.TimeUp(then)));
    }

    private void cancelWait() {
        if (state == State.WAITING) {
            waiting.cancel();
            waiting = null;
            heldConnectFor = NO_SESSION;
            state = State.IDLE;
        }
    }

    private void notify(Notice notice) {
        env.notifier().show(notice);
    }

    private void notifyNotLinked(Attempt refused, String message) {
        UUID account = env.game().profileId();
        boolean told = knowsItIsNotLinked(account);
        if (env.game().serverConnection() == null || told && !refused.reporting) {
            SeqClient.LOGGER.info("[Auth] Not showing the link notice told={}", told);
            return;
        }
        toldNotLinked.add(account);
        notify(linkNotice(message, account));
    }

    private boolean knowsItIsNotLinked(UUID account) {
        return toldNotLinked.contains(account) || SeqClient.configManager.isLinkNoticeDismissed(account);
    }

    private void notifyLinked(UUID account) {
        SeqClient.configManager.setLinkNoticeDismissed(account, false);
        if (toldNotLinked.remove(account)) {
            notify(NoticeTopic.CONNECTION.normal("This Minecraft account is now linked to Sequoia."));
        }
    }

    static Notice linkNotice(String message, UUID account) {
        return NoticeTopic.CONNECTION.normal(message).then(Component.empty()
                .append(NotificationAccessor.wynnPill(
                        "Link",
                        SeqPalette.Pill.GO,
                        new ClickEvent.OpenUrl(LINKED_ACCOUNTS_PAGE)))
                .append(" ")
                .append(NotificationAccessor.wynnPill(
                        "Dismiss",
                        SeqPalette.Pill.QUIET,
                        new ClickEvent.RunCommand(DISMISS_LINK_NOTICE_COMMAND + " " + account))));
    }

    private final class Attempt implements BackendSocket.Listener {

        final BackendSocket socket;
        final boolean treasury;
        final TreasurySessionAuthenticator proof;
        String token;
        UUID account;
        long session;
        boolean reporting;
        boolean reconnect = true;
        boolean retired;
        boolean refusalCounted;
        boolean tokenDropped;
        boolean versionRejectionShown;
        volatile Standing standing = Standing.NONE;
        volatile boolean rankTracking;
        volatile boolean guildJoins;
        boolean reporterVerified;
        boolean reportReceipts;
        final Map<UUID, Long> sentReports = new LinkedHashMap<>();
        volatile Instant connectedSince;
        volatile long allianceRevision;
        final Queue<Consumer<List<String>>> connectedUsersCallbacks = new ConcurrentLinkedQueue<>();
        final Map<String, BombSharePromptMessage> bombSharePrompts = new ConcurrentHashMap<>();

        Attempt(boolean treasury, boolean reporting) {
            this.treasury = treasury;
            this.reporting = reporting;
            socket = env.sockets().create(URI.create(BuildConfig.WS_URL), this);
            proof = new TreasurySessionAuthenticator(
                    env.game()::joinMinecraftSession,
                    env.sessionProofs(),
                    env.scheduler()::execute,
                    this::sendProof,
                    this::proofFailed,
                    BuildConfig.WS_URL);
        }

        @Override
        public void onOpen() {
            env.scheduler().execute(() -> step(new Event.Opened(this)));
        }

        @Override
        public void onMessage(String message) {
            Object connection = env.game().serverConnection();
            Object currentAccount = env.game().account();
            env.scheduler().execute(() -> step(new Event.Frame(this, message, connection, currentAccount)));
        }

        @Override
        public void onClose(int code, String reason, boolean remote, boolean byClient) {
            env.scheduler().execute(() -> step(new Event.Closed(this, code, reason, remote, byClient)));
        }

        @Override
        public void onError(Exception error) {
            env.scheduler().execute(() -> step(new Event.Failed(this, error)));
        }

        boolean signedIn() {
            Standing now = standing;
            return now == Standing.PROBING || now == Standing.MEMBER || now == Standing.NON_MEMBER;
        }

        void report(Notice notice) {
            if (reporting) {
                ConnectionManager.this.notify(notice);
            }
        }

        void reportFailure(String message, boolean requiresManualIntervention) {
            Notice failure = NoticeTopic.CONNECTION.error(message);
            if (requiresManualIntervention) {
                ConnectionManager.this.notify(failure);
            } else {
                report(failure);
            }
        }

        void resetSession() {
            standing = Standing.NONE;
            connectedSince = null;
            proof.reset();
        }

        void drop() {
            resetSession();
            bombSharePrompts.clear();
            answerConnectedUsers(List.of());
        }

        boolean answerConnectedUsers(List<String> users) {
            boolean answered = false;
            for (Consumer<List<String>> waiting; (waiting = connectedUsersCallbacks.poll()) != null; ) {
                answered = true;
                waiting.accept(users);
            }
            return answered;
        }

        private boolean ownsProof() {
            return isCurrent(this, State.OPEN) && treasury && socket.isOpen();
        }

        private void sendProof(TreasuryAuthResponse response) {
            ClientThread.check("ConnectionManager Treasury proof");
            if (!ownsProof()) {
                proof.reset();
                return;
            }
            sendPrepared(this, TreasuryAuthResponse.TYPE, serializeTreasuryAuthResponse(response));
            SeqClient.LOGGER.debug("[TreasuryAuth] Minecraft session joined; response sent to backend");
        }

        private void proofFailed(Throwable failure) {
            ClientThread.check("ConnectionManager Treasury proof");
            if (!ownsProof()) {
                SeqClient.LOGGER.debug("[TreasuryAuth] Ignoring a proof failure for a connection that has ended");
                proof.reset();
                return;
            }
            SeqClient.LOGGER.warn("[TreasuryAuth] Minecraft session proof failed: {}",
                    failure == null || failure.getMessage() == null || failure.getMessage().isBlank()
                            ? "Minecraft session verification failed."
                            : failure.getMessage());
            treasuryFailed(this, "Treasury identity verification failed. Restart Minecraft and try again.");
        }
    }

    private void treasuryFailed(Attempt failing, String message) {
        failing.proof.reset();
        failing.standing = Standing.REFUSED;
        failing.reconnect = false;
        notify(NoticeTopic.CONNECTION.error(message));
        failing.reporting = false;
        closeFromClient(failing, BackendCloseClassifier.POLICY_VIOLATION, "Treasury authentication failed");
    }

    private void rejectToken(Attempt refused, Notice notice, AuthErrorCode code, String message) {
        refused.standing = Standing.REFUSED;
        refused.refusalCounted = true;
        signInBackoff.recordFailure();
        if (notice != null) {
            notify(notice);
        }
        recordAuthRejection(refused);
        closeFromClient(refused, CLOSE_TO_REAUTHENTICATE, "Re-authenticating");
        if (code != null) {
            refused.tokenDropped = true;
            refused.session = NO_SESSION;
            env.tokens().invalidateSession(refused.token, code, message);
            refused.session = env.tokens().sessionId();
            watch(refused.session);
        }
    }

    private Attempt signedIn() {
        Attempt latest = attempt;
        return latest != null && latest.socket.isOpen() && latest.signedIn() ? latest : null;
    }

    private boolean canSendSignedInTraffic() {
        return signedIn() != null;
    }

    private boolean canSendSignedInTraffic(String what) {
        if (canSendSignedInTraffic()) {
            return true;
        }
        Attempt latest = attempt;
        SeqClient.LOGGER.warn("[WebSocket] {} dropped state={} standing={}", what, state,
                latest == null ? null : latest.standing);
        return false;
    }

    private boolean canSendMemberTraffic() {
        Attempt ready = signedIn();
        return ready != null && ready.standing != Standing.NON_MEMBER;
    }

    private boolean canSendTreasuryTraffic() {
        Attempt latest = attempt;
        return latest != null && latest.treasury && latest.socket.isOpen() && latest.proof.isAuthenticated();
    }

    public static boolean isConnected() {
        return getInstance().canSendSignedInTraffic();
    }

    public static boolean isLiveWarTelemetryReady() {
        ConnectionManager current = getInstance();
        return current.canSendMemberTraffic() && current.currentScope() == WynncraftServerPolicy.Scope.MAIN;
    }

    public static boolean isTreasuryOutConnected() {
        return getInstance().canSendTreasuryTraffic();
    }

    public boolean isOpen() {
        Attempt latest = attempt;
        return latest != null && latest.socket.isOpen();
    }

    boolean isAuthenticated() {
        Attempt latest = attempt;
        return latest != null && latest.signedIn();
    }

    boolean isAuthFailed() {
        Attempt latest = attempt;
        return latest != null && (latest.standing == Standing.REFUSED || latest.standing == Standing.NOT_IN_GUILD);
    }

    boolean isNotInGuild() {
        Attempt latest = attempt;
        return latest != null && latest.standing == Standing.NOT_IN_GUILD;
    }

    public long allianceRevision() {
        Attempt current = attempt;
        return current == null ? 0 : current.allianceRevision;
    }

    public Instant getConnectedSince() {
        Attempt latest = attempt;
        return latest == null ? null : latest.connectedSince;
    }

    public void requestConnectedUsers(Consumer<List<String>> callback) {
        Attempt ready = canSendMemberTraffic() && currentScope() == WynncraftServerPolicy.Scope.MAIN ? attempt : null;
        SeqClient.LOGGER.info("[WebSocket] requestConnectedUsers ready={}", ready != null);
        if (ready == null) {
            callback.accept(List.of());
            return;
        }
        boolean alreadyAsked = !ready.connectedUsersCallbacks.isEmpty();
        ready.connectedUsersCallbacks.add(callback);
        if (!alreadyAsked) {
            askForConnectedUsers(ready);
        }
    }

    private void askForConnectedUsers(Attempt asking) {
        if (asking != attempt || asking.connectedUsersCallbacks.isEmpty()) {
            return;
        }
        if (!canSendMemberTraffic() || currentScope() != WynncraftServerPolicy.Scope.MAIN) {
            asking.answerConnectedUsers(List.of());
            return;
        }
        if (!send("get_connected", null)) {
            env.scheduler().after(PRIVILEGED_SEND_THROTTLE_MS, () -> askForConnectedUsers(asking));
        }
    }

    private boolean send(String type, JsonObject payload) {
        Attempt latest = attempt;
        if (latest == null) {
            return false;
        }
        OutboundMessageType outbound = OutboundMessageType.of(type);
        if (outbound != null) {
            if (outbound.mainServerOnly() && currentScope() != WynncraftServerPolicy.Scope.MAIN) {
                SeqClient.LOGGER.warn("[WebSocket] Dropping {} outside confirmed main Wynncraft host", type);
                return false;
            }
            if (outbound.needsBearerSession() && !canSendAuthenticated(latest, outbound)) {
                return false;
            }
            if (outbound.throttled() && !canSendThrottleLimited(type)) {
                return false;
            }
        }
        return sendPrepared(latest, type, payload);
    }

    private boolean canSendAuthenticated(Attempt sending, OutboundMessageType type) {
        if (!sending.signedIn()) {
            SeqClient.LOGGER.warn("[WebSocket] Dropping {}: standing={}", type.wireName(), sending.standing);
            return false;
        }
        if (sending.standing == Standing.NON_MEMBER && type.memberOnly()) {
            SeqClient.LOGGER.debug("[WebSocket] Dropping disabled Sequoia-only feature type={}", type.wireName());
            return false;
        }
        return true;
    }

    private boolean canSendThrottleLimited(String type) {
        long now = env.clockMs().getAsLong();
        if (now < nextPrivilegedSendAtMs) {
            SeqClient.LOGGER.debug("[WebSocket] Throttled {} send", type);
            return false;
        }
        nextPrivilegedSendAtMs = now + PRIVILEGED_SEND_THROTTLE_MS;
        return true;
    }

    private boolean sendPrepared(Attempt sending, String type, JsonObject payload) {
        if (payload == null) payload = new JsonObject();
        payload.addProperty("type", type);
        if (TreasuryOutRequest.TYPE.equals(type)) {
            SeqClient.LOGGER.debug(
                    "[WebSocket] send type={} requestId={}", type, extractPrimitiveString(payload, "request_id"));
        } else {
            SeqClient.LOGGER.debug("[WebSocket] send type={} payload={}", type, truncate(payload.toString(), 512));
        }
        return sending.socket.send(GSON.toJson(payload));
    }

    static Map<String, String> buildHandshakeHeaders(String token) {
        return buildHandshakeHeaders(token, ClientVersion.resolveInstalledVersion());
    }

    static Map<String, String> buildHandshakeHeaders(String token, String modVersion) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (token != null && !token.isBlank()) {
            headers.put("Authorization", buildAuthorizationHeaderValue(token));
        }
        if (modVersion != null && !modVersion.isBlank()) {
            headers.put(ClientVersion.MOD_VERSION_HEADER, modVersion.trim());
        }
        return headers;
    }

    static String buildAuthorizationHeaderValue(String token) {
        return "Bearer " + token.trim();
    }

    static JsonObject buildGuildWarSubmissionPayload(GuildWarSubmission submission) {
        JsonObject payload = new JsonObject();
        payload.addProperty("territory", submission.territory());
        payload.addProperty("submitted_by", submission.submittedBy());
        payload.addProperty("submitted_at", submission.submittedAt());
        payload.addProperty("start_time", submission.startTime());

        JsonArray warrers = new JsonArray();
        for (String warrer : submission.warrers()) {
            warrers.add(warrer);
        }
        payload.add("warrers", warrers);

        JsonObject damage = new JsonObject();
        damage.addProperty("low", submission.stats().damageLow());
        damage.addProperty("high", submission.stats().damageHigh());

        JsonObject stats = new JsonObject();
        stats.add("damage", damage);
        stats.addProperty("attack", submission.stats().attackSpeed());
        stats.addProperty("health", submission.stats().health());
        stats.addProperty("defence", submission.stats().defence());

        JsonObject results = new JsonObject();
        results.add("stats", stats);
        payload.add("results", results);

        payload.addProperty("sr", submission.seasonRating());
        if (submission.completedAt() != null && !submission.completedAt().isBlank()) {
            payload.addProperty("completed_at", submission.completedAt());
        }
        return payload;
    }

    static JsonObject buildWarStatusPayload(WarStatusUpdate update) {
        JsonObject payload = new JsonObject();
        payload.addProperty("status", update.status().name());
        if (update.classType() != null) {
            payload.addProperty("class", update.classType().name());
        }
        if (update.territory() != null) {
            payload.addProperty("territory", update.territory());
        }
        if (update.x() != null && update.z() != null) {
            payload.addProperty("x", update.x());
            payload.addProperty("z", update.z());
        }
        return payload;
    }

    static JsonObject buildWarTowerUpdatePayload(WarTowerUpdate update) {
        JsonObject payload = new JsonObject();
        payload.addProperty("territory", update.territory());
        payload.addProperty("health", update.health());
        payload.addProperty("ehp", update.ehp());
        payload.addProperty("dps", update.dps());
        JsonObject stats = new JsonObject();
        stats.addProperty("health", update.stats().health());
        stats.addProperty("defense_percent", update.stats().defensePercent());
        stats.addProperty("damage_low", update.stats().damageLow());
        stats.addProperty("damage_high", update.stats().damageHigh());
        stats.addProperty("attack_speed", update.stats().attackSpeed());
        payload.add("stats", stats);
        return payload;
    }

    static JsonObject buildBombShareRequestPayload(String canonicalKey, List<BombShareType> requestedTypes) {
        JsonObject payload = new JsonObject();
        payload.addProperty("canonical_key", canonicalKey);
        JsonArray types = new JsonArray();
        if (requestedTypes != null) {
            for (BombShareType requestedType : requestedTypes) {
                if (requestedType != null) {
                    types.add(requestedType.name());
                }
            }
        }
        payload.add("requested_types", types);
        return payload;
    }

    static JsonObject buildBombShareSubmitPayload(String requestId, List<String> worlds) {
        JsonObject payload = new JsonObject();
        payload.addProperty("request_id", requestId);
        JsonArray worldArray = new JsonArray();
        if (worlds != null) {
            for (String world : worlds) {
                if (world != null && !world.isBlank()) {
                    worldArray.add(world.trim());
                }
            }
        }
        payload.add("worlds", worldArray);
        return payload;
    }

    static JsonObject serializeTreasuryOutRequest(TreasuryOutRequest request) {
        return GSON.toJsonTree(request).getAsJsonObject();
    }

    static JsonObject serializeTreasuryAuthResponse(TreasuryAuthResponse response) {
        return GSON.toJsonTree(response).getAsJsonObject();
    }

    private static AuthException unwrapAuthException(Throwable throwable) {
        Throwable cause = throwable;
        while (cause instanceof java.util.concurrent.CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof AuthException authException) {
            return authException;
        }
        return new AuthException(
                AuthErrorCode.NETWORK_FAILURE,
                cause != null && cause.getMessage() != null ? cause.getMessage() : "Authentication request failed.",
                true,
                cause);
    }

    public boolean sendBombShareRequest(String canonicalKey, List<BombShareType> requestedTypes) {
        if (!canSendSignedInTraffic("sendBombShareRequest")) {
            return false;
        }
        if (canonicalKey == null || canonicalKey.isBlank() || requestedTypes == null || requestedTypes.isEmpty()) {
            SeqClient.LOGGER.warn("[WebSocket] sendBombShareRequest dropped invalid payload canonicalKey={}", canonicalKey);
            return false;
        }

        return send("bomb_share_request", buildBombShareRequestPayload(canonicalKey, requestedTypes));
    }

    public boolean sendBombShareSubmit(String requestId, List<String> worlds) {
        if (!canSendSignedInTraffic("sendBombShareSubmit")) {
            return false;
        }
        if (requestId == null || requestId.isBlank() || worlds == null || worlds.isEmpty()) {
            SeqClient.LOGGER.warn("[WebSocket] sendBombShareSubmit dropped invalid payload requestId={}", requestId);
            return false;
        }

        return send("bomb_share_submit", buildBombShareSubmitPayload(requestId, worlds));
    }

    public boolean sendTreasuryOut(TreasuryOutRequest request) {
        if (!TreasuryOutManager.isTreasuryMinecraftAccount(env.game().minecraftUsername())) {
            SeqClient.LOGGER.warn("[WebSocket] sendTreasuryOut dropped because active account is not authorized");
            return false;
        }
        if (request == null
                || request.requestId() == null
                || request.requestId().isBlank()
                || request.amount() == null
                || request.amount().isBlank()
                || request.payouter() == null
                || request.payouter().isBlank()
                || request.reason() == null
                || request.reason().isBlank()) {
            SeqClient.LOGGER.warn(
                    "[WebSocket] sendTreasuryOut dropped invalid payload requestId={}",
                    request == null ? null : request.requestId());
            return false;
        }
        if (!canSendTreasuryTraffic()) {
            SeqClient.LOGGER.warn(
                    "[WebSocket] sendTreasuryOut dropped because Treasury session is not verified requestId={}",
                    request.requestId());
            return false;
        }
        return send(TreasuryOutRequest.TYPE, serializeTreasuryOutRequest(request));
    }

    public void sendGuildChat(String username, String nickname, String message, String avatarUrl) {
        sendGuildChat(username, nickname, message, avatarUrl, List.of());
    }

    public void sendGuildChat(
            String username, String nickname, String message, String avatarUrl, List<ChatItemPreview> itemPreviews) {
        sendGuildChat(username, nickname, message, avatarUrl, itemPreviews, false);
    }

    public boolean sendGuildChat(
            String username, String nickname, String message, String avatarUrl,
            List<ChatItemPreview> itemPreviews, boolean shouldBeDisplayed) {
        if (!canSendSignedInTraffic("sendGuildChat")) {
            return false;
        }

        String cleanedMessage = message == null ? "" : message.trim();
        if (cleanedMessage.isBlank()) {
            SeqClient.LOGGER.warn("[ConnectionManager] sendGuildChat dropped: empty message");
            return false;
        }
        JsonObject msg;
        try {
            msg = buildGuildChatPayload(username, nickname, cleanedMessage, avatarUrl, itemPreviews, shouldBeDisplayed);
        } catch (IllegalArgumentException exception) {
            SeqClient.LOGGER.warn(
                    "[ConnectionManager] sendGuildChat dropped: message too long={} max={}",
                    cleanedMessage.length(),
                    MAX_GUILD_CHAT_MESSAGE_LENGTH);
            if (!shouldBeDisplayed) notify(NoticeTopic.CHAT.error("Guild chat message too long."));
            return false;
        }
        SeqClient.LOGGER.info(
                "[ConnectionManager] Sending guild_chat username='{}' nickname='{}' message='{}'",
                extractPrimitiveString(msg, "username"),
                extractPrimitiveString(msg, "nickname"),
                cleanedMessage);
        return send("guild_chat", msg);
    }

    static JsonObject buildGuildChatPayload(
            String username, String nickname, String message, String avatarUrl, List<ChatItemPreview> itemPreviews) {
        return buildGuildChatPayload(username, nickname, message, avatarUrl, itemPreviews, false);
    }

    static JsonObject buildGuildChatPayload(
            String username, String nickname, String message, String avatarUrl,
            List<ChatItemPreview> itemPreviews, boolean shouldBeDisplayed) {
        String cleanedMessage = message == null ? "" : message.trim();
        if (cleanedMessage.isBlank()) {
            throw new IllegalArgumentException("Guild chat message is required");
        }
        if (cleanedMessage.length() > MAX_GUILD_CHAT_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Guild chat message is too long");
        }
        String safeAvatarUrl = sanitizeAvatarUrl(avatarUrl);
        String safeReportedUsername = sanitizeMinecraftUsername(username);
        String safeNickname = sanitizeNickname(nickname);
        JsonObject msg = new JsonObject();
        msg.addProperty("type", "guild_chat");
        msg.addProperty("should_be_displayed", shouldBeDisplayed);
        if (safeReportedUsername != null) {
            msg.addProperty("username", safeReportedUsername);
        }
        if (safeNickname != null) {
            msg.addProperty("nickname", safeNickname);
        }
        msg.addProperty("message", cleanedMessage);
        if (safeAvatarUrl != null) msg.addProperty("avatar_url", safeAvatarUrl);
        JsonArray itemPreviewArray = itemPreviewArray(itemPreviews);
        if (itemPreviewArray.size() > 0) {
            msg.add("item_previews", itemPreviewArray);
        }
        return msg;
    }

    static boolean shouldDisplayGuildChat(JsonObject json, boolean inQueue) {
        var flag = json.get("should_be_displayed");
        return inQueue || (flag != null && flag.isJsonPrimitive() && flag.getAsJsonPrimitive().isBoolean()
                && flag.getAsBoolean());
    }

    static GuildChatMessage parseGuildChatMessage(JsonObject json) {
        String username = guildChatString(json, "username");
        String message = guildChatString(json, "message");
        if (username == null || message == null) return null;
        return new GuildChatMessage(username, guildChatString(json, "nickname"), message);
    }

    static void dispatchGuildChat(JsonObject json, boolean inQueue) {
        if (!shouldDisplayGuildChat(json, inQueue)) return;
        GuildChatMessage msg = parseGuildChatMessage(json);
        if (msg == null) {
            SeqClient.LOGGER.warn("[WebSocket] Ignoring malformed displayable guild_chat");
        } else {
            deliver(Inbound.GUILD_CHAT, msg);
        }
    }

    static Runnable guildChatDelivery(
            JsonObject json, BooleanSupplier currentSession, BooleanSupplier inQueue) {
        return () -> {
            if (!currentSession.getAsBoolean()) {
                SeqClient.LOGGER.debug("[WebSocket] Ignoring guild_chat from an expired socket or game session");
                return;
            }
            dispatchGuildChat(json, inQueue.getAsBoolean());
        };
    }

    private static String guildChatString(JsonObject json, String key) {
        var value = json.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : null;
    }

    public boolean sendGuildAllianceUpdate(String action, String guildName) {
        String safeAction = action == null ? "" : action.trim().toLowerCase(java.util.Locale.ROOT);
        String safeGuildName = guildName == null ? "" : guildName.trim();
        if (!"formed".equals(safeAction) && !"revoked".equals(safeAction)) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildAllianceUpdate dropped invalid action={}", action);
            return false;
        }
        if (safeGuildName.isEmpty() || safeGuildName.length() > 64) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildAllianceUpdate dropped invalid guild='{}'", guildName);
            return false;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("action", safeAction);
        msg.addProperty("guild_name", safeGuildName);
        return send("guild_alliance_update", msg);
    }

    public static void observeGuildRankEvent(GuildRankEventParser.Event event) {
        getInstance().observe(event);
    }

    private void observe(GuildRankEventParser.Event event) {
        UUID observer = env.game().profileId();
        if (currentScope() != WynncraftServerPolicy.Scope.MAIN || observer == null) return;
        SeqClient.LOGGER.debug(
                "[GuildRank] Observed assignment actor='{}' target='{}' oldRank='{}' newRank='{}'",
                event.actor().displayName(), event.target().displayName(), event.oldRank(), event.newRank());
        guildRankObservations.add(event, observer, env.wallClock().instant());
        sendGuildRankObservations();
    }

    public static void tickGuildRankObservations() {
        getInstance().sendGuildRankObservations();
    }

    private void sendGuildRankObservations() {
        Attempt ready = signedIn();
        UUID observer = env.game().profileId();
        if (ready == null || !canSendMemberTraffic() || ready.standing == Standing.PROBING
                || !ready.rankTracking || observer == null
                || currentScope() != WynncraftServerPolicy.Scope.MAIN) return;
        Instant now = env.wallClock().instant();
        for (JsonObject payload : guildRankObservations.due(observer, now)) {
            if (send("guild_rank_event", payload)) {
                guildRankObservations.sent(payload.get("observation_id").getAsString(), now);
                SeqClient.LOGGER.info("[GuildRank] Sent observation id={}", payload.get("observation_id").getAsString());
            }
        }
    }

    public boolean sendGuildMembershipEvent(String action, String actor, String target) {
        String safeAction = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        String safeActor = sanitizeMinecraftUsername(actor);
        String safeTarget = sanitizeMinecraftUsername(target);
        if ((!"invited".equals(safeAction) && !"uninvited".equals(safeAction))
                || safeActor == null
                || safeTarget == null) {
            SeqClient.LOGGER.warn(
                    "[WebSocket] sendGuildMembershipEvent dropped invalid action='{}' actor='{}' target='{}'",
                    action,
                    actor,
                    target);
            return false;
        }

        return record(OutboundMessageType.GUILD_MEMBERSHIP_EVENT,
                buildGuildMembershipEventPayload(safeAction, safeActor, safeTarget), env.wallClock().millis());
    }

    public boolean sendGuildJoin(String username) {
        String safeUsername = sanitizeMinecraftUsername(username);
        Attempt ready = signedIn();
        if (safeUsername == null || ready == null || !ready.guildJoins) return false;
        JsonObject payload = new JsonObject();
        payload.addProperty("username", safeUsername);
        return send("guild_join", payload);
    }

    static JsonObject buildGuildMembershipEventPayload(String action, String actor, String target) {
        JsonObject payload = new JsonObject();
        payload.addProperty("action", action);
        payload.addProperty("actor", actor);
        payload.addProperty("target", target);
        return payload;
    }

    public boolean sendGuildAllianceSnapshot(Collection<String> guildNames, long revision, int count) {
        if (revision != allianceRevision()) return false;
        List<String> safeGuildNames = normalizeGuildAllianceNames(guildNames);
        if (safeGuildNames == null) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildAllianceSnapshot dropped invalid guild list");
            return false;
        }

        JsonObject payload = buildGuildAllianceSnapshotPayload(safeGuildNames);
        if (revision > 0) {
            payload.addProperty("alliance_revision", revision);
            payload.addProperty("menu_count", count);
        }
        return send("guild_alliance_snapshot", payload);
    }

    static JsonObject buildGuildAllianceSnapshotPayload(List<String> guildNames) {
        JsonArray names = new JsonArray();
        for (String guildName : guildNames) {
            names.add(guildName);
        }

        JsonObject payload = new JsonObject();
        payload.add("guild_names", names);
        return payload;
    }

    static List<String> normalizeGuildAllianceNames(Collection<String> guildNames) {
        if (guildNames == null) {
            return null;
        }

        Map<String, String> uniqueNames = new LinkedHashMap<>();
        for (String guildName : guildNames) {
            if (guildName == null) {
                return null;
            }
            String trimmedName = guildName.trim();
            if (trimmedName.isEmpty() || trimmedName.length() > 64 || trimmedName.contains(":")) {
                return null;
            }
            uniqueNames.putIfAbsent(trimmedName.toLowerCase(Locale.ROOT), trimmedName);
        }
        if (uniqueNames.size() > 7) {
            return null;
        }
        return List.copyOf(uniqueNames.values());
    }

    static JsonArray itemPreviewArray(List<ChatItemPreview> itemPreviews) {
        JsonArray previews = new JsonArray();
        if (itemPreviews == null || itemPreviews.isEmpty()) {
            return previews;
        }
        for (ChatItemPreview preview : itemPreviews) {
            if (preview == null || preview.name() == null || preview.name().isBlank()) {
                continue;
            }
            JsonObject json = new JsonObject();
            json.addProperty("name", preview.name());
            if (preview.subtitle() != null && !preview.subtitle().isBlank()) {
                json.addProperty("subtitle", preview.subtitle());
            }
            if (preview.color() != null) {
                json.addProperty("color", preview.color());
            }
            JsonArray attributes = stringArray(preview.attributes());
            if (attributes.size() > 0) {
                json.add("attributes", attributes);
            }
            JsonArray statLines = stringArray(preview.statLines());
            if (statLines.size() > 0) {
                json.add("stat_lines", statLines);
            }
            JsonArray statRolls = statRollArray(preview.statRolls());
            if (statRolls.size() > 0) {
                json.add("stat_rolls", statRolls);
            }
            if (preview.shinyStat() != null) {
                json.add("shiny_stat", shinyStatJson(preview.shinyStat()));
            }
            JsonArray sections = itemSectionArray(preview.sections());
            if (sections.size() > 0) {
                json.add("sections", sections);
            }
            previews.add(json);
        }
        return previews;
    }

    private static JsonArray itemSectionArray(List<ChatItemPreview.Section> sections) {
        JsonArray array = new JsonArray();
        if (sections == null || sections.isEmpty()) {
            return array;
        }
        for (ChatItemPreview.Section section : sections) {
            if (section == null || section.title() == null || section.title().isBlank()) {
                continue;
            }
            JsonArray lines = stringArray(section.lines());
            if (lines.size() == 0) {
                continue;
            }
            JsonObject json = new JsonObject();
            json.addProperty("title", section.title());
            json.add("lines", lines);
            array.add(json);
        }
        return array;
    }

    private static JsonObject shinyStatJson(ChatItemPreview.ShinyStat shinyStat) {
        JsonObject json = new JsonObject();
        if (shinyStat.key() != null && !shinyStat.key().isBlank()) {
            json.addProperty("key", shinyStat.key());
        }
        if (shinyStat.displayName() != null && !shinyStat.displayName().isBlank()) {
            json.addProperty("display_name", shinyStat.displayName());
        }
        json.addProperty("value", shinyStat.value());
        json.addProperty("rerolls", shinyStat.rerolls());
        return json;
    }

    private static JsonArray statRollArray(List<ChatItemPreview.StatRoll> statRolls) {
        JsonArray array = new JsonArray();
        if (statRolls == null || statRolls.isEmpty()) {
            return array;
        }
        for (ChatItemPreview.StatRoll statRoll : statRolls) {
            if (statRoll == null || statRoll.percentage() == null) {
                continue;
            }
            JsonObject json = new JsonObject();
            if (statRoll.apiName() != null && !statRoll.apiName().isBlank()) {
                json.addProperty("api_name", statRoll.apiName());
            }
            if (statRoll.key() != null && !statRoll.key().isBlank()) {
                json.addProperty("key", statRoll.key());
            }
            if (statRoll.displayName() != null && !statRoll.displayName().isBlank()) {
                json.addProperty("display_name", statRoll.displayName());
            }
            json.addProperty("value", statRoll.value());
            json.addProperty("percentage", statRoll.percentage());
            array.add(json);
        }
        return array;
    }

    private static JsonArray stringArray(List<String> values) {
        JsonArray array = new JsonArray();
        if (values == null) {
            return array;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                array.add(value);
            }
        }
        return array;
    }

    public boolean canRecordReports() {
        Attempt current = attempt;
        return current != null && !current.treasury && current.reconnect && !current.retired
                && current.standing != Standing.NON_MEMBER
                && (current.standing != Standing.REFUSED || state == State.WAITING)
                && current.standing != Standing.NOT_IN_GUILD && state != State.IDLE
                && !isAutomaticConnectSuppressed() && current.session == env.tokens().sessionId()
                && forPlayingAccount(current) && currentScope() == WynncraftServerPolicy.Scope.MAIN;
    }

    private boolean record(OutboundMessageType type, JsonObject payload, long observed) {
        if (!canRecordReports()) return false;
        PendingReports.Report added = reports.add(attempt.account, type, payload, observed);
        if (added == null) return false;
        if (added == flushReport(added)) return true;
        added.log("kept");
        return false;
    }

    private PendingReports.Report flushReport(PendingReports.Report fresh) {
        Attempt ready = signedIn();
        if (ready == null || !ready.reporterVerified || ready.standing != Standing.MEMBER || !canRecordReports()) return null;
        long now = env.clockMs().getAsLong();
        if (SeqClient.raidAutoAnnounceSetting != null && !SeqClient.raidAutoAnnounceSetting.getValue()) {
            reports.discardRaids(ready.account);
        }
        boolean trackRewards = SeqClient.trackGuildStorageSetting == null || SeqClient.trackGuildStorageSetting.getValue();
        PendingReports.Report report;
        if (!ready.reportReceipts && trackRewards && fresh != null
                && fresh.type() == OutboundMessageType.GUILD_STORAGE_REWARD) {
            report = fresh;
        } else {
            report = reports.next(ready.account, r ->
                    now >= ready.sentReports.getOrDefault(r.id(), Long.MIN_VALUE)
                    && (r.type() != OutboundMessageType.GUILD_STORAGE_REWARD || ready.reportReceipts && trackRewards));
        }
        if (report == null) return null;
        OutboundMessageType type = report.type();
        if (!canSendAuthenticated(ready, type) || type.throttled() && !canSendThrottleLimited(type.wireName())) return null;
        UUID id = report.id();
        ready.sentReports.keySet().removeIf(sent -> !reports.contains(sent));
        ready.sentReports.put(id, ready.reportReceipts ? now + 10_000 : Long.MAX_VALUE);
        boolean receipts = ready.reportReceipts;
        boolean sent = ready.socket.send(GSON.toJson(report.frame()), () -> {
            if (report != fresh) report.log("sent late");
            if (!receipts) {
                env.scheduler().execute(() -> {
                    ready.sentReports.remove(id);
                    reports.remove(id);
                });
            }
        });
        if (!sent) ready.sentReports.remove(id);
        return sent ? report : null;
    }

    public void sendRaidAnnouncement(
            List<String> usernames,
            String raidType,
            int aspectCount,
            int emeraldCount,
            double experienceCount,
            int srCount,
            Map<String, Integer> gambitCounts,
            List<String> partyUsernames,
            boolean completionTitle,
            long observedMs) {
        if (usernames == null || usernames.isEmpty() || raidType == null || raidType.isBlank()) {
            SeqClient.LOGGER.warn(
                    "[WebSocket] sendRaidAnnouncement dropped: invalid payload usernames={} raidType='{}' aspects={} emeralds={} experience={} sr={}",
                    usernames,
                    raidType,
                    aspectCount,
                    emeraldCount,
                    experienceCount,
                    srCount);
            return;
        }
        SeqClient.LOGGER.info(
                "[WebSocket] Sending guild_raid_announcement type={} usernames={} payloadMembers={}",
                raidType,
                usernames.size(),
                usernames);
        JsonObject msg = buildRaidAnnouncementPayload(
                usernames, raidType, aspectCount, emeraldCount, experienceCount, srCount, gambitCounts,
                partyUsernames, completionTitle);
        long age = Math.max(0, env.clockMs().getAsLong() - observedMs);
        record(OutboundMessageType.GUILD_RAID_ANNOUNCEMENT, msg, env.wallClock().millis() - age);
    }

    static JsonObject buildRaidAnnouncementPayload(
            List<String> usernames,
            String raidType,
            int aspectCount,
            int emeraldCount,
            double experienceCount,
            int srCount,
            Map<String, Integer> gambitCounts,
            List<String> partyUsernames,
            boolean completionTitle) {
        JsonObject msg = new JsonObject();
        msg.add("usernames", stringArray(usernames));
        msg.addProperty("raid_type", raidType);
        msg.addProperty("aspect_count", aspectCount);
        msg.addProperty("emerald_count", emeraldCount);
        msg.addProperty("experience_count", experienceCount);
        msg.addProperty("sr_count", srCount);
        if (partyUsernames == null || partyUsernames.isEmpty()) {
            return msg;
        }
        msg.add("party_usernames", stringArray(partyUsernames));
        msg.addProperty("completion_title", completionTitle);
        if (gambitCounts != null && !gambitCounts.isEmpty()) {
            JsonObject counts = new JsonObject();
            gambitCounts.forEach(counts::addProperty);
            msg.add("gambit_counts", counts);
        }
        return msg;
    }

    public void sendGuildBankEvent(
            String action,
            String player,
            Integer quantity,
            String itemName,
            String charges,
            String accessTier,
            String rawMessage) {
        if (action == null || action.isBlank() || player == null || player.isBlank() || itemName == null
                || itemName.isBlank() || accessTier == null || accessTier.isBlank() || rawMessage == null
                || rawMessage.isBlank()) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildBankEvent dropped: invalid payload");
            return;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("action", action);
        msg.addProperty("player", player.trim());
        if (quantity != null) {
            msg.addProperty("quantity", quantity);
        }
        msg.addProperty("item_name", itemName.trim());
        if (charges != null && !charges.isBlank()) {
            msg.addProperty("charges", charges.trim());
        }
        msg.addProperty("access_tier", accessTier.trim());
        msg.addProperty("raw_message", rawMessage.trim());
        SeqClient.LOGGER.info(
                "[WebSocket] Sending guild_bank_event action={} player='{}' item='{}'",
                action,
                player,
                itemName);
        record(OutboundMessageType.GUILD_BANK_EVENT, msg, env.wallClock().millis());
    }

    public void sendGuildStorageSnapshot(long emeraldCurrent, long emeraldMax, long aspectCurrent, long aspectMax) {
        if (!canSendSignedInTraffic("sendGuildStorageSnapshot")) {
            return;
        }
        if (emeraldCurrent < 0 || emeraldMax <= 0 || aspectCurrent < 0 || aspectMax <= 0) {
            SeqClient.LOGGER.warn(
                    "[WebSocket] sendGuildStorageSnapshot dropped invalid payload emerald={}/{} aspect={}/{}",
                    emeraldCurrent,
                    emeraldMax,
                    aspectCurrent,
                    aspectMax);
            return;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("emerald_current", emeraldCurrent);
        msg.addProperty("emerald_max", emeraldMax);
        msg.addProperty("aspect_current", aspectCurrent);
        msg.addProperty("aspect_max", aspectMax);
        SeqClient.LOGGER.info(
                "[WebSocket] Sending guild_storage_snapshot emerald={}/{} aspect={}/{}",
                emeraldCurrent,
                emeraldMax,
                aspectCurrent,
                aspectMax);
        send("guild_storage_snapshot", msg);
    }

    public void sendGuildStorageReward(
            String senderUsername,
            String recipientUsername,
            String resourceType,
            long amount,
            int count,
            Instant windowStartedAt) {
        String safeSender = sanitizeMinecraftUsername(senderUsername);
        String safeRecipient = sanitizeMinecraftUsername(recipientUsername);
        String normalizedResourceType = resourceType == null ? "" : resourceType.trim().toLowerCase(Locale.ROOT);
        if (safeSender == null
                || safeRecipient == null
                || count <= 0
                || amount <= 0
                || windowStartedAt == null
                || (!normalizedResourceType.equals("emeralds") && !normalizedResourceType.equals("aspects"))) {
            SeqClient.LOGGER.warn(
                    "[WebSocket] sendGuildStorageReward dropped invalid payload sender='{}' recipient='{}' resource='{}' amount={} count={} windowStartedAt={}",
                    senderUsername,
                    recipientUsername,
                    resourceType,
                    amount,
                    count,
                    windowStartedAt);
            return;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("sender_username", safeSender);
        msg.addProperty("recipient_username", safeRecipient);
        msg.addProperty("resource_type", normalizedResourceType);
        msg.addProperty("amount", amount);
        msg.addProperty("count", count);
        msg.addProperty("window_started_at", windowStartedAt.toString());
        SeqClient.LOGGER.info(
                "[WebSocket] Sending guild_storage_reward sender='{}' recipient='{}' resource='{}' amount={} count={} windowStartedAt={}",
                safeSender,
                safeRecipient,
                normalizedResourceType,
                amount,
                count,
                windowStartedAt);
        record(OutboundMessageType.GUILD_STORAGE_REWARD, msg, env.wallClock().millis());
    }

    public boolean sendGuildWarSubmission(GuildWarSubmission submission) {
        if (submission == null
                || submission.territory() == null
                || submission.territory().isBlank()
                || submission.submittedBy() == null
                || submission.submittedBy().isBlank()
                || submission.submittedAt() == null
                || submission.submittedAt().isBlank()
                || submission.startTime() == null
                || submission.startTime().isBlank()
                || submission.warrers() == null
                || submission.warrers().isEmpty()
                || submission.stats() == null) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildWarSubmission dropped: invalid payload");
            return false;
        }

        for (String warrer : submission.warrers()) {
            if (warrer == null || !MC_USERNAME_PATTERN.matcher(warrer).matches()) {
                SeqClient.LOGGER.warn("[WebSocket] sendGuildWarSubmission dropped invalid warrer={}", warrer);
                return false;
            }
        }

        return enqueueGuildWarEvent("guild_war_submission", buildGuildWarSubmissionPayload(submission));
    }

    public boolean sendGuildWarQueue(GuildWarQueueSubmission submission) {
        if (submission == null
                || submission.territory() == null
                || submission.territory().isBlank()
                || submission.submittedBy() == null
                || submission.submittedBy().isBlank()
                || submission.submittedAt() == null
                || submission.submittedAt().isBlank()
                || submission.defenseRating() == null
                || submission.defenseRating().isBlank()
                || submission.queueMinutes() < 1
                || submission.queueMinutes() > 60) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildWarQueue dropped: invalid payload");
            return false;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("territory", submission.territory());
        msg.addProperty("submitted_by", submission.submittedBy());
        msg.addProperty("submitted_at", submission.submittedAt());
        msg.addProperty("defense_rating", submission.defenseRating());
        msg.addProperty("queue_minutes", submission.queueMinutes());

        return enqueueGuildWarEvent("guild_war_queue", msg);
    }

    public boolean sendGuildWarQueueCancellation(GuildWarQueueCancellation cancellation) {
        if (cancellation == null
                || cancellation.territory() == null
                || cancellation.territory().isBlank()
                || cancellation.submittedBy() == null
                || cancellation.submittedBy().isBlank()
                || cancellation.submittedAt() == null
                || cancellation.submittedAt().isBlank()) {
            SeqClient.LOGGER.warn("[WebSocket] sendGuildWarQueueCancellation dropped: invalid payload");
            return false;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("territory", cancellation.territory());
        msg.addProperty("submitted_by", cancellation.submittedBy());
        msg.addProperty("submitted_at", cancellation.submittedAt());
        return enqueueGuildWarEvent("guild_war_queue_cancel", msg);
    }

    public boolean sendWarStatus(WarStatusUpdate update) {
        if (update == null
                || (update.status() != WarStatusUpdate.Status.REMOVE && update.classType() == null)
                || !canSendMemberTraffic()
                || currentScope() != WynncraftServerPolicy.Scope.MAIN) {
            return false;
        }
        return send("war_status", buildWarStatusPayload(update));
    }

    public boolean sendWarTowerUpdate(WarTowerUpdate update) {
        if (update == null
                || update.territory() == null
                || update.territory().isBlank()
                || !Float.isFinite(update.health())
                || update.health() < 0.0f
                || update.health() > 1.0f
                || update.ehp() < 0L
                || update.dps() < 0L
                || !canSendMemberTraffic()
                || currentScope() != WynncraftServerPolicy.Scope.MAIN) {
            return false;
        }
        return send("war_tower_update", buildWarTowerUpdatePayload(update));
    }

    public static void flushPendingOutbound() {
        getInstance().flushReport(null);
        getInstance().flushPendingGuildWarEvents();
    }

    private boolean enqueueGuildWarEvent(String type, JsonObject payload) {
        if (currentScope() == WynncraftServerPolicy.Scope.BLOCKED) {
            SeqClient.LOGGER.warn("[WebSocket] {} dropped outside main Wynncraft host", type);
            return false;
        }
        Attempt latest = attempt;
        if (latest != null && latest.standing == Standing.NON_MEMBER) {
            SeqClient.LOGGER.debug("[WebSocket] {} disabled for non-member session", type);
            return true;
        }
        if (!pendingGuildWarEvents.offer(type, payload)) {
            SeqClient.LOGGER.warn("[WebSocket] War event buffer full; could not retain {} territory='{}'",
                    type, payload.get("territory").getAsString());
            return false;
        }
        SeqClient.LOGGER.info("[WebSocket] Buffered {} territory='{}' submittedAt={}",
                type, payload.get("territory").getAsString(), payload.get("submitted_at").getAsString());
        flushPendingGuildWarEvents();
        return true;
    }

    private void flushPendingGuildWarEvents() {
        pendingGuildWarEvents.flushOne(this::sendGuildWarEventNow);
    }

    private boolean sendGuildWarEventNow(String type, JsonObject payload) {
        if (!canSendMemberTraffic() || currentScope() != WynncraftServerPolicy.Scope.MAIN || !send(type, payload)) {
            return false;
        }
        SeqClient.LOGGER.info("[WebSocket] Sent buffered {} territory='{}' submittedAt={}",
                type, payload.get("territory").getAsString(), payload.get("submitted_at").getAsString());
        return true;
    }

    public void sendPartyClassUpdate(WynnClassType classType) {
        if (classType == null) {
            SeqClient.LOGGER.warn("[WebSocket] sendPartyClassUpdate dropped classType=null");
            return;
        }
        if (!canSendSignedInTraffic("sendPartyClassUpdate")) {
            return;
        }
        SeqClient.LOGGER.info("[WebSocket] Sending party_class_update classType={}", classType);
        JsonObject msg = new JsonObject();
        msg.addProperty("class_type", classType.name());
        send("party_class_update", msg);
    }

    public boolean sendPartySyncSnapshot(
            long listingId, boolean active, String leaderUsername, List<String> memberUsernames) {
        if (!canSendSignedInTraffic("sendPartySyncSnapshot")) {
            return false;
        }

        JsonObject msg = buildPartySyncSnapshotPayload(listingId, active, leaderUsername, memberUsernames);
        SeqClient.LOGGER.info(
                "[WebSocket] Sending party_sync_snapshot listingId={} active={} leader={} members={} usernames={}",
                listingId,
                active,
                leaderUsername,
                msg.getAsJsonArray("member_usernames").size(),
                memberUsernames);
        return send("party_sync_snapshot", msg);
    }

    static JsonObject buildPartySyncSnapshotPayload(
            long listingId, boolean active, String leaderUsername, List<String> memberUsernames) {
        if (listingId <= 0L) {
            throw new IllegalArgumentException("listingId must be positive");
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("listing_id", listingId);
        msg.addProperty("active", active);
        if (leaderUsername != null && !leaderUsername.isBlank()) {
            msg.addProperty("leader_username", leaderUsername);
        }
        JsonArray usernames = new JsonArray();
        if (memberUsernames != null) {
            for (String memberUsername : memberUsernames) {
                if (memberUsername != null && !memberUsername.isBlank()) {
                    usernames.add(memberUsername);
                }
            }
        }
        msg.add("member_usernames", usernames);
        return msg;
    }

    public boolean sendPartySyncMemberRemoved(String username, String reason) {
        if (!canSendSignedInTraffic("sendPartySyncMemberRemoved")) {
            return false;
        }
        if (username == null || username.isBlank() || reason == null || reason.isBlank()) {
            SeqClient.LOGGER.warn("[WebSocket] sendPartySyncMemberRemoved dropped invalid payload");
            return false;
        }

        JsonObject msg = new JsonObject();
        msg.addProperty("username", username);
        msg.addProperty("reason", reason);
        SeqClient.LOGGER.info("[WebSocket] Sending party_sync_member_removed username={} reason={}", username, reason);
        return send("party_sync_member_removed", msg);
    }

    public void sendLocalPartyClassUpdate() {
        WynnClassType classType = env.game().localClassType();
        if (classType == null) {
            return;
        }
        sendPartyClassUpdate(classType);
    }

    private void handleMessage(Attempt receiving, String message, Object receivedConnection, Object receivedAccount) {
        SeqClient.LOGGER.debug("[WebSocket] onMessage raw={} chars", message != null ? message.length() : -1);
        message = BridgeMedia.rewrite(message);
        if (message == null) return;
        try {
            JsonObject json = GSON.fromJson(message, JsonObject.class);
            if (json == null || !json.has("type")) {
                SeqClient.LOGGER.warn("[WebSocket] Dropping message without type: {}", forLog(message));
                return;
            }
            String type = json.get("type").getAsString();
            if ("treasury_out_recorded".equals(type)
                    || TreasuryAuthResponse.CHALLENGE_TYPE.equals(type)
                    || TreasuryAuthResponse.AUTHENTICATED_TYPE.equals(type)
                    || "war_state".equals(type)) {
                SeqClient.LOGGER.debug(
                        "[WebSocket] Received message type={} requestId={}",
                        type,
                        extractPrimitiveString(json, "request_id"));
            } else {
                SeqClient.LOGGER.info("[WebSocket] Received message type={} payload={}", type, forLog(message));
            }

            if ((type.startsWith("party_finder_") || "war_state".equals(type)) && !forPlayingAccount(receiving)) {
                SeqClient.LOGGER.debug("[WebSocket] Ignoring {} for an account no longer playing", type);
                return;
            }

            switch (type) {
                case TreasuryAuthResponse.CHALLENGE_TYPE -> {
                    if (!receiving.treasury) {
                        SeqClient.LOGGER.warn("[TreasuryAuth] Ignoring challenge on an authenticated WebSocket");
                        return;
                    }
                    String nonce = extractPrimitiveString(json, "nonce");
                    boolean supportedProof = json.has("proof_version")
                            && json.get("proof_version").isJsonPrimitive()
                            && json.getAsJsonPrimitive("proof_version").isNumber()
                            && "2".equals(json.get("proof_version").getAsString());
                    if (!receiving.proof.handleChallenge(nonce, supportedProof ? 2 : 0)) {
                        SeqClient.LOGGER.warn("[TreasuryAuth] Ignoring invalid or unexpected challenge");
                    }
                }
                case TreasuryAuthResponse.AUTHENTICATED_TYPE -> {
                    String nonce = extractPrimitiveString(json, "nonce");
                    if (!receiving.treasury
                            || !receiving.proof.confirm(nonce, extractPrimitiveString(json, "client_nonce"))) {
                        SeqClient.LOGGER.warn("[TreasuryAuth] Ignoring uncorrelated authentication confirmation");
                        return;
                    }
                    reconnects = 0;
                    receiving.connectedSince = env.wallClock().instant();
                    receiving.reconnect = true;
                    receiving.report(NoticeTopic.CONNECTION.normal("Treasury OUT identity verified as cinfrascitizen."));
                    receiving.reporting = false;
                    SeqClient.LOGGER.info("[TreasuryAuth] Minecraft session proof accepted by backend");
                }
                case "authenticated" -> signedIn(receiving, json);
                case "guild_alliance_revision", "guild_alliance_snapshot_result" -> {
                    receiving.allianceRevision = Math.max(receiving.allianceRevision, json.get("revision").getAsLong());
                    SeqClient.LOGGER.info("[GuildAllianceSnapshot] backend {}", json);
                }
                case "report_recorded" -> {
                    if (receiving.reportReceipts && forPlayingAccount(receiving)) {
                        UUID id = UUID.fromString(extractPrimitiveString(json, "report_id"));
                        if (receiving.sentReports.remove(id) != null) reports.remove(id);
                    }
                }
                case "guild_rank_recorded" -> {
                    String observationId = extractPrimitiveString(json, "observation_id");
                    guildRankObservations.acknowledge(observationId);
                    SeqClient.LOGGER.info("[GuildRank] Backend recorded observation id={}", observationId);
                }
                case "connected_users" -> {
                    boolean wasMembershipProbe = receiving.standing == Standing.PROBING;
                    if (wasMembershipProbe || receiving.standing == Standing.NON_MEMBER) {
                        receiving.standing = Standing.MEMBER;
                        flushReport(null);
                    }
                    List<String> users = new ArrayList<>();
                    json.getAsJsonArray("users").forEach(el -> users.add(el.getAsString()));
                    SeqClient.LOGGER.info(
                            "[WebSocket] connected_users received count={} waiting={}",
                            users.size(),
                            receiving.connectedUsersCallbacks.size());
                    if (!receiving.answerConnectedUsers(users) && !wasMembershipProbe) {
                        SeqClient.LOGGER.warn("[WebSocket] connected_users had no callback listener");
                    }
                }
                case "bomb_share_prompt" -> {
                    List<BombShareType> requestedTypes =
                            parseBombShareTypes(json.has("requested_types") ? json.getAsJsonArray("requested_types") : null);
                    BombSharePromptMessage prompt = new BombSharePromptMessage(
                            extractPrimitiveString(json, "request_id"),
                            extractPrimitiveString(json, "requester_username"),
                            extractPrimitiveString(json, "canonical_key"),
                            requestedTypes,
                            json.has("expires_at") && !json.get("expires_at").isJsonNull()
                                    ? Instant.parse(json.get("expires_at").getAsString())
                                    : null,
                            json.has("first_prompt")
                                    && json.get("first_prompt").isJsonPrimitive()
                                    && json.get("first_prompt").getAsBoolean());
                    if (prompt.requestId() != null) {
                        receiving.bombSharePrompts.put(prompt.requestId(), prompt);
                    }
                    deliver(Inbound.BOMB_SHARE_PROMPT, prompt);
                }
                case "bomb_share_result" -> {
                    BombShareResultMessage result = new BombShareResultMessage(
                            extractPrimitiveString(json, "request_id"),
                            extractPrimitiveString(json, "canonical_key"),
                            parseBombShareTypes(json.has("requested_types") ? json.getAsJsonArray("requested_types") : null),
                            parsePrimitiveStringArray(json.has("worlds") ? json.getAsJsonArray("worlds") : null),
                            json.has("share_count") && json.get("share_count").isJsonPrimitive()
                                    ? json.get("share_count").getAsInt()
                                    : 0);
                    if (result.requestId() != null) {
                        receiving.bombSharePrompts.remove(result.requestId());
                    }
                    deliver(Inbound.BOMB_SHARE_RESULT, result);
                }
                case "treasury_out_recorded" -> settleTreasury(json, type);
                case "guild_storage_snapshot" -> {
                    long emeraldCurrent = json.get("emerald_current").getAsLong();
                    long emeraldMax = json.get("emerald_max").getAsLong();
                    long aspectCurrent = json.get("aspect_current").getAsLong();
                    long aspectMax = json.get("aspect_max").getAsLong();
                    SeqClient.LOGGER.info(
                            "[WebSocket] Applying guild_storage_snapshot emerald={}/{} aspect={}/{}",
                            emeraldCurrent,
                            emeraldMax,
                            aspectCurrent,
                            aspectMax);
                    env.game().applyGuildStorageSnapshot(emeraldCurrent, emeraldMax, aspectCurrent, aspectMax);
                }
                case "war_state" -> warState.received(WAR_GSON.fromJson(json, WarState.class));
                case "guild_chat" -> {
                    ConnectionEnvironment.Game game = env.game();
                    guildChatDelivery(json,
                            () -> receiving.socket.isOpen() && receiving.signedIn()
                                    && receivedConnection != null && receivedConnection == game.serverConnection()
                                    && receivedAccount != null && receivedAccount == game.account()
                                    && forPlayingAccount(receiving),
                            game::inServerQueue)
                            .run();
                }
                case "discord_chat" -> {
                    if (receivedAccount != null && receivedAccount == env.game().account()
                            && forPlayingAccount(receiving)) {
                        receiveDiscordChat(json);
                    }
                }
                case "party_finder_update" -> deliver(Inbound.PARTY_FINDER_UPDATE, new PartyFinderUpdateMessage(
                        json.has("action") && !json.get("action").isJsonNull() ? json.get("action").getAsString() : "unknown",
                        json.getAsJsonObject("listing"),
                        receivedConnection));
                case "raid_profile_update" -> {
                    if (json.has("profile") && json.get("profile").isJsonObject()) {
                        deliver(Inbound.RAID_PROFILE_UPDATE, new RaidProfileUpdateMessage(
                                extractPrimitiveString(json, "action"), json.getAsJsonObject("profile")));
                    }
                }
                case "party_finder_invite" -> deliver(Inbound.PARTY_FINDER_INVITE, new PartyFinderInviteMessage(
                        json.get("listing_id").getAsLong(),
                        json.get("inviter_uuid").getAsString(),
                        json.get("invite_token").getAsString(),
                        json.has("listing") && json.get("listing").isJsonObject() ? json.getAsJsonObject("listing") : null,
                        receivedConnection));
                case "party_finder_stale_warning" -> deliver(Inbound.PARTY_FINDER_STALE_WARNING, new PartyFinderStaleWarningMessage(
                        extractPrimitiveString(json, "reason"),
                        json.get("listing_id").getAsLong(),
                        json.has("disband_at") && !json.get("disband_at").isJsonNull()
                                ? Instant.parse(json.get("disband_at").getAsString())
                                : null,
                        json.has("minutes_remaining") ? json.get("minutes_remaining").getAsLong() : 0L,
                        receivedConnection));
                case "error" -> handleBackendError(receiving, json, receivedConnection);
                default -> SeqClient.LOGGER.warn("[WebSocket] Unhandled incoming message type={}", type);
            }
        } catch (Exception e) {
            SeqClient.LOGGER.error("[WebSocket] Failed to handle message payload={}", forLog(message), e);
        }
    }

    private static void receiveDiscordChat(JsonObject json) {
        String username = json.get("username").getAsString();
        String msg = json.get("message").getAsString();
        ConfigManager configManager = SeqClient.configManager;
        if (configManager != null
                && shouldIgnoreDiscordChatSender(username, configManager.ignoredBridgeUsers())) {
            SeqClient.LOGGER.debug("[WebSocket] Ignoring discord_chat from {}", username);
            return;
        }
        DiscordReply reply = DiscordReply.parse(json.get("reply"));
        JsonElement text = json.get("text");
        boolean replies = reply != null
                && text != null
                && text.isJsonPrimitive()
                && text.getAsJsonPrimitive().isString();
        String body = replies ? text.getAsString() : msg;
        var stickers = DiscordSticker.parseAll(json.get("stickers"));
        String content = DiscordSticker.withoutFallback(body, stickers);
        if (content.equals(body)) stickers = List.of();
        deliver(Inbound.DISCORD_CHAT, new DiscordChatMessage(
                username,
                content,
                extractPrimitiveString(json, "discord_id"),
                DiscordEmoji.parseAll(json.get("emojis")),
                replies ? reply : null,
                DiscordMention.parseAll(json.get("mentions"), content), stickers));
    }

    public static void receivePreviewBridgeFrame(String frame) {
        String message = BridgeMedia.rewrite(frame);
        if (message == null) return;
        try {
            JsonObject json = GSON.fromJson(message, JsonObject.class);
            if (json != null && json.has("type") && "discord_chat".equals(json.get("type").getAsString()))
                receiveDiscordChat(json);
        } catch (Exception e) {
            SeqClient.LOGGER.error("[WebSocket] Failed to handle preview frame payload={}", forLog(message), e);
        }
    }

    private boolean forPlayingAccount(Attempt receiving) {
        return receiving.account != null && receiving.account.equals(env.game().profileId());
    }

    private static boolean supports(JsonObject authenticated, String feature) {
        return authenticated.has(feature)
                && authenticated.get(feature).isJsonPrimitive()
                && authenticated.get(feature).getAsBoolean();
    }

    private void signedIn(Attempt receiving, JsonObject json) {
        if (receiving.treasury) {
            SeqClient.LOGGER.warn("[TreasuryAuth] Ignoring bearer-authenticated response on Treasury-only WebSocket");
            return;
        }
        reconnects = 0;
        authRejections = 0;
        signInBackoff.reset();
        if (json.has("alliance_revision")) {
            receiving.allianceRevision = Math.max(receiving.allianceRevision, json.get("alliance_revision").getAsLong());
        }
        receiving.rankTracking = supports(json, "guild_rank_tracking_supported");
        receiving.guildJoins = supports(json, "guild_join_supported");
        receiving.reportReceipts = supports(json, "report_receipts_supported");
        if (receiving.rankTracking) {
            SeqClient.LOGGER.info("[GuildRank] Backend supports rank tracking");
        } else {
            SeqClient.LOGGER.warn("[GuildRank] Backend did not advertise rank tracking; observations are held for up to "
                    + "10 minutes. Reconnect after the backend deployment finishes.");
        }
        receiving.connectedSince = env.wallClock().instant();
        receiving.reconnect = true;
        receiving.standing = Standing.PROBING;
        String discordUser = discordUsernameIn(json);
        discordNameDelivery(discordUser, receiving.account,
                () -> env.tokens().sessionId() == receiving.session,
                SeqClient.configManager::setDiscordUsername).run();
        if (discordUser != null) {
            receiving.report(NoticeTopic.CONNECTION.normal("Connected as " + discordUser));
        }
        receiving.reporting = false;
        sendPrepared(receiving, "get_connected", null);
        flushPendingGuildWarEvents();
        sendLocalPartyClassUpdate();
    }

    private void handleBackendError(Attempt receiving, JsonObject json, Object receivedConnection) {
        String error = extractBackendErrorMessage(json);
        String backendCode = extractBackendErrorCode(json);
        String capability = extractCapability(json);
        int status = extractStatusCode(json);

        if (settleTreasury(json, "error")) {
            if ("token_invalid".equalsIgnoreCase(backendCode)) {
                rejectToken(receiving, null, AuthErrorCode.TOKEN_INVALID,
                        "Backend rejected the stored token. Re-authentication required.");
            } else if ("mod_version_unsupported".equalsIgnoreCase(backendCode)) {
                receiving.reconnect = false;
            }
            return;
        }

        BackendErrorClassifier.Kind kind = BackendErrorClassifier.classify(
                new BackendErrorClassifier.BackendError(
                        extractPrimitiveString(json, "request_id"),
                        backendCode,
                        status,
                        capability,
                        error,
                        extractPrimitiveString(json, "context"),
                        extractPrimitiveString(json, "request_type")),
                receiving.treasury);
        if (kind != BackendErrorClassifier.Kind.GUILD_CHAT_SENDER_NOT_IN_GUILD
                && kind != BackendErrorClassifier.Kind.NOT_A_SEQUOIA_MEMBER) {
            SeqClient.LOGGER.warn("[WebSocket] Backend error status={} code={} kind={} message={}", status, backendCode, kind, error);
        }

        switch (kind) {
            case TREASURY_AUTH_FAILED -> treasuryFailed(receiving, "Treasury identity verification failed: " + error);
            case GUILD_CHAT_SENDER_NOT_IN_GUILD -> SeqClient.LOGGER.info(
                    "[WebSocket] Guild chat relay rejected because sender is not in guild");
            case NOT_A_SEQUOIA_MEMBER -> disableMemberFeatures(receiving);
            case VERSION_UNSUPPORTED -> {
                if (shouldDisableReconnectForVersionRejection(capability)) {
                    receiving.reconnect = false;
                }
                maybeNotifyVersionRejection(receiving, capability, extractMinimumSafeVersion(json), error);
            }
            case SESSION_AUTH_INVALID -> rejectToken(receiving,
                    NoticeTopic.CONNECTION.error("Invalid auth request. Run /seq connect to start a fresh backend session."), null, null);
            case TOKEN_INVALID, TOKEN_EXPIRED -> {
                boolean expired = kind == BackendErrorClassifier.Kind.TOKEN_EXPIRED;
                String rejection = expired
                        ? "Backend token expired. Re-authentication required."
                        : "Backend rejected the stored token. Re-authentication required.";
                rejectToken(receiving, NoticeTopic.CONNECTION.normal(rejection),
                        expired ? AuthErrorCode.TOKEN_EXPIRED : AuthErrorCode.TOKEN_INVALID, rejection);
            }
            case PARTY_FINDER -> {
                if (forPlayingAccount(receiving)) {
                    env.game().showPartyFinderError(error, receivedConnection);
                }
            }
            case CAPABILITY_DENIED -> {
                SeqClient.LOGGER.info("[WebSocket] Capability authorization rejected capability={} message={}", capability, error);
                notify(NoticeTopic.CONNECTION.error(formatCapabilityAccessDenied(capability, error)));
            }
            case NOT_IN_GUILD -> {
                receiving.standing = Standing.NOT_IN_GUILD;
                notify(NoticeTopic.CONNECTION.error("Access denied by backend authorization."));
                SeqClient.LOGGER.warn("[WebSocket] Guild error detected; disabling auto-reconnect and closing socket");
                receiving.reconnect = false;
                closeFromClient(receiving, NORMAL_CLOSE, "");
            }
            case VALIDATION -> notify(NoticeTopic.CONNECTION.error(error));
            case OTHER -> {
                if (otherErrors.shouldShow(error)) {
                    notify(NoticeTopic.CONNECTION.error("Error: " + error));
                }
            }
        }
    }

    private void disableMemberFeatures(Attempt receiving) {
        pendingGuildWarEvents.clear();
        if (receiving.standing == Standing.NON_MEMBER) {
            SeqClient.LOGGER.debug("[WebSocket] Additional non-member feature rejection suppressed");
            return;
        }
        if (receiving.signedIn()) {
            receiving.standing = Standing.NON_MEMBER;
        }
        SeqClient.LOGGER.info("[WebSocket] Non-member session detected; Sequoia-only features are disabled");
        notify(NoticeTopic.CONNECTION.normal("You are not a Sequoia member. Sequoia-only features are disabled for this session."));
    }

    private static boolean settleTreasury(JsonObject json, String type) {
        if ("treasury_out_recorded".equals(type)) {
            deliver(Inbound.TREASURY_OUT_RECORDED, GSON.fromJson(json, TreasuryOutRecordedMessage.class));
            return true;
        }
        String requestId = extractPrimitiveString(json, "request_id");
        return "error".equals(type) && requestId != null && deliver(Inbound.TREASURY_OUT_ERROR,
                new TreasuryOutErrorMessage(requestId, extractBackendErrorCode(json), extractBackendErrorMessage(json)));
    }

    private static void settleTreasuryReply(String message) {
        try {
            JsonObject json = GSON.fromJson(message, JsonObject.class);
            String type = json == null ? null : extractPrimitiveString(json, "type");
            if (type == null || !settleTreasury(json, type)) {
                SeqClient.LOGGER.debug("[WebSocket] Ignoring message from a connection that was ended, refused or replaced");
            }
        } catch (RuntimeException e) {
            SeqClient.LOGGER.debug("[WebSocket] Ignoring unreadable message from an ended connection", e);
        }
    }

    public record Inbound<T>(String name) {
        public static final Inbound<GuildChatMessage> GUILD_CHAT = new Inbound<>("guild_chat");
        public static final Inbound<DiscordChatMessage> DISCORD_CHAT = new Inbound<>("discord_chat");
        public static final Inbound<PartyFinderUpdateMessage> PARTY_FINDER_UPDATE = new Inbound<>("party_finder_update");
        public static final Inbound<PartyFinderInviteMessage> PARTY_FINDER_INVITE = new Inbound<>("party_finder_invite");
        public static final Inbound<PartyFinderStaleWarningMessage> PARTY_FINDER_STALE_WARNING =
                new Inbound<>("party_finder_stale_warning");
        public static final Inbound<RaidProfileUpdateMessage> RAID_PROFILE_UPDATE = new Inbound<>("raid_profile_update");
        public static final Inbound<BombSharePromptMessage> BOMB_SHARE_PROMPT = new Inbound<>("bomb_share_prompt");
        public static final Inbound<BombShareResultMessage> BOMB_SHARE_RESULT = new Inbound<>("bomb_share_result");
        public static final Inbound<TreasuryOutRecordedMessage> TREASURY_OUT_RECORDED = new Inbound<>("treasury_out_recorded");
        public static final Inbound<TreasuryOutErrorMessage> TREASURY_OUT_ERROR = new Inbound<>("treasury_out_error");
    }

    public static <T> void listen(Inbound<T> type, Consumer<? super T> listener) {
        claim(type, message -> {
            listener.accept(message);
            return true;
        });
    }

    @SuppressWarnings("unchecked")
    public static <T> void claim(Inbound<T> type, Predicate<? super T> listener) {
        listeners.computeIfAbsent(type, ignored -> new CopyOnWriteArrayList<>()).add((Predicate<Object>) listener);
    }

    private static <T> boolean deliver(Inbound<T> type, T message) {
        List<Predicate<Object>> heard = listeners.getOrDefault(type, List.of());
        if (heard.isEmpty()) {
            SeqClient.LOGGER.debug("[WebSocket] Nobody listens for {}", type.name());
        }
        boolean claimed = false;
        for (Predicate<Object> listener : heard) {
            claimed |= listener.test(message);
        }
        return claimed;
    }

    public Optional<BombSharePromptMessage> getPendingBombSharePrompt(String requestId) {
        Attempt latest = attempt;
        if (latest == null || requestId == null || requestId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(latest.bombSharePrompts.get(requestId));
    }

    public Optional<BombSharePromptMessage> removePendingBombSharePrompt(String requestId) {
        Attempt latest = attempt;
        if (latest == null || requestId == null || requestId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(latest.bombSharePrompts.remove(requestId));
    }

    public boolean hasPendingBombSharePrompt(String requestId) {
        return getPendingBombSharePrompt(requestId).isPresent();
    }

    static String forLog(String message) {
        return truncate(message == null ? null : INVITE_TOKEN.matcher(message).replaceAll("$1<hidden>"), 512);
    }

    private static String truncate(String input, int maxLength) {
        if (input == null) {
            return "null";
        }
        if (input.length() <= maxLength) {
            return input;
        }
        return input.substring(0, maxLength) + "...";
    }

    public boolean isDiscordLinked() {
        return hasDiscordUsername(getLinkedDiscordUsername());
    }

    public String getLinkedDiscordUsername() {
        return SeqClient.configManager.getDiscordUsername(env.game().profileId());
    }

    static boolean shouldUseTreasuryOnlyConnection(String activeMinecraftUsername) {
        return TreasuryOutManager.isTreasuryMinecraftAccount(activeMinecraftUsername);
    }

    private static String sanitizeAvatarUrl(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            return null;
        }
        String trimmed = avatarUrl.trim();
        if (!URL_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                return null;
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                return null;
            }
            return trimmed;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String sanitizeMinecraftUsername(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        String trimmed = username.trim();
        if (!MC_USERNAME_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        return trimmed;
    }

    private static String sanitizeNickname(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return null;
        }
        String trimmed = nickname.trim();
        if (trimmed.length() > 64) {
            return null;
        }
        return trimmed;
    }

    private static int extractStatusCode(JsonObject json) {
        if (json == null) {
            return -1;
        }
        if (json.has("status") && json.get("status").isJsonPrimitive()) {
            try {
                return json.get("status").getAsInt();
            } catch (Exception ignored) {
            }
        }
        if (json.has("code") && json.get("code").isJsonPrimitive()) {
            try {
                return json.get("code").getAsInt();
            } catch (Exception ignored) {
            }
        }
        return -1;
    }

    private static String extractBackendErrorCode(JsonObject json) {
        return extractPrimitiveString(json, "code");
    }

    private static String extractBackendErrorMessage(JsonObject json) {
        if (json == null) {
            return "Unknown backend error";
        }
        String message = extractPrimitiveString(json, "message");
        if (message != null) {
            return message;
        }
        message = extractPrimitiveString(json, "error");
        if (message != null) {
            return message;
        }
        message = extractPrimitiveString(json, "detail");
        if (message != null) {
            return message;
        }
        return "Unknown backend error";
    }

    private static String extractMinimumSafeVersion(JsonObject json) {
        return extractPrimitiveString(json, "minimum_safe_version");
    }

    private static String extractCapability(JsonObject json) {
        return extractPrimitiveString(json, "capability");
    }

    static boolean shouldDisableReconnectForVersionRejection(String capability) {
        return capability == null || capability.isBlank();
    }

    private static String formatCapabilityAccessDenied(String capability, String backendMessage) {
        String feature = capability.replace('_', ' ');
        if (backendMessage != null && !backendMessage.isBlank() && !"Unknown backend error".equals(backendMessage)) {
            return feature + " unavailable: " + backendMessage;
        }
        return feature + " unavailable for this account.";
    }

    private void maybeNotifyVersionRejection(
            Attempt receiving, String capability, String minimumSafeVersion, String backendMessage) {
        String scope = capability == null || capability.isBlank() ? "general" : capability;
        int count = versionRejectionCounts.merge(scope, 1, Integer::sum);
        OutboundMessageType outbound = OutboundMessageType.of(scope);
        int interval = outbound == null ? 0 : outbound.versionReminderEvery();
        if (count != 1 && (interval == 0 || count % interval != 0)) {
            return;
        }
        if (capability == null || capability.isBlank()) {
            receiving.versionRejectionShown = true;
        }

        if (count == 1) {
            if (backendMessage != null && !backendMessage.isBlank() && !"Unknown backend error".equals(backendMessage)) {
                notify(NoticeTopic.UPDATE.error(backendMessage));
                return;
            }
            String targetVersion = minimumSafeVersion != null && !minimumSafeVersion.isBlank()
                    ? minimumSafeVersion
                    : "the required version";
            notify(NoticeTopic.UPDATE.error("Update Sequoia to at least " + targetVersion + "."));
            return;
        }

        String feature = outbound != null && outbound.featureName() != null
                ? outbound.featureName()
                : "Sequoia features";
        String targetVersion = minimumSafeVersion != null && !minimumSafeVersion.isBlank()
                ? minimumSafeVersion
                : "a newer version";
        notify(NoticeTopic.UPDATE.normal("Sequoia is outdated. Some " + feature + " may not work until you update to " + targetVersion + "."));
    }

    private static String extractPrimitiveString(JsonObject json, String key) {
        if (!json.has(key) || !json.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            String value = json.get(key).getAsString();
            if (value == null || value.isBlank()) {
                return null;
            }
            return value;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<BombShareType> parseBombShareTypes(JsonArray requestedTypesJson) {
        if (requestedTypesJson == null) {
            return List.of();
        }

        List<BombShareType> requestedTypes = new ArrayList<>();
        requestedTypesJson.forEach(element -> BombShareType.fromWireValue(element.getAsString()).ifPresent(type -> {
            if (!requestedTypes.contains(type)) {
                requestedTypes.add(type);
            }
        }));
        return List.copyOf(requestedTypes);
    }

    private static List<String> parsePrimitiveStringArray(JsonArray jsonArray) {
        if (jsonArray == null) {
            return List.of();
        }

        List<String> values = new ArrayList<>();
        jsonArray.forEach(element -> {
            if (element != null && element.isJsonPrimitive()) {
                String value = element.getAsString();
                if (value != null && !value.isBlank()) {
                    values.add(value.trim());
                }
            }
        });
        return List.copyOf(values);
    }

    public String getUptimeString() {
        Instant connectedSince = getConnectedSince();
        if (connectedSince == null) return null;
        java.time.Duration dur = java.time.Duration.between(connectedSince, env.wallClock().instant());
        long hours = dur.toHours();
        long mins = dur.toMinutesPart();
        long secs = dur.toSecondsPart();
        if (hours > 0) return hours + "h " + mins + "m";
        if (mins > 0) return mins + "m " + secs + "s";
        return secs + "s";
    }

    static boolean hasDiscordUsername(String discordUsername) {
        return discordUsername != null && !discordUsername.isBlank();
    }

    static boolean shouldIgnoreDiscordChatSender(String username, Collection<String> ignoredBridgeUsers) {
        if (username == null || ignoredBridgeUsers == null) {
            return false;
        }
        String loweredUsername = username.toLowerCase(Locale.ROOT);
        for (String ignoredBridgeUser : ignoredBridgeUsers) {
            if (ignoredBridgeUser != null && !ignoredBridgeUser.isBlank() && loweredUsername.contains(ignoredBridgeUser)) {
                return true;
            }
        }
        return false;
    }

    static Runnable discordNameDelivery(String discordUsername, UUID account, BooleanSupplier signInCurrent,
            java.util.function.BiConsumer<UUID, String> store) {
        return () -> {
            if (account == null || !signInCurrent.getAsBoolean()) {
                SeqClient.LOGGER.debug("[WebSocket] Ignoring the Discord name of a sign-in that has ended");
                return;
            }
            store.accept(account, discordUsername);
        };
    }

    static String discordUsernameIn(JsonObject reply) {
        JsonElement name = reply == null ? null : reply.get("discord_username");
        if (name == null || !name.isJsonPrimitive()) {
            return null;
        }
        String value = name.getAsString();
        return hasDiscordUsername(value) ? value : null;
    }

    public record GuildChatMessage(String username, String nickname, String message) {}

    public record DiscordChatMessage(
            String username, String message, String discordId, List<DiscordEmoji> emojis, DiscordReply reply,
            List<DiscordMention> mentions, List<DiscordSticker> stickers) {

        public DiscordChatMessage(String username, String message, String discordId, List<DiscordEmoji> emojis,
                                  DiscordReply reply, List<DiscordMention> mentions) {
            this(username, message, discordId, emojis, reply, mentions, List.of());
        }

        public DiscordChatMessage(String username, String message, String discordId, List<DiscordEmoji> emojis,
                                  DiscordReply reply) {
            this(username, message, discordId, emojis, reply, List.of());
        }

        public DiscordChatMessage {
            stickers = List.copyOf(stickers);
            mentions = mentions == null ? List.of() : List.copyOf(mentions);
            emojis = emojis == null ? List.of() : List.copyOf(emojis);
        }

        public DiscordChatMessage(String username, String message, String discordId, List<DiscordEmoji> emojis) {
            this(username, message, discordId, emojis, null);
        }

        public DiscordChatMessage(String username, String message, String discordId) {
            this(username, message, discordId, List.of());
        }

        public DiscordChatMessage(String username, String message) {
            this(username, message, null);
        }
    }

    public record PartyFinderUpdateMessage(String action, JsonObject listingJson, Object serverConnection) {}

    public record RaidProfileUpdateMessage(String action, JsonObject profileJson) {

        public boolean isRemoval() {
            return "removed".equalsIgnoreCase(action);
        }
    }

    public record PartyFinderInviteMessage(
            long listingId, String inviterUUID, String inviteToken, JsonObject listingJson, Object serverConnection) {}

    public record PartyFinderStaleWarningMessage(
            String reason, long listingId, Instant disbandAt, long minutesRemaining, Object serverConnection) {}

    public record BombSharePromptMessage(
            String requestId,
            String requesterUsername,
            String canonicalKey,
            List<BombShareType> requestedTypes,
            Instant expiresAt,
            boolean firstPrompt) {}

    public record BombShareResultMessage(
            String requestId,
            String canonicalKey,
            List<BombShareType> requestedTypes,
            List<String> worlds,
            int shareCount) {}
}
