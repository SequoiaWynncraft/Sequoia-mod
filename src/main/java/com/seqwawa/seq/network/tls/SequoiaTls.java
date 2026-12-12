package com.seqwawa.seq.network.tls;

import com.seqwawa.seq.bouncycastle.jsse.provider.BouncyCastleJsseProvider;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.Provider;
import java.security.SecureRandom;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

public final class SequoiaTls {

    private SequoiaTls() {}

    public static HttpClient.Builder httpClient() {
        return HttpClient.newBuilder().sslContext(context());
    }

    static SSLContext context() {
        return Shared.CONTEXT;
    }

    static SSLContext context(TrustManagerFactory trust) throws GeneralSecurityException {
        SSLContext context = SSLContext.getInstance("TLS", provider());
        // Bouncy Castle's own default random comes from its own provider, which is not here.
        context.init(null, trust.getTrustManagers(), new SecureRandom());
        return context;
    }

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
