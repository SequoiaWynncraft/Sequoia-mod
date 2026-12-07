package com.seqwawa.seq.network;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Restricts Seq network traffic to the main Wynncraft network and blocks beta.
 */
public final class WynncraftServerPolicy {

    public static final String MAIN_SERVER_ONLY_MESSAGE =
            "Seq network features are only available on the main Wynncraft server.";

    private WynncraftServerPolicy() {}

    public static boolean isCurrentServerAllowed() {
        return currentScope() == Scope.MAIN;
    }

    public static Scope currentScope() {
        Minecraft minecraft = Minecraft.getInstance();
        if (BuildConfig.LOCAL_BACKEND) {
            // A local build (-Pbackend_environment=local, runClient only) plays the chat bridge rig's
            // singleplayer world as the main server. The constant compiles this out of every other build.
            if (minecraft.hasSingleplayerServer()) {
                return Scope.MAIN;
            }
        }
        return classifyCurrentServer(
                currentServerAddress(), minecraft.isLocalServer(), minecraft.hasSingleplayerServer(), minecraft.getConnection() != null);
    }

    public static String currentNormalizedHost() {
        return normalizeHost(currentServerAddress());
    }

    static Scope classifyAddress(String serverAddress) {
        String normalizedHost = normalizeHost(serverAddress);
        if (normalizedHost == null) {
            return Scope.UNKNOWN;
        }
        if (isHostOrSubdomain(normalizedHost, "beta.wynncraft.com")
                || isHostOrSubdomain(normalizedHost, "beta.wynncraft.net")) {
            return Scope.BLOCKED;
        }
        if (isHostOrSubdomain(normalizedHost, "wynncraft.com")
                || isHostOrSubdomain(normalizedHost, "wynncraft.net")) {
            return Scope.MAIN;
        }
        return Scope.BLOCKED;
    }

    private static boolean isHostOrSubdomain(String host, String domain) {
        return domain.equals(host) || host.endsWith("." + domain);
    }

    static Scope classifyCurrentServer(
            String serverAddress, boolean localServer, boolean singleplayerServer, boolean multiplayerConnectionPresent) {
        if (localServer || singleplayerServer) {
            return Scope.BLOCKED;
        }

        Scope addressScope = classifyAddress(serverAddress);
        if (addressScope != Scope.UNKNOWN) {
            return addressScope;
        }

        // Server transfers can briefly clear the current host before the next Wynncraft host is known.
        if (multiplayerConnectionPresent) {
            return Scope.UNKNOWN;
        }

        return Scope.BLOCKED;
    }

    static String normalizeHost(String serverAddress) {
        if (serverAddress == null) {
            return null;
        }

        String normalized = serverAddress.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return null;
        }

        int schemeSeparator = normalized.indexOf("://");
        if (schemeSeparator >= 0) {
            normalized = normalized.substring(schemeSeparator + 3);
        }

        int slashIndex = normalized.indexOf('/');
        if (slashIndex >= 0) {
            normalized = normalized.substring(0, slashIndex);
        }

        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        if (normalized.startsWith("[")) {
            return null;
        }

        int colonIndex = normalized.indexOf(':');
        if (colonIndex >= 0) {
            normalized = normalized.substring(0, colonIndex);
        }

        return normalized.isEmpty() ? null : normalized;
    }

    private static String currentServerAddress() {
        ServerData serverData = Minecraft.getInstance().getCurrentServer();
        return serverData != null ? serverData.ip : null;
    }

    public enum Scope {
        MAIN,
        UNKNOWN,
        BLOCKED
    }
}
