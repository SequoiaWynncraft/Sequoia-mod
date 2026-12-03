package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.network.tls.RecordingTunnel;
import com.seqwawa.seq.network.tls.SequoiaTls;
import com.seqwawa.seq.network.tls.TlsHellos;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The mod's own clients against Sequoia's servers and Cloudflare's post-quantum test host, over the
 * internet: -Plive_tls runs it. Each connection goes through a {@link RecordingTunnel}, set as the
 * JDK's default proxy, which the mod's clients use; it reads the group each server chose. A server
 * that refuses the request after the handshake, as the backend does without a sign-in, is fine.
 */
@EnabledIfSystemProperty(named = "seq.liveTls", matches = "true", disabledReason = "connects over the internet: -Plive_tls")
class SequoiaTlsLiveTest {

    private static final String STAGING_API = "https://staging.seqwawa.com/api";
    private RecordingTunnel tunnel;

    @BeforeEach
    void tunnel() throws IOException {
        tunnel = new RecordingTunnel();
        // The JDK's default proxy selector reads these for every connection it is asked about.
        System.setProperty("https.proxyHost", "127.0.0.1");
        System.setProperty("https.proxyPort", Integer.toString(tunnel.port()));
    }

    @AfterEach
    void closeTunnel() throws IOException {
        System.clearProperty("https.proxyHost");
        System.clearProperty("https.proxyPort");
        tunnel.close();
    }

    @Test
    void cloudflareSeesTheHybrid() throws Exception {
        HttpResponse<String> trace = SequoiaTls.httpClient().build().send(
                HttpRequest.newBuilder(URI.create("https://pq.cloudflareresearch.com/cdn-cgi/trace")).build(),
                HttpResponse.BodyHandlers.ofString());
        String kex = trace.body().lines().filter(line -> line.startsWith("kex=")).findFirst().orElse("no kex line");

        report("pq.cloudflareresearch.com", trace.version() + " " + trace.statusCode() + ", trace says " + kex);
        assertEquals("kex=X25519MLKEM768", kex);
        assertAllHybrid(List.of("pq.cloudflareresearch.com"));
    }

    @Test
    void theRestClientsNegotiateTheHybrid() throws Exception {
        ApiClient production = new ApiClient(BuildConfig.API_URL, () -> true);
        report(BuildConfig.API_URL, outcome(production.getListings(null, null)));
        report(BuildConfig.LEAF_API_URL, outcome(production.getLeafAccount(refresh -> CompletableFuture.completedFuture("not-a-token"))));
        report(STAGING_API, outcome(new ApiClient(STAGING_API, () -> true).getListings(null, null)));
        // The badge and head images, on a client as the asset caches build theirs.
        HttpClient images = SequoiaTls.httpClient().connectTimeout(Duration.ofSeconds(10)).build();
        for (String image : List.of("https://assets.seqwawa.com/", "https://nmsr.seqwawa.com/face/Notch?w=64")) {
            HttpResponse<Void> response = images.send(HttpRequest.newBuilder(URI.create(image)).build(),
                    HttpResponse.BodyHandlers.discarding());
            report(image, response.version() + " " + response.statusCode());
        }

        assertAllHybrid(List.of("api.seqwawa.com", "leaf.seqwawa.com", "staging.seqwawa.com", "assets.seqwawa.com",
                "nmsr.seqwawa.com"));
    }

    @Test
    void theBackendSocketNegotiatesTheHybrid() throws Exception {
        for (String url : List.of(BuildConfig.WS_URL, "wss://staging.seqwawa.com/ws")) {
            CompletableFuture<String> settled = new CompletableFuture<>();
            JdkBackendSocket socket = new JdkBackendSocket(URI.create(url), new BackendSocket.Listener() {
                @Override
                public void onOpen() {
                    settled.complete("upgraded, open");
                }

                @Override
                public void onMessage(String message) {}

                @Override
                public void onClose(int code, String reason, boolean remote, boolean byClient) {
                    settled.complete("closed " + code + " " + reason);
                }

                @Override
                public void onError(Exception error) {}
            });
            socket.connect(Map.of());
            String outcome = settled.get(20, TimeUnit.SECONDS);
            report(url, outcome);
            socket.close(1000, "Done");
            // Open, or refused in HTTP once TLS was up; never a failure to connect.
            assertTrue(outcome.equals("upgraded, open") || outcome.startsWith("closed " + BackendCloseClassifier.HANDSHAKE_FAILED + " "),
                    outcome);
        }

        assertAllHybrid(List.of("api.seqwawa.com", "staging.seqwawa.com"));
    }

    /** Certificates the JDK's own client refuses, the mod's refuses too; a revoked one both accept, as the JDK checks no revocation by default. */
    @Test
    void certificatesAreCheckedAsTheJdkChecksThem() throws Exception {
        HttpClient jdk = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpClient mod = SequoiaTls.httpClient().connectTimeout(Duration.ofSeconds(10)).build();
        for (String host : List.of("wrong.host", "expired", "self-signed", "untrusted-root", "revoked")) {
            URI uri = URI.create("https://" + host + ".badssl.com/");
            String byJdk = verdict(jdk, uri);
            String byMod = verdict(mod, uri);
            report(uri.toString(), "JDK " + byJdk + "; mod " + byMod);
            assertEquals(byJdk.startsWith("refused"), byMod.startsWith("refused"), uri.toString());
            assertEquals(!host.equals("revoked"), byMod.startsWith("refused"), uri.toString());
        }
    }

    private static String verdict(HttpClient client, URI uri) throws Exception {
        try {
            return "answered " + client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (SSLException refused) {
            Throwable cause = refused;
            while (cause.getCause() != null) {
                cause = cause.getCause();
            }
            return "refused: " + cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
    }

    /** Every host in {@code hosts} was reached, and every server reached chose the hybrid without a retry. */
    private void assertAllHybrid(List<String> hosts) {
        List<RecordingTunnel.Handshake> handshakes = tunnel.handshakes();
        handshakes.forEach(handshake -> report(handshake.host(), "negotiated " + TlsHellos.name(handshake.hello().group())
                + (handshake.hello().retried() ? " after a HelloRetryRequest" : " on the first flight")));
        assertEquals(hosts.stream().sorted().toList(),
                handshakes.stream().map(RecordingTunnel.Handshake::host).distinct().sorted().toList());
        for (RecordingTunnel.Handshake handshake : handshakes) {
            assertEquals("X25519MLKEM768", TlsHellos.name(handshake.hello().group()), handshake.host());
            assertFalse(handshake.hello().retried(), handshake.host() + " asked for another key share");
        }
    }

    /** How a call ended: answered, or refused in HTTP, after a handshake. Anything else fails the test. */
    private static String outcome(CompletableFuture<?> call) throws Exception {
        try {
            call.get(20, TimeUnit.SECONDS);
            return "answered";
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause() instanceof CompletionException wrapped ? wrapped.getCause() : failure.getCause();
            if (cause instanceof ApiClient.ApiException refused) {
                return "HTTP " + refused.getStatusCode() + " after the handshake";
            }
            throw failure;
        }
    }

    private static void report(String what, String outcome) {
        System.out.println("[live TLS] " + what + ": " + outcome);
    }
}
