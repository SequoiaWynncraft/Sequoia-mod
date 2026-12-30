package com.seqwawa.seq.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class FakeBackendSocket implements BackendSocket {

    private final URI uri;
    private final Listener listener;
    private Map<String, String> headers;
    private int connects;
    private boolean open;
    private boolean closing;
    private boolean byClient;
    private final List<String> frames = new ArrayList<>();
    private int closes;
    private int closeCode;
    private String closeReason;
    RuntimeException connectFailure;
    boolean stallWrites;

    FakeBackendSocket(URI uri, Listener listener) {
        this.uri = uri;
        this.listener = listener;
    }

    @Override
    public void connect(Map<String, String> headers) {
        if (connectFailure != null) {
            throw connectFailure;
        }
        if (++connects > 1) {
            throw new IllegalStateException("A socket connects once");
        }
        this.headers = Map.copyOf(headers);
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public boolean isClosing() {
        boolean answer = closing;
        if (startClosingAfterNextClosingCheck) {
            startClosingAfterNextClosingCheck = false;
            startClosingFromBackend();
        }
        return answer;
    }

    boolean startClosingAfterNextClosingCheck;
    boolean startClosingBeforeNextClose;

    @Override
    public boolean send(String text, Runnable written) {
        if (!open) {
            return false;
        }
        frames.add(text);
        if (!stallWrites) written.run();
        return true;
    }

    @Override
    public void close(int code, String reason) {
        if (startClosingBeforeNextClose) {
            startClosingBeforeNextClose = false;
            startClosingFromBackend();
        }
        if (closing) {
            return;
        }
        boolean connecting = !open;
        open = false;
        closing = true;
        byClient = true;
        closes++;
        closeCode = code;
        closeReason = reason;
        if (connecting) {
            listener.onClose(code, reason, false, true);
        }
    }

    @Override
    public URI uri() {
        return uri;
    }

    void open() {
        open = true;
        listener.onOpen();
    }

    void receive(String message) {
        listener.onMessage(message);
    }

    void closeFromBackend(int code, String reason) {
        startClosingFromBackend();
        finishClosingFromBackend(code, reason);
    }

    void startClosingFromBackend() {
        open = false;
        closing = true;
    }

    void finishClosingFromBackend(int code, String reason) {
        listener.onClose(code, reason, true, byClient);
    }

    void echoClientClose() {
        if (closes == 0) {
            throw new IllegalStateException("The client never closed this socket");
        }
        listener.onClose(closeCode, closeReason, true, true);
    }

    void closeLocally(int code, String reason) {
        open = false;
        closing = true;
        listener.onClose(code, reason, false, byClient);
    }

    void failToConnect(String message) {
        open = false;
        closing = true;
        listener.onError(new java.net.ConnectException(message));
        listener.onClose(-1, message, false, byClient);
    }

    void error(Exception error) {
        listener.onError(error);
    }

    boolean connected() {
        return connects > 0;
    }

    Map<String, String> headers() {
        return headers;
    }

    List<JsonObject> sent() {
        return frames.stream().map(frame -> JsonParser.parseString(frame).getAsJsonObject()).toList();
    }

    List<String> sentTypes() {
        return sent().stream().map(json -> json.get("type").getAsString()).toList();
    }

    JsonObject lastSent(String type) {
        List<JsonObject> matching = sent().stream()
                .filter(json -> type.equals(json.get("type").getAsString()))
                .toList();
        return matching.isEmpty() ? null : matching.getLast();
    }

    void clearSent() {
        frames.clear();
    }

    int closes() {
        return closes;
    }

    int closeCode() {
        return closeCode;
    }

    String closeReason() {
        return closeReason;
    }
}
