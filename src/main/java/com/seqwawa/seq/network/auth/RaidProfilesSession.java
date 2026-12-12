package com.seqwawa.seq.network.auth;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.BuildConfig;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

public final class RaidProfilesSession {

    private static final Duration REFRESH_SKEW = Duration.ofSeconds(30);

    private static final Duration FAILURE_COOLDOWN = Duration.ofSeconds(20);

    private final String apiBaseUrl;

    private volatile StoredAuthSession session;
    private volatile CompletableFuture<String> inFlight;
    private volatile AuthException lastFailure;
    private volatile Instant lastFailureAt = Instant.EPOCH;
    private volatile boolean linkHintShown;
    private volatile boolean ended;

    RaidProfilesSession(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public static RaidProfilesSession create() {
        return new RaidProfilesSession(BuildConfig.RAID_PROFILES_API_URL);
    }

    public synchronized CompletableFuture<String> ensureToken(boolean force) {
        if (ended) {
            return CompletableFuture.failedFuture(new NotSignedInException());
        }
        Instant now = Instant.now();
        StoredAuthSession current = session;
        if (!force && current != null && !current.expiresWithin(REFRESH_SKEW, now)) {
            return CompletableFuture.completedFuture(current.token());
        }
        if (!force && lastFailure != null && now.isBefore(lastFailureAt.plus(FAILURE_COOLDOWN))) {
            return CompletableFuture.failedFuture(lastFailure);
        }
        if (inFlight != null && !inFlight.isDone()) {
            return inFlight;
        }
        if (force) {
            session = null;
        }

        CompletableFuture<String> attempt = MinecraftAuthService.getInstance()
                .authenticateAgainst(apiBaseUrl)
                .thenApply(signedIn -> {
                    synchronized (this) {
                        if (ended) {
                            throw new CompletionException(new AuthException(
                                    AuthErrorCode.NETWORK_FAILURE, "The Minecraft account changed while signing in.", true, null));
                        }
                        session = signedIn;
                        lastFailure = null;
                    }
                    SeqClient.LOGGER.info(
                            "[RaidProfiles] Signed in to {} as '{}' until {}",
                            ApiClient.resolveAuthBaseUrl(apiBaseUrl),
                            signedIn.minecraftUsername(),
                            signedIn.expiresAt());
                    return signedIn.token();
                })
                .whenComplete((token, throwable) -> {
                    if (throwable != null && !ended) {
                        onFailure(throwable);
                    }
                });
        inFlight = attempt;
        return attempt;
    }

    private void onFailure(Throwable throwable) {
        Throwable cause = throwable;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        AuthException failure = cause instanceof AuthException authException
                ? authException
                : new AuthException(AuthErrorCode.NETWORK_FAILURE, String.valueOf(cause.getMessage()), true, cause);
        lastFailure = failure;
        lastFailureAt = Instant.now();
        SeqClient.LOGGER.warn(
                "[RaidProfiles] Sign-in to {} failed code={} message={}",
                ApiClient.resolveAuthBaseUrl(apiBaseUrl),
                failure.getStableCode(),
                failure.getMessage());

        if (failure.getCode() == AuthErrorCode.ACCOUNT_NOT_LINKED && !linkHintShown) {
            linkHintShown = true;
            NoticeLines.show(linkNotice(
                    "Raid profiles use " + hostOf(apiBaseUrl)
                            + ", where your account is not linked yet. Click to link it there, then press Refresh.",
                    linkUrlFor(apiBaseUrl)));
        }
    }

    static Notice linkNotice(String text, String url) {
        try {
            URI uri = new URI(url);
            return NoticeTopic.CONNECTION.normal(Component.literal(text).withStyle(style -> style
                    .withClickEvent(new ClickEvent.OpenUrl(uri))
                    .withColor(ChatFormatting.AQUA)
                    .withUnderlined(true)));
        } catch (URISyntaxException exception) {
            return NoticeTopic.CONNECTION.normal(text + ": " + url);
        }
    }

    public AuthException lastFailure() {
        return lastFailure;
    }

    public synchronized void clear() {
        ended = true;
        session = null;
        inFlight = null;
        lastFailure = null;
        lastFailureAt = Instant.EPOCH;
    }

    public static String linkUrlFor(String apiBaseUrl) {
        String site = ApiClient.resolveAuthBaseUrl(apiBaseUrl);
        return site + "/auth/web/start?return_to=" + site + "/";
    }

    public static String hostOf(String apiBaseUrl) {
        String site = ApiClient.resolveAuthBaseUrl(apiBaseUrl);
        int scheme = site.indexOf("://");
        return scheme < 0 ? site : site.substring(scheme + 3);
    }
}
