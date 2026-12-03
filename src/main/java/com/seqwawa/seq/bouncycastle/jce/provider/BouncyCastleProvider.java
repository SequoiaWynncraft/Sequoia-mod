package com.seqwawa.seq.bouncycastle.jce.provider;

import java.security.Provider;

/**
 * Stands in for Bouncy Castle's JCA provider, which the mod leaves out (see "Bouncy Castle" in
 * build.gradle). Bouncy Castle's TLS asks whether a key factory came from that provider, to take a
 * shortcut; nothing in the mod creates one, so the answer is no, as it would be with the real class.
 * The real class would cost about 1 MB: ProGuard keeps the no-argument constructor of every class that
 * code names, and that constructor registers every algorithm Bouncy Castle has. ProGuard fails the
 * build if the code it keeps uses anything of the real class that this one lacks.
 */
public final class BouncyCastleProvider extends Provider {

    private BouncyCastleProvider() {
        super("BC", "0", "Bouncy Castle's JCA provider, left out of Sequoia");
    }
}
