package com.seqwawa.seq.managers;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.network.auth.MinecraftAuthService;
import com.seqwawa.seq.network.auth.StoredAuthSession;
import com.seqwawa.seq.utils.PlayerNameCache;
import java.util.concurrent.CompletableFuture;

class PartyFinderPlayer {

    String uuid() {
        var player = SeqClient.mc.player;
        return resolveIdentityUuid(
                player == null ? null : player.getUUID().toString(),
                MinecraftAuthService.getInstance().getCurrentSession());
    }

    String name() {
        var player = SeqClient.mc.player;
        return player == null || player.getName() == null ? null : player.getName().getString();
    }

    Object connection() {
        var player = SeqClient.mc.player;
        return player == null ? null : player.connection;
    }

    CompletableFuture<String> nameOf(String uuid) {
        return PlayerNameCache.resolveAsync(uuid);
    }

    String knownName(String uuid) {
        return PlayerNameCache.resolve(uuid);
    }

    CompletableFuture<String> uuidOf(String username) {
        return PlayerNameCache.resolveUUID(username);
    }

    boolean wantsOpenPartyReminders() {
        return SeqClient.getAnnounceOpenPartiesSetting() != null
                && SeqClient.getAnnounceOpenPartiesIntervalMinutesSetting() != null
                && SeqClient.getAnnounceOpenPartiesSetting().getValue()
                && ConnectionManager.isConnected();
    }

    boolean inWynnParty(String username) {
        WynnPartySyncManager sync = SeqClient.getWynnPartySyncManager();
        return sync != null && sync.isObservedMember(username);
    }

    void sendCommand(String command) {
        var player = SeqClient.mc.player;
        if (player != null && player.connection != null) {
            player.connection.sendCommand(command);
        }
    }

    void notify(Notice notice) {
        NoticeLines.show(notice);
    }

    static String resolveIdentityUuid(String currentPlayerUuid, StoredAuthSession storedAuthSession) {
        if (storedAuthSession != null) {
            String authenticatedUuid = storedAuthSession.minecraftUuid();
            if (authenticatedUuid != null && !authenticatedUuid.isBlank()) {
                return authenticatedUuid;
            }
        }
        return currentPlayerUuid;
    }

    static String commandName(String name) {
        return isUsername(name) && !"Unknown".equalsIgnoreCase(name) ? name : null;
    }

    static boolean isUsername(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{3,16}");
    }

    static String displayName(String name) {
        return name == null || name.isBlank() || "Loading...".equalsIgnoreCase(name) || "Unknown".equalsIgnoreCase(name)
                ? "a player"
                : name;
    }
}
