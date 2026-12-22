package com.seqwawa.seq.network;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BackendCloseClassifier {

    enum Kind {
        CLIENT_INITIATED,
        AUTH_REJECTED,
        VERSION_UNSUPPORTED,
        PARTY_FINDER_BANNED,
        HANDSHAKE_FORBIDDEN,
        TREASURY_AUTH_FAILED,
        OTHER;

        boolean isRefusal() {
            return this != CLIENT_INITIATED && this != OTHER;
        }
    }

    static final int POLICY_VIOLATION = 1008;

    static final int HANDSHAKE_FAILED = 1002;
    private static final Pattern REFUSED_HANDSHAKE = Pattern.compile("^invalid status code received: (\\d{3})\\b");

    private BackendCloseClassifier() {}

    static Kind classify(int code, String reason, boolean closedByClient) {
        if (closedByClient) {
            return Kind.CLIENT_INITIATED;
        }
        String normalized = reason == null ? "" : reason.trim().toLowerCase(Locale.ROOT);
        Matcher refused = REFUSED_HANDSHAKE.matcher(normalized);
        if (code == HANDSHAKE_FAILED && refused.find()) {
            return switch (refused.group(1)) {
                case "401" -> Kind.AUTH_REJECTED;
                case "403" -> Kind.HANDSHAKE_FORBIDDEN;
                case "426" -> Kind.VERSION_UNSUPPORTED;
                default -> Kind.OTHER;
            };
        }
        if (code != POLICY_VIOLATION) {
            return Kind.OTHER;
        }
        return switch (normalized) {
            case "mod_version_unsupported" -> Kind.VERSION_UNSUPPORTED;
            case "party_finder_banned" -> Kind.PARTY_FINDER_BANNED;
            case "treasury_auth_failed", "treasury_auth_timeout" -> Kind.TREASURY_AUTH_FAILED;
            default -> Kind.AUTH_REJECTED;
        };
    }
}
