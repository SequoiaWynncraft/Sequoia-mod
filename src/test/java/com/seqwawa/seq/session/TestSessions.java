package com.seqwawa.seq.session;

import com.seqwawa.seq.network.auth.MinecraftAuthService;
import com.seqwawa.seq.network.auth.StoredAuthSession;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public final class TestSessions {

    private TestSessions() {}

    public static SessionManager signedIn(StoredAuthSession signedIn, Executor gameThread) {
        MinecraftAuthService auth = new MinecraftAuthService(signedIn) {
            @Override
            public CompletableFuture<String> ensureValidToken(boolean forceRefresh) {
                StoredAuthSession current = getCurrentSession();
                return CompletableFuture.completedFuture(current == null ? null : current.token());
            }
        };
        return new SessionManager(auth, gameThread, (name, step) -> {
            if (name.endsWith(" stopped")) {
                step.run();
            }
        }, null);
    }
}
