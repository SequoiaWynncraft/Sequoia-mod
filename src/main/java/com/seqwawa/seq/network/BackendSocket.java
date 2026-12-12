package com.seqwawa.seq.network;

import java.net.URI;
import java.util.Map;

interface BackendSocket {

    void connect(Map<String, String> headers);

    boolean isOpen();

    boolean isClosing();

    boolean send(String text);

    void close(int code, String reason);

    URI uri();

    interface Listener {

        void onOpen();

        void onMessage(String message);

        void onClose(int code, String reason, boolean remote, boolean byClient);

        void onError(Exception error);
    }

    @FunctionalInterface
    interface Factory {
        BackendSocket create(URI uri, Listener listener);
    }
}
