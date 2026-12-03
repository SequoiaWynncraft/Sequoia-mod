package com.seqwawa.seq.network.tls;

import com.seqwawa.seq.bouncycastle.crypto.AsymmetricCipherKeyPair;
import com.seqwawa.seq.bouncycastle.crypto.SecretWithEncapsulation;
import com.seqwawa.seq.bouncycastle.crypto.generators.MLKEMKeyPairGenerator;
import com.seqwawa.seq.bouncycastle.crypto.kems.MLKEMExtractor;
import com.seqwawa.seq.bouncycastle.crypto.kems.MLKEMGenerator;
import com.seqwawa.seq.bouncycastle.crypto.params.MLKEMKeyGenerationParameters;
import com.seqwawa.seq.bouncycastle.crypto.params.MLKEMParameters;
import com.seqwawa.seq.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;
import com.seqwawa.seq.bouncycastle.crypto.params.MLKEMPublicKeyParameters;
import com.seqwawa.seq.bouncycastle.jcajce.util.DefaultJcaJceHelper;
import com.seqwawa.seq.bouncycastle.jcajce.util.JcaJceHelper;
import com.seqwawa.seq.bouncycastle.tls.NamedGroup;
import com.seqwawa.seq.bouncycastle.tls.crypto.Tls13Verifier;
import com.seqwawa.seq.bouncycastle.tls.crypto.TlsAgreement;
import com.seqwawa.seq.bouncycastle.tls.crypto.TlsKemConfig;
import com.seqwawa.seq.bouncycastle.tls.crypto.TlsKemDomain;
import com.seqwawa.seq.bouncycastle.tls.crypto.TlsSecret;
import com.seqwawa.seq.bouncycastle.tls.crypto.TlsStreamSigner;
import com.seqwawa.seq.bouncycastle.tls.crypto.TlsStreamVerifier;
import com.seqwawa.seq.bouncycastle.tls.crypto.impl.jcajce.JcaTlsCrypto;
import com.seqwawa.seq.bouncycastle.tls.crypto.impl.jcajce.JcaTlsCryptoProvider;
import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.AlgorithmParameterSpec;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Bouncy Castle's TLS crypto with every classical primitive from the JDK's providers (SunEC, SunJCE,
 * SunRsaSign), as SunJSSE uses them, and ML-KEM from Bouncy Castle's own code. Bouncy Castle's TLS
 * asks JCA for ML-KEM, which only Bouncy Castle's provider has on Java 21; this answers it without
 * that provider, so the mod neither installs nor carries it.
 */
final class HybridTlsCrypto extends JcaTlsCrypto {

    /** Bouncy Castle names RSA-PSS by its digest, "SHA256WITHRSAANDMGF1"; the JDK has it only as "RSASSA-PSS". */
    private static final Pattern RSA_PSS = Pattern.compile("SHA(256|384|512)WITHRSAANDMGF1");
    private static final JcaJceHelper JDK = new JdkNames();

    private HybridTlsCrypto(SecureRandom keys, SecureRandom nonces) {
        super(JDK, keys, nonces);
    }

    /** What the TLS provider makes each context's crypto with. */
    static final class Factory extends JcaTlsCryptoProvider {
        @Override
        public JcaJceHelper getHelper() {
            return JDK;
        }

        @Override
        public JcaTlsCrypto create(SecureRandom keys, SecureRandom nonces) {
            return new HybridTlsCrypto(keys, nonces);
        }
    }

    @Override
    protected Boolean isSupportedNamedGroup(int namedGroup) {
        if (NamedGroup.refersToASpecificKem(namedGroup)) {
            return Boolean.TRUE;
        }
        return super.isSupportedNamedGroup(namedGroup);
    }

    @Override
    public TlsKemDomain createKemDomain(TlsKemConfig config) {
        MLKEMParameters parameters = switch (config.getNamedGroup()) {
            case NamedGroup.MLKEM512, NamedGroup.OQS_mlkem512 -> MLKEMParameters.ml_kem_512;
            case NamedGroup.MLKEM768, NamedGroup.OQS_mlkem768 -> MLKEMParameters.ml_kem_768;
            case NamedGroup.MLKEM1024, NamedGroup.OQS_mlkem1024 -> MLKEMParameters.ml_kem_1024;
            default -> throw new IllegalArgumentException("Not an ML-KEM group: " + config.getNamedGroup());
        };
        return () -> new MlKem(parameters, config.isServer());
    }

    // RSA-PSS signers and verifiers fetch their signature again from the provider of a first try, past JdkNames.

    @Override
    protected Tls13Verifier createTls13Verifier(String algorithm, AlgorithmParameterSpec parameter, PublicKey key)
            throws IOException {
        return super.createTls13Verifier(jdkName(algorithm), parameter, key);
    }

    @Override
    protected TlsStreamVerifier createStreamVerifier(String algorithm, AlgorithmParameterSpec parameter, byte[] signature,
            PublicKey key) throws IOException {
        return super.createStreamVerifier(jdkName(algorithm), parameter, signature, key);
    }

    @Override
    protected TlsStreamSigner createStreamSigner(String algorithm, AlgorithmParameterSpec parameter, PrivateKey key,
            boolean needsRandom) throws IOException {
        return super.createStreamSigner(jdkName(algorithm), parameter, key, needsRandom);
    }

    /**
     * The JDK's name for a signature Bouncy Castle names its own way. Bouncy Castle always sets the PSS
     * parameters, digest included, on an RSA-PSS signature before it signs or verifies.
     */
    static String jdkName(String algorithm) {
        return RSA_PSS.matcher(algorithm.toUpperCase(Locale.ROOT)).matches() ? "RSASSA-PSS" : algorithm;
    }

    /** The installed providers, which are the JDK's unless something else installed one. */
    private static final class JdkNames extends DefaultJcaJceHelper {
        @Override
        public Signature createSignature(String algorithm) throws NoSuchAlgorithmException {
            return super.createSignature(jdkName(algorithm));
        }
    }

    /** One ML-KEM exchange: the client sends a public key and decapsulates the server's ciphertext. */
    private final class MlKem implements TlsAgreement {
        private final MLKEMParameters parameters;
        private final boolean server;
        private MLKEMPrivateKeyParameters privateKey;
        private MLKEMPublicKeyParameters peerKey;
        private byte[] secret;

        MlKem(MLKEMParameters parameters, boolean server) {
            this.parameters = parameters;
            this.server = server;
        }

        @Override
        public byte[] generateEphemeral() {
            if (server) {
                SecretWithEncapsulation encapsulated = new MLKEMGenerator(getSecureRandom()).generateEncapsulated(peerKey);
                peerKey = null;
                secret = encapsulated.getSecret();
                return encapsulated.getEncapsulation();
            }
            MLKEMKeyPairGenerator generator = new MLKEMKeyPairGenerator();
            generator.init(new MLKEMKeyGenerationParameters(getSecureRandom(), parameters));
            AsymmetricCipherKeyPair pair = generator.generateKeyPair();
            privateKey = (MLKEMPrivateKeyParameters) pair.getPrivate();
            return ((MLKEMPublicKeyParameters) pair.getPublic()).getEncoded();
        }

        @Override
        public void receivePeerValue(byte[] peerValue) {
            if (server) {
                peerKey = new MLKEMPublicKeyParameters(parameters, peerValue);
            } else {
                secret = new MLKEMExtractor(privateKey).extractSecret(peerValue);
                privateKey = null;
            }
        }

        @Override
        public TlsSecret calculateSecret() {
            TlsSecret shared = createSecret(secret);
            Arrays.fill(secret, (byte) 0);
            secret = null;
            return shared;
        }
    }
}
