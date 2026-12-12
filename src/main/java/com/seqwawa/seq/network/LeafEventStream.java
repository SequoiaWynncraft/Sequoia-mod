package com.seqwawa.seq.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import com.seqwawa.seq.network.tls.SequoiaTls;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

public final class LeafEventStream {

    private static final long FIRST_RETRY_MS = 5_000;
    private static final long LONGEST_RETRY_MS = 60_000;
    private static final long NOT_MEMBER_RETRY_MS = 15 * 60_000;

    private static final HttpClient HTTP = SequoiaTls.httpClient().connectTimeout(Duration.ofSeconds(10)).build();

    private final Function<Boolean, CompletableFuture<String>> tokens;
    private final Consumer<UnlockPopup> show;
    private final Runnable leafChanged;
    private volatile Thread worker;
    private volatile Stream<String> open;
    private volatile String lastEventId;

    public LeafEventStream(Function<Boolean, CompletableFuture<String>> tokens, String resumeAfter,
            Consumer<UnlockPopup> show, Runnable leafChanged) {
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.lastEventId = resumeAfter;
        this.show = Objects.requireNonNull(show, "show");
        this.leafChanged = Objects.requireNonNull(leafChanged, "leafChanged");
    }

    public static LeafEventStream getInstance() {
        return SessionManager.getInstance().current().leafEvents();
    }

    public synchronized void tick(boolean allowed) {
        boolean wanted = allowed && WynncraftServerPolicy.isCurrentServerAllowed() && ConnectionManager.isConnected();
        if (wanted && worker == null) {
            Thread thread = new Thread(this::run, "seq-leaf-events");
            thread.setDaemon(true);
            worker = thread;
            thread.start();
        } else if (!wanted && worker != null) {
            stop();
        }
    }

    public String cursor() {
        return lastEventId;
    }

    synchronized boolean advanceCursor(Thread reader, String eventId) {
        if (worker != reader) return false;
        if (eventId != null) lastEventId = eventId;
        return true;
    }

    void readAsWorker(Stream<String> lines) {
        synchronized (this) {
            worker = Thread.currentThread();
        }
        read(lines);
    }

    public synchronized void stop() {
        Thread thread = worker;
        worker = null;
        Stream<String> stream = open;
        if (stream != null) stream.close();
        if (thread != null) thread.interrupt();
    }

    private void run() {
        long retryMs = FIRST_RETRY_MS;
        boolean freshToken = false;
        while (worker == Thread.currentThread()) {
            long waitMs = retryMs;
            try {
                String token = tokens.apply(freshToken).get(30, TimeUnit.SECONDS);
                freshToken = false;
                HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(BuildConfig.LEAF_API_URL + "/v1/me/events/stream"))
                        .header("Authorization", "Bearer " + token)
                        .header("Accept", "text/event-stream")
                        .header(ClientVersion.MOD_VERSION_HEADER, ClientVersion.resolveInstalledVersion())
                        .GET();
                if (lastEventId != null) request.header("Last-Event-ID", lastEventId);
                HttpResponse<Stream<String>> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofLines());
                int status = response.statusCode();
                if (status != 200) {
                    response.body().close();
                    if (status == 401) freshToken = true;
                    if (status == 403) waitMs = NOT_MEMBER_RETRY_MS;
                } else {
                    retryMs = FIRST_RETRY_MS;
                    waitMs = 1_000;
                    read(response.body());
                }
            } catch (InterruptedException interrupted) {
                return;
            } catch (Exception failure) {
                SeqClient.LOGGER.debug("[Leaf] Event stream interrupted", failure);
            }
            if (worker != Thread.currentThread()) return;
            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException interrupted) {
                return;
            }
            retryMs = Math.min(LONGEST_RETRY_MS, retryMs * 2);
        }
    }

    private void read(Stream<String> lines) {
        open = lines;
        try (lines) {
            SseParser parser = new SseParser();
            Iterator<String> iterator = lines.iterator();
            while (worker == Thread.currentThread() && iterator.hasNext()) {
                SseParser.Event event = parser.accept(iterator.next());
                if (!advanceCursor(Thread.currentThread(), parser.lastEventId())) return;
                if (event != null) deliver(event, show, leafChanged);
            }
        } finally {
            open = null;
        }
    }

    static void deliver(SseParser.Event event, Consumer<UnlockPopup> show, Runnable changed) {
        changed.run();
        dispatch(event, show);
    }

    static void dispatch(SseParser.Event event, Consumer<UnlockPopup> show) {
        JsonObject data;
        try {
            JsonElement parsed = JsonParser.parseString(event.data());
            if (!parsed.isJsonObject()) return;
            JsonElement inner = parsed.getAsJsonObject().get("data");
            data = inner != null && inner.isJsonObject() ? inner.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException malformed) {
            return;
        }
        UnlockPopup popup = UnlockPopup.fromEvent(event.type(), data);
        if (popup == null) return;
        show.accept(popup);
    }
}
