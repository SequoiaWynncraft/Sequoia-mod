package com.seqwawa.seq.network.tls;

import com.seqwawa.seq.bouncycastle.jsse.provider.BouncyCastleJsseProvider;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.Provider;
import java.security.SecureRandom;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * TLS for Sequoia's own servers (api, staging, leaf, assets and nmsr.seqwawa.com): every client that
 * reaches them starts from {@link #httpClient()}. It offers the hybrid post-quantum key exchange
 * X25519MLKEM768 first, with the first key share, so recorded traffic stays secret if X25519 falls.
 * Classical groups follow it for a server that lacks the hybrid.
 * <p>
 * Java 21's TLS offers only classical groups, so this runs Bouncy Castle's TLS ({@link
 * HybridTlsCrypto}). Certificates are checked as the JDK checks them by default: the JDK's own trust
 * manager, with the JDK's trust anchors, verifies the chain, and the HTTP client asks it to match the
 * host name. Nothing is installed in the JVM, no security provider and no system property, so other
 * mods and the hosts of other clients see the JDK's TLS unchanged.
 * <p>
 * The context follows the JDK's {@code jdk.tls.*} settings as the JDK's TLS does: the group order
 * comes from {@code jdk.tls.namedGroups} when set. Java 21's HTTP client drops a client's own group
 * order on the way to the TLS engine, so Bouncy Castle's default order, the hybrid first, is the
 * one this client sends.
 */
public final class SequoiaTls {

    private SequoiaTls() {}

    /** A client builder for Sequoia's hosts, on {@link #context()}; callers add their own options. */
    public static HttpClient.Builder httpClient() {
        return HttpClient.newBuilder().sslContext(context());
    }

    /** The one context every client of Sequoia's hosts shares, made the first time it is asked for. */
    static SSLContext context() {
        return Shared.CONTEXT;
    }

    /**
     * A context on {@link #provider()} that trusts {@code trust}; a test passes its own anchors, the
     * mod the JDK's default trust manager.
     */
    static SSLContext context(TrustManagerFactory trust) throws GeneralSecurityException {
        SSLContext context = SSLContext.getInstance("TLS", provider());
        // Bouncy Castle's own default random comes from its own provider, which is not here.
        context.init(null, trust.getTrustManagers(), new SecureRandom());
        return context;
    }

    /** Bouncy Castle's TLS on the JDK's crypto and its own ML-KEM, used as an instance, never installed. */
    static Provider provider() {
        return new BouncyCastleJsseProvider(false, new HybridTlsCrypto.Factory());
    }

    private static final class Shared {
        static final SSLContext CONTEXT = create();

        private static SSLContext create() {
            try {
                TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                trust.init((KeyStore) null);
                return context(trust);
            } catch (GeneralSecurityException exception) {
                throw new IllegalStateException("Could not set up TLS for Sequoia's servers", exception);
            }
        }
    }
}
