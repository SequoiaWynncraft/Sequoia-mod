package com.seqwawa.seq.session;

import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.GuildPresenceManager;
import com.seqwawa.seq.managers.MinecraftWarTowerTracker;
import com.seqwawa.seq.managers.NicknameResolverCache;
import com.seqwawa.seq.managers.RaidPartySnapshotTracker;
import com.seqwawa.seq.managers.SequoiaGuildMembership;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.network.auth.MinecraftAuthService;
import com.seqwawa.seq.network.auth.StoredAuthSession;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

public final class SessionManager {

    private static volatile SessionManager instance;

    private final MinecraftAuthService auth;
    private final Executor gameThread;
    private final BiConsumer<String, Runnable> steps;
    private UUID lastSeenAccount;
    private volatile Session current;

    SessionManager(MinecraftAuthService auth, Executor gameThread, BiConsumer<String, Runnable> steps,
            String resumeLeafAfter) {
        this.auth = auth;
        this.gameThread = gameThread;
        this.steps = (name, step) -> {
            try {
                steps.accept(name, step);
            } catch (RuntimeException e) {
                SeqClient.LOGGER.warn("[Seq] Session step {} failed", name, e);
            }
        };
        this.current = newSession(resumeLeafAfter);
        auth.whenSignedIn(sessionId -> {
            Session session = current;
            if (session.id() == sessionId) {
                session.leafQuests().markStale();
            }
        });
    }

    public static SessionManager getInstance() {
        SessionManager manager = instance;
        if (manager == null) {
            synchronized (SessionManager.class) {
                if (instance == null) {
                    instance = new SessionManager(
                            MinecraftAuthService.getInstance(), ClientThread.executor(), (name, step) -> step.run(), null);
                }
                manager = instance;
            }
        }
        return manager;
    }

    private Session newSession(String resumeLeafAfter) {
        return new Session(auth.currentSignIn(), auth, gameThread, steps, resumeLeafAfter);
    }

    public Session current() {
        return current;
    }

    public boolean checkAccount(UUID account, String username) {
        if (account == null || account.equals(lastSeenAccount)) {
            return false;
        }
        if (lastSeenAccount == null) {
            lastSeenAccount = account;
            return false;
        }
        StoredAuthSession signedIn = auth.getCurrentSession();
        boolean keepSignIn = signInSpeaksFor(account, signedIn == null ? null : signedIn.minecraftUuid());
        SeqClient.LOGGER.info(
                "[Seq] Active Minecraft account changed {} -> {} username={} preserveOperatorSession={}",
                lastSeenAccount,
                account,
                username,
                keepSignIn);
        lastSeenAccount = account;
        end(new EndReason.AccountSwitch(keepSignIn));
        return true;
    }

    static boolean signInSpeaksFor(UUID account, String signedInAccount) {
        if (signedInAccount == null || signedInAccount.isBlank() || account == null) {
            return false;
        }
        try {
            return account.equals(UUID.fromString(signedInAccount));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public void end(EndReason reason) {
        switch (reason) {
            case EndReason.AccountSwitch accountSwitch -> {
                step("resetGuildStorage", () -> {
                    if (SeqClient.getGuildStorageTracker() != null) {
                        SeqClient.getGuildStorageTracker().reset();
                    }
                });
                step("resetConnectionForAccountChange", ConnectionManager::resetForAccountChange);
                if (accountSwitch.keepSignIn()) {
                    auth.carrySignInOver();
                } else {
                    auth.clearSession();
                }
                startNextSession(false);
                step("forgetPartyClassBroadcast", SeqClient::forgetPartyClassBroadcast);
                step("resetWynnPartySync", () -> {
                    if (SeqClient.getWynnPartySyncManager() != null) {
                        SeqClient.getWynnPartySyncManager().reset();
                    }
                });
                step("resetRaidPartySnapshot", RaidPartySnapshotTracker::reset);
                step("resetGuildPresence", () -> GuildPresenceManager.getInstance().reset());
                step("resetGuildMembership", () -> SequoiaGuildMembership.getInstance().reset());
                step("resetNicknames", NicknameResolverCache::reset);
                step("resetWarTracking", () -> {
                    if (SeqClient.getGuildWarTracker() != null) {
                        SeqClient.getGuildWarTracker().reset();
                    } else {
                        MinecraftWarTowerTracker.getInstance().reset();
                    }
                });
            }
            case EndReason.SignOut ignored -> signOut();
            case EndReason.ClearSession ignored -> {
                step("dropPendingWarEvents", ConnectionManager::dropPendingWarEvents);
                signOut();
                step("forgetDiscordName", () -> SeqClient.getConfigManager()
                        .clearDiscordUsername(SeqClient.currentMinecraftProfileId()));
                String cleared = "Backend session cleared. Run /seq connect to sign in again.";
                step("tellPlayer: " + cleared, () -> NoticeLines.show(NoticeTopic.CONNECTION.normal(cleared)));
            }
            case EndReason.TokenRejected rejected -> {
                if (auth.invalidateSession(rejected.token(), rejected.code(), rejected.message())) {
                    startNextSession(true);
                }
            }
        }
    }

    private void signOut() {
        auth.signOut();
        startNextSession(true);
    }

    private void startNextSession(boolean samePlayer) {
        Session ended = current;
        ended.end();
        current = newSession(samePlayer ? ended.leafCursor() : null);
    }

    private void step(String name, Runnable live) {
        steps.accept(name, live);
    }
}
