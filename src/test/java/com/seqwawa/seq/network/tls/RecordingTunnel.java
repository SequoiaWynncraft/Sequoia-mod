package com.seqwawa.seq.network.tls;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * An HTTP proxy on this machine that tunnels CONNECT requests and reads, from each server's first
 * bytes, the TLS group the server chose. The traffic stays end to end: the client checks the real
 * server's certificate, and the tunnel sees only the plaintext hello.
 */
public final class RecordingTunnel implements AutoCloseable {

    /** One tunnelled connection: where it went and what the server chose. */
    public record Handshake(String host, TlsHellos.ServerHello hello) {}

    private final ServerSocket listener;
    private final List<Handshake> handshakes = new CopyOnWriteArrayList<>();

    public RecordingTunnel() throws IOException {
        listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        daemon(this::accept);
    }

    public int port() {
        return listener.getLocalPort();
    }

    /** The handshakes so far, in the order the servers answered. */
    public List<Handshake> handshakes() {
        return List.copyOf(handshakes);
    }

    @Override
    public void close() throws IOException {
        listener.close();
    }

    private void accept() {
        while (!listener.isClosed()) {
            try {
                Socket client = listener.accept();
                daemon(() -> tunnel(client));
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void tunnel(Socket client) {
        try (client) {
            String request = head(client.getInputStream());
            String target = request.split(" ")[1];
            String host = target.substring(0, target.lastIndexOf(':'));
            try (Socket server = new Socket(host, Integer.parseInt(target.substring(target.lastIndexOf(':') + 1)))) {
                client.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                client.getOutputStream().flush();
                daemon(() -> pump(client, server));
                // The hello reader takes exactly the hello's records, so the rest follows untouched.
                handshakes.add(new Handshake(host, TlsHellos.serverHello(new Tee(server.getInputStream(), client.getOutputStream()))));
                server.getInputStream().transferTo(client.getOutputStream());
            }
        } catch (IOException ended) {
            // Either side hung up.
        }
    }

    private static void pump(Socket client, Socket server) {
        try {
            client.getInputStream().transferTo(server.getOutputStream());
            server.shutdownOutput();
        } catch (IOException ended) {
            // Either side hung up.
        }
    }

    /** The CONNECT request's head, read byte by byte so that nothing after it is consumed. */
    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        while (!head.toString(StandardCharsets.US_ASCII).endsWith("\r\n\r\n")) {
            int next = in.read();
            if (next < 0) {
                throw new IOException("The client hung up before its request ended");
            }
            head.write(next);
        }
        return head.toString(StandardCharsets.US_ASCII);
    }

    private static void daemon(Runnable task) {
        Thread thread = new Thread(task, "recording-tunnel");
        thread.setDaemon(true);
        thread.start();
    }

    /** Passes on to {@code copy} every byte read through it, as it is read. */
    private static final class Tee extends FilterInputStream {
        private final OutputStream copy;

        Tee(InputStream in, OutputStream copy) {
            super(in);
            this.copy = copy;
        }

        @Override
        public int read() throws IOException {
            int next = super.read();
            if (next >= 0) {
                copy.write(next);
                copy.flush();
            }
            return next;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) {
                copy.write(buffer, offset, read);
                copy.flush();
            }
            return read;
        }
    }
}
