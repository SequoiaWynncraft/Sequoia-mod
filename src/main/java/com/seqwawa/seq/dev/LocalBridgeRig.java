package com.seqwawa.seq.dev;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.BuildConfig;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

/**
 * Development support for the chat bridge rig: a dev client built with
 * {@code -Pbackend_environment=local} signs in to the real backend running on this machine
 * ({@code ./gradlew bridgeRig} in sequoia-backend; {@code docs/local-bridge-rig.md} here).
 *
 * <p>Only such a build calls {@link #initialize()}, behind {@link BuildConfig#LOCAL_BACKEND}, a
 * constant that is false in every other build, so the call is compiled out of them; Gradle refuses
 * to package a local build, and leaves this package out of every JAR.
 *
 * <p>It adds {@code /seqrig guild <account> <message>},
 * {@code /seqrig guildnick <account> <nickname> <message>} and {@code /seqrig guildmore <account> <message>}
 * (a later line of the same run of guild chat, under Wynncraft's bar instead of its arrow), which hand
 * the client a guild chat line in Wynncraft's shape as a system chat packet, so the mod's real path (the packet hook, guild chat
 * parsing and the report to the backend) runs on it. With {@code -Pbridge_rig_script=FILE} it plays
 * a script of steps unattended ({@link RigScript}).
 */
public final class LocalBridgeRig {

    private LocalBridgeRig() {}

    public static void initialize() {
        SeqClient.LOGGER.warn(
                "[Bridge rig] Local build: signing in to {} (backend_environment=local, never released)",
                BuildConfig.API_URL);
        ClientCommandRegistrationCallback.EVENT.register(LocalBridgeRig::registerCommands);
        String script = System.getProperty("seq.bridgeRig.script");
        if (script != null && !script.isBlank()) {
            RigScript.start(Path.of(script));
        }
    }

    private static void registerCommands(
            CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext registryAccess) {
        dispatcher.register(ClientCommandManager.literal("seqrig")
                .then(ClientCommandManager.literal("guild")
                        .then(ClientCommandManager.argument("account", StringArgumentType.word())
                                .then(ClientCommandManager.argument("message", StringArgumentType.greedyString())
                                        .executes(context -> injectGuildChat(context, null, false)))))
                .then(ClientCommandManager.literal("guildmore")
                        .then(ClientCommandManager.argument("account", StringArgumentType.word())
                                .then(ClientCommandManager.argument("message", StringArgumentType.greedyString())
                                        .executes(context -> injectGuildChat(context, null, true)))))
                .then(ClientCommandManager.literal("guildnick")
                        .then(ClientCommandManager.argument("account", StringArgumentType.word())
                                .then(ClientCommandManager.argument("nickname", StringArgumentType.word())
                                        .then(ClientCommandManager.argument(
                                                        "message", StringArgumentType.greedyString())
                                                .executes(context -> injectGuildChat(
                                                        context,
                                                        StringArgumentType.getString(context, "nickname"),
                                                        false)))))));
    }

    private static int injectGuildChat(
            CommandContext<FabricClientCommandSource> context, String nickname, boolean continuesRun) {
        String account = StringArgumentType.getString(context, "account");
        String message = StringArgumentType.getString(context, "message");
        if (!receiveGuildChat(account, nickname, message, continuesRun)) {
            context.getSource().sendError(Component.literal("Join a world first."));
            return 0;
        }
        return 1;
    }

    /**
     * Hands the client a guild chat line as Wynncraft would send it: through the game's own system
     * chat packet handler, which shows it in chat and runs every packet hook the mod has on it.
     */
    static boolean receiveGuildChat(String account, String nickname, String message, boolean continuesRun) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return false;
        }
        SeqClient.LOGGER.info("[Bridge rig] Guild chat from {}: {}", account, message);
        connection.handleSystemChat(
                new ClientboundSystemChatPacket(
                        WynncraftGuildChatLine.of(account, nickname, message, continuesRun), false));
        return true;
    }
}
