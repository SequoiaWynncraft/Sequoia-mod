package com.seqwawa.seq.network.auth;

import java.util.Objects;
import java.util.UUID;

public final class UnlinkedAccountWarning {

    private static final UnlinkedAccountWarning INSTANCE = new UnlinkedAccountWarning();

    private Scope shown;
    private Scope dismissed;

    UnlinkedAccountWarning() {}

    public static UnlinkedAccountWarning getInstance() {
        return INSTANCE;
    }

    public static boolean isDismissible(AuthErrorCode code) {
        return code == AuthErrorCode.ACCOUNT_NOT_LINKED;
    }

    public synchronized boolean shouldShow(UUID profileId, String backend, boolean playerStarted) {
        Scope scope = new Scope(profileId, backend);
        shown = scope;
        return playerStarted || !scope.equals(dismissed);
    }

    public synchronized boolean dismiss(UUID profileId) {
        if (shown == null || !shown.profileId().equals(profileId)) {
            return false;
        }
        dismissed = shown;
        return true;
    }

    public synchronized void reset() {
        shown = null;
        dismissed = null;
    }

    private record Scope(UUID profileId, String backend) {
        private Scope {
            Objects.requireNonNull(profileId);
            Objects.requireNonNull(backend);
        }
    }
}
