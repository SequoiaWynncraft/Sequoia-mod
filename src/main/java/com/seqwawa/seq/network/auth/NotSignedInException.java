package com.seqwawa.seq.network.auth;

public final class NotSignedInException extends IllegalStateException {

    public NotSignedInException() {
        super("There is no Sequoia session; connect to sign in.");
    }
}
