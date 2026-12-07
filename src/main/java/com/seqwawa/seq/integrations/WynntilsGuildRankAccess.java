package com.seqwawa.seq.integrations;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.BuildConfig;

public final class WynntilsGuildRankAccess {
    private static final String WYNNTILS_MOD_ID = "wynntils";
    private static final String MODELS_CLASS = "com.wynntils.core.components.Models";
    private static final String GUILD_FIELD = "Guild";
    private static final String GET_GUILD_NAME_METHOD = "getGuildName";
    private static final String GET_GUILD_RANK_METHOD = "getGuildRank";
    private static final String LOCAL_RIG_GUILD = "Sequoia";

    private static Boolean available;
    private static Boolean guildNameAvailable;
    private static Object guildModel;
    private static Method getGuildNameMethod;
    private static Method getGuildRankMethod;

    private WynntilsGuildRankAccess() {}

    public static boolean isChiefOrOwner() {
        GuildRank rank = currentRank();
        return rank == GuildRank.CHIEF || rank == GuildRank.OWNER;
    }

    /** The local player's live Wynncraft guild rank, as exposed by Wynntils. */
    public static String currentRankLabel() {
        GuildRank rank = currentRank();
        return rank == GuildRank.UNKNOWN ? null : rank.label();
    }

    static String rankLabel(String wynntilsName) {
        GuildRank rank = GuildRank.fromWynntilsName(wynntilsName);
        return rank == GuildRank.UNKNOWN ? null : rank.label();
    }

    public static GuildMembership guildMembership(String expectedGuildName) {
        if (BuildConfig.LOCAL_BACKEND) {
            // In the chat bridge rig's singleplayer world (-Pbackend_environment=local, runClient only) the
            // player is in Sequoia, as Wynntils reports on Wynncraft. Compiled out of every other build.
            if (Minecraft.getInstance().hasSingleplayerServer()) {
                return GuildMembership.known(guildNamesEqual(LOCAL_RIG_GUILD, expectedGuildName), LOCAL_RIG_GUILD);
            }
        }
        if (!ensureGuildNameAvailable()) {
            return GuildMembership.unavailable();
        }
        String currentGuildName = currentGuildName().orElse(null);
        if (currentGuildName == null) {
            return GuildMembership.known(false, null);
        }
        return GuildMembership.known(guildNamesEqual(currentGuildName, expectedGuildName), currentGuildName);
    }

    private static Optional<String> currentGuildName() {
        try {
            Object guildName = getGuildNameMethod.invoke(guildModel);
            if (!(guildName instanceof String name) || name.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(name.trim());
        } catch (ReflectiveOperationException | RuntimeException e) {
            SeqClient.LOGGER.debug("[Wynntils] Could not read guild name", e);
            return Optional.empty();
        }
    }

    private static boolean ensureGuildNameAvailable() {
        if (!ensureAvailable()) {
            return false;
        }
        if (guildNameAvailable != null) {
            return guildNameAvailable;
        }

        try {
            getGuildNameMethod = guildModel.getClass().getMethod(GET_GUILD_NAME_METHOD);
            guildNameAvailable = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            SeqClient.LOGGER.debug("[Wynntils] Guild name integration is unavailable", e);
            guildNameAvailable = false;
            return false;
        }
    }

    private static GuildRank currentRank() {
        if (!ensureAvailable()) {
            return GuildRank.UNKNOWN;
        }

        try {
            Object rank = getGuildRankMethod.invoke(guildModel);
            if (rank == null) {
                return GuildRank.UNKNOWN;
            }

            return GuildRank.fromWynntilsName(String.valueOf(rank));
        } catch (ReflectiveOperationException | RuntimeException e) {
            SeqClient.LOGGER.debug("[Wynntils] Could not read guild rank", e);
            return GuildRank.UNKNOWN;
        }
    }

    private static boolean ensureAvailable() {
        if (available != null) {
            return available;
        }

        if (!FabricLoader.getInstance().isModLoaded(WYNNTILS_MOD_ID)) {
            available = false;
            return false;
        }

        try {
            Class<?> modelsClass = Class.forName(MODELS_CLASS);
            Field guildField = modelsClass.getField(GUILD_FIELD);
            guildModel = guildField.get(null);
            getGuildRankMethod = guildModel.getClass().getMethod(GET_GUILD_RANK_METHOD);
            available = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            SeqClient.LOGGER.warn("[Wynntils] Guild rank integration is unavailable", e);
            available = false;
            return false;
        }
    }

    static boolean guildNamesEqual(String actual, String expected) {
        if (actual == null || expected == null) {
            return false;
        }
        String normalizedActual = actual.trim().toLowerCase(Locale.ROOT);
        String normalizedExpected = expected.trim().toLowerCase(Locale.ROOT);
        return !normalizedActual.isEmpty() && normalizedActual.equals(normalizedExpected);
    }

    public record GuildMembership(boolean available, boolean inExpectedGuild, String currentGuildName) {
        private static GuildMembership unavailable() {
            return new GuildMembership(false, false, null);
        }

        private static GuildMembership known(boolean inExpectedGuild, String currentGuildName) {
            return new GuildMembership(true, inExpectedGuild, currentGuildName);
        }
    }

    private enum GuildRank {
        RECRUIT("Recruit"),
        RECRUITER("Recruiter"),
        CAPTAIN("Captain"),
        STRATEGIST("Strategist"),
        CHIEF("Chief"),
        OWNER("Owner"),
        UNKNOWN(null);

        private final String label;

        GuildRank(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }

        static GuildRank fromWynntilsName(String name) {
            if (name == null) {
                return UNKNOWN;
            }
            try {
                return valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return UNKNOWN;
            }
        }
    }
}
