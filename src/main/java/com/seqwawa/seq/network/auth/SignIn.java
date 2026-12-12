package com.seqwawa.seq.network.auth;

public final class SignIn {

    private final long id;
    private volatile StoredAuthSession token;

    SignIn(long id, StoredAuthSession token) {
        this.id = id;
        this.token = token;
    }

    public long id() {
        return id;
    }

    public StoredAuthSession token() {
        return token;
    }

    void setToken(StoredAuthSession token) {
        this.token = token;
    }
}
