package com.seqwawa.seq.network;

public final class TestApiClients {

    private TestApiClients() {}

    public static ApiClient at(String baseUrl) {
        return new ApiClient(baseUrl, () -> true);
    }
}
