package com.seqwawa.seq.network.tls;

import static com.seqwawa.seq.network.tls.TlsHellos.X25519_MLKEM768;
import static com.seqwawa.seq.network.tls.TlsHellos.X25519_MLKEM768_CLIENT_SHARE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SequoiaTlsTest {

    private static final char[] PASSWORD = "sequoia".toCharArray();

    @Test
    void restRequestsOfferTheHybridFirst() throws Exception {
        TlsHellos.ClientHello hello = helloFrom(port -> SequoiaTls.httpClient().connectTimeout(Duration.ofSeconds(5)).build()
                .sendAsync(HttpRequest.newBuilder(URI.create("https://localhost:" + port + "/api")).GET().build(),
                        HttpResponse.BodyHandlers.discarding()));

        assertOffersTheHybridFirst(hello);
    }

    @Test
    void theBackendSocketOffersTheHybridFirst() throws Exception {
        TlsHellos.ClientHello hello = helloFrom(port -> SequoiaTls.httpClient().build().newWebSocketBuilder()
                .buildAsync(URI.create("wss://localhost:" + port + "/ws"), new WebSocket.Listener() {}));

        assertOffersTheHybridFirst(hello);
    }

    /** The whole handshake, both ends on the mod's TLS: the server signs with an EC key, then an RSA key (RSA-PSS). */
    @ParameterizedTest
    @ValueSource(strings = {"EC", "RSA"})
    void aHandshakeAgreesOnTheHybrid(String keyAlgorithm, @TempDir Path folder) throws Exception {
        SSLEngine[] engines = engines(selfSigned(folder, keyAlgorithm), "localhost");
        SSLEngine client = engines[0];
        SSLEngine server = engines[1];

        ByteArrayOutputStream serverWire = new ByteArrayOutputStream();
        Link link = new Link();
        link.handshake(client, server, serverWire);

        TlsHellos.ServerHello hello = TlsHellos.serverHello(new ByteArrayInputStream(serverWire.toByteArray()));
        assertEquals(TlsHellos.name(X25519_MLKEM768), TlsHellos.name(hello.group()));
        assertFalse(hello.retried(), "The server asked for another key share");
        assertEquals("TLSv1.3", client.getSession().getProtocol());
        assertEquals("ping", link.send(client, server, "ping"));
        assertEquals("pong", link.send(server, client, "pong"));
    }

    /** The JDK's trust manager checks the host name, as the HTTP client asks it to. */
    @Test
    void aCertificateForAnotherHostIsRefused(@TempDir Path folder) throws Exception {
        SSLEngine[] engines = engines(selfSigned(folder, "EC"), "sequoia.invalid");

        SSLException refused = assertThrows(SSLException.class,
                () -> new Link().handshake(engines[0], engines[1], new ByteArrayOutputStream()));

        Throwable cause = refused;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        assertInstanceOf(CertificateException.class, cause);
        assertTrue(cause.getMessage().contains("sequoia.invalid"), cause.getMessage());
    }

    /**
     * A server that shows a trusted certificate but signs with another key, as a man in the middle
     * holding only the certificate would, is refused. The server is the JDK's own TLS, so the client
     * checks signatures it did not make itself; with the right key the same server is accepted.
     */
    @ParameterizedTest
    @ValueSource(strings = {"EC", "RSA"})
    void aServerWithoutTheCertificatesKeyIsRefused(String keyAlgorithm, @TempDir Path folder) throws Exception {
        KeyStore trusted = selfSigned(Files.createDirectories(folder.resolve("trusted")), keyAlgorithm);
        KeyStore other = selfSigned(Files.createDirectories(folder.resolve("other")), keyAlgorithm);
        KeyStore impostor = KeyStore.getInstance("PKCS12");
        impostor.load(null, null);
        impostor.setKeyEntry("server", other.getKey("server", PASSWORD), PASSWORD, trusted.getCertificateChain("server"));

        SSLEngine client = clientEngine(trusted, "localhost");
        new Link().handshake(client, jdkServerEngine(trusted), new ByteArrayOutputStream());
        assertEquals("TLSv1.3", client.getSession().getProtocol());

        SSLException refused = assertThrows(SSLException.class, () -> new Link()
                .handshake(clientEngine(trusted, "localhost"), jdkServerEngine(impostor), new ByteArrayOutputStream()));
        List<String> messages = new ArrayList<>();
        for (Throwable cause = refused; cause != null; cause = cause.getCause()) {
            messages.add(String.valueOf(cause.getMessage()));
        }
        assertTrue(messages.stream().anyMatch(message -> message.contains("decrypt_error")), messages.toString());
    }

    /** A server engine on the JDK's own TLS (SunJSSE) with the key in {@code store}. */
    private static SSLEngine jdkServerEngine(KeyStore store) throws Exception {
        KeyManagerFactory keys = KeyManagerFactory.getInstance("PKIX", "SunJSSE");
        keys.init(store, PASSWORD);
        SSLContext context = SSLContext.getInstance("TLS", "SunJSSE");
        context.init(keys.getKeyManagers(), null, new SecureRandom());
        SSLEngine server = context.createSSLEngine();
        server.setUseClientMode(false);
        return server;
    }

    /**
     * A client engine for {@code host}, set up as the HTTP client sets up its own, on a context that
     * trusts {@code store}, and a server engine on the mod's TLS with the key in {@code store}.
     */
    private static SSLEngine[] engines(KeyStore store, String host) throws Exception {
        // Bouncy Castle's own key manager: it names TLS 1.3 key types its own way, which the JDK's does not know.
        KeyManagerFactory keys = KeyManagerFactory.getInstance("PKIX", SequoiaTls.provider());
        keys.init(store, PASSWORD);
        SSLContext serverContext = SSLContext.getInstance("TLS", SequoiaTls.provider());
        serverContext.init(keys.getKeyManagers(), null, new SecureRandom());

        SSLEngine server = serverContext.createSSLEngine();
        server.setUseClientMode(false);
        return new SSLEngine[] {clientEngine(store, host), server};
    }

    /** A client engine for {@code host}, set up as the HTTP client sets up its own, trusting {@code store}. */
    private static SSLEngine clientEngine(KeyStore store, String host) throws Exception {
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        SSLEngine client = SequoiaTls.context(trust).createSSLEngine(host, 443);
        client.setUseClientMode(true);
        SSLParameters parameters = client.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        parameters.setServerNames(List.of(new SNIHostName(host)));
        client.setSSLParameters(parameters);
        return client;
    }

    /** Where a third-party client builds its own HTTP client, and the host it reaches. */
    private static final Map<String, String> THIRD_PARTY = new TreeMap<>(Map.of(
            "dev/RigScript.java", "the local bridge rig's control port on 127.0.0.1, in dev builds only",
            "images/MediaDownload.java", "chat image hosts: Discord, Tenor, Giphy, Imgur, Klipy, fxtwitter",
            "managers/IngredientGuideManager.java", "api.wynncraft.com",
            "managers/PlayerHeadCache.java", "mc-heads.net",
            "map/GatheringNodeService.java", "api.wynncraft.com",
            "map/WorldEventService.java", "api.wynncraft.com",
            "network/WynncraftGuildClient.java", "api.wynncraft.com",
            "update/ReleaseDownload.java", "github.com",
            "update/UpdateManager.java", "api.github.com",
            "utils/PlayerNameCache.java", "api.mojang.com, sessionserver.mojang.com"));
    private static final Pattern BUILDS_A_CLIENT =
            Pattern.compile("HttpClient\\.newBuilder\\(|HttpClient\\.newHttpClient\\(|HttpClients\\.(custom|create)");

    /** A client of Sequoia's hosts starts from SequoiaTls; only those of other hosts build their own. */
    @Test
    void onlyThirdPartyClientsBuildTheirOwn() throws IOException {
        Path sources = Path.of("src/main/java/com/seqwawa/seq");
        List<String> building = new ArrayList<>();
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".java"))::iterator) {
                String name = sources.relativize(file).toString().replace('\\', '/');
                if (!name.startsWith("network/tls/") && BUILDS_A_CLIENT.matcher(Files.readString(file)).find()) {
                    building.add(name);
                }
            }
        }

        assertEquals(List.copyOf(THIRD_PARTY.keySet()), building.stream().sorted().toList(),
                "A client of Sequoia's hosts starts from SequoiaTls.httpClient(); a client of another host is listed"
                        + " in THIRD_PARTY with the host it reaches");
    }

    private static void assertOffersTheHybridFirst(TlsHellos.ClientHello hello) {
        assertEquals(TlsHellos.name(X25519_MLKEM768), TlsHellos.name(hello.groups().get(0)), "first group offered");
        assertFalse(hello.keyShares().isEmpty(), "no key share sent");
        assertEquals(new TlsHellos.KeyShare(X25519_MLKEM768, X25519_MLKEM768_CLIENT_SHARE), hello.keyShares().get(0));
    }

    /** The ClientHello that {@code connect} sends to a port on this machine, which answers nothing. */
    private static TlsHellos.ClientHello helloFrom(Consumer<Integer> connect) throws Exception {
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            listener.setSoTimeout(10_000);
            CompletableFuture<TlsHellos.ClientHello> hello = CompletableFuture.supplyAsync(() -> {
                try (Socket socket = listener.accept()) {
                    socket.setSoTimeout(10_000);
                    return TlsHellos.clientHello(socket.getInputStream());
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
            });
            connect.accept(listener.getLocalPort());
            return hello.get(15, TimeUnit.SECONDS);
        }
    }

    private static KeyStore selfSigned(Path folder, String keyAlgorithm) throws Exception {
        Path file = folder.resolve("server.p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        List<String> command = new ArrayList<>(List.of(keytool, "-genkeypair", "-alias", "server", "-keyalg", keyAlgorithm,
                "-dname", "CN=localhost", "-ext", "SAN=dns:localhost", "-validity", "2", "-storetype", "PKCS12",
                "-keystore", file.toString(), "-storepass", new String(PASSWORD)));
        command.addAll(keyAlgorithm.equals("EC") ? List.of("-groupname", "secp256r1") : List.of("-keysize", "2048"));
        Process keytoolRun = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(keytoolRun.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(keytoolRun.waitFor(60, TimeUnit.SECONDS) && keytoolRun.exitValue() == 0, output);
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(file)) {
            store.load(in, PASSWORD);
        }
        return store;
    }

    /** Two engines joined back to back, with what each has sent and the other has not yet read. */
    private static final class Link {
        private final ByteBuffer toServer = ByteBuffer.allocate(1 << 17);
        private final ByteBuffer toClient = ByteBuffer.allocate(1 << 17);
        private final ByteBuffer received = ByteBuffer.allocate(1 << 17);

        void handshake(SSLEngine client, SSLEngine server, ByteArrayOutputStream serverWire) throws SSLException {
            client.beginHandshake();
            server.beginHandshake();
            for (int round = 0; round < 20; round++) {
                if (handshaken(client) && handshaken(server)) {
                    return;
                }
                wrapAll(client, toServer);
                int sent = toClient.position();
                wrapAll(server, toClient);
                serverWire.write(toClient.array(), sent, toClient.position() - sent);
                unwrapAll(toServer, server);
                unwrapAll(toClient, client);
            }
            fail("The handshake did not finish: client " + client.getHandshakeStatus() + ", server " + server.getHandshakeStatus());
        }

        String send(SSLEngine from, SSLEngine to, String text) throws SSLException {
            ByteBuffer wire = from.getUseClientMode() ? toServer : toClient;
            from.wrap(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)), wire);
            received.clear();
            unwrapAll(wire, to);
            received.flip();
            return StandardCharsets.UTF_8.decode(received).toString();
        }

        private static boolean handshaken(SSLEngine engine) {
            return engine.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING;
        }

        private static void wrapAll(SSLEngine engine, ByteBuffer wire) throws SSLException {
            while (engine.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_WRAP) {
                engine.wrap(ByteBuffer.allocate(0), wire);
                runTasks(engine);
            }
        }

        private void unwrapAll(ByteBuffer wire, SSLEngine engine) throws SSLException {
            wire.flip();
            while (wire.hasRemaining()) {
                SSLEngineResult result = engine.unwrap(wire, received);
                runTasks(engine);
                if (result.getStatus() != SSLEngineResult.Status.OK || result.bytesConsumed() == 0) {
                    break;
                }
            }
            wire.compact();
        }

        private static void runTasks(SSLEngine engine) {
            for (Runnable task; (task = engine.getDelegatedTask()) != null; ) {
                task.run();
            }
        }
    }
}
