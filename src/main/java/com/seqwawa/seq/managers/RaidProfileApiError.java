package com.seqwawa.seq.managers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.BuildConfig;
import com.seqwawa.seq.network.auth.AuthErrorCode;
import com.seqwawa.seq.network.auth.AuthException;
import com.seqwawa.seq.network.auth.NotSignedInException;
import com.seqwawa.seq.network.auth.RaidProfilesSession;
import java.util.Locale;

public final class RaidProfileApiError {

    private RaidProfileApiError() {}

    public static String describe(Throwable throwable, String fallback) {
        AuthException signIn = findAuthException(throwable);
        if (signIn != null) {
            return describeSignIn(signIn);
        }

        ApiClient.ApiException api = findApiException(throwable);
        if (api == null) {
            for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
                if (cause instanceof NotSignedInException notSignedIn) {
                    return notSignedIn.getMessage();
                }
            }
            String cause = rootCauseMessage(throwable);
            return cause == null ? fallback : "Could not reach the backend: " + cause;
        }

        String body = api.getResponseBody();
        String backendMessage = extractField(body, "message");

        if (isMainServerOnly(body)) {
            return backendMessage == null ? "Sequoia only works on the main Wynncraft server." : backendMessage;
        }

        int status = api.getStatusCode();
        return switch (status) {
            case 400, 422 -> orElse(backendMessage, "The backend rejected that. Check your builds and region.");
            case 409 -> orElse(
                    backendMessage,
                    "identity_unknown".equals(extractField(body, "code"))
                            ? "The backend does not know your Minecraft account yet. Rejoin the game and try again."
                            : "The backend refused that request.");
            case 401 -> orElse(backendMessage, "Your session expired. Run /seq connect and try again.");
            case 403 -> orElse(backendMessage, "Your account is not recognised as a guild member.");
            case 404 -> orElse(
                    backendMessage,
                    "This backend has no raid profiles endpoint yet (404). It has not been deployed.");
            case 426 -> orElse(backendMessage, "Update Sequoia to a newer version.");
            default -> orElse(
                    backendMessage,
                    status >= 500
                            ? "The backend errored (" + status + ")."
                            : "The backend refused that request (" + status + ").");
        };
    }

    public static String describeForLog(Throwable throwable) {
        AuthException signIn = findAuthException(throwable);
        ApiClient.ApiException api = findApiException(throwable);
        if (signIn != null) {
            return "sign-in failed code=" + signIn.getStableCode()
                    + (api == null ? "" : " HTTP " + api.getStatusCode() + " body=" + truncate(api.getResponseBody()));
        }
        if (api == null) {
            Throwable cause = rootCause(throwable);
            return "no response ("
                    + (cause == null ? "unknown" : cause.getClass().getSimpleName())
                    + ": "
                    + rootCauseMessage(throwable)
                    + ")";
        }
        return "HTTP " + api.getStatusCode() + " body=" + truncate(api.getResponseBody());
    }

    public static String code(Throwable throwable) {
        ApiClient.ApiException api = findApiException(throwable);
        return api == null ? null : extractField(api.getResponseBody(), "code");
    }

    public static int status(Throwable throwable) {
        ApiClient.ApiException api = findApiException(throwable);
        return api == null ? 0 : api.getStatusCode();
    }

    static boolean isMainServerOnly(String responseBody) {
        return responseBody != null && responseBody.toLowerCase(Locale.ROOT).contains("main_server_only");
    }

    static String extractField(String responseBody, String field) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(responseBody);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject object = parsed.getAsJsonObject();
            if (!object.has(field) || !object.get(field).isJsonPrimitive()) {
                return null;
            }
            String value = object.get(field).getAsString();
            return value == null || value.isBlank() ? null : value;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String orElse(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    static String describeSignIn(AuthException failure) {
        String host = RaidProfilesSession.hostOf(BuildConfig.RAID_PROFILES_API_URL);
        if (failure.getCode() == AuthErrorCode.ACCOUNT_NOT_LINKED) {
            return "Your account is not linked on " + host + " yet. Use the link sent in chat, then press Refresh.";
        }
        String reason = failure.getMessage();
        return reason == null || reason.isBlank()
                ? "Could not sign in to " + host + "."
                : "Could not sign in to " + host + ": " + reason;
    }

    static AuthException findAuthException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof AuthException auth) {
                return auth;
            }
            current = current.getCause();
        }
        return null;
    }

    static ApiClient.ApiException findApiException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ApiClient.ApiException api) {
                return api;
            }
            current = current.getCause();
        }
        return null;
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private static String rootCauseMessage(Throwable throwable) {
        Throwable cause = rootCause(throwable);
        if (cause == null) {
            return null;
        }
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
    }

    private static String truncate(String body) {
        if (body == null || body.isBlank()) {
            return "<empty>";
        }
        String single = body.replaceAll("\\s+", " ").trim();
        return single.length() <= 200 ? single : single.substring(0, 200) + "...";
    }
}
