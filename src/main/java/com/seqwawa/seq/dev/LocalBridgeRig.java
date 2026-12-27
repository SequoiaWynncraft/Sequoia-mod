package com.seqwawa.seq.dev;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.BuildConfig;
import com.seqwawa.seq.network.ConnectionManager;
import java.lang.reflect.Method;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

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
                                                        false))))))
                .then(ClientCommandManager.literal("guildjoin")
                        .then(ClientCommandManager.argument("account", StringArgumentType.word())
                                .executes(LocalBridgeRig::injectGuildJoin)))
                .then(ClientCommandManager.literal("invite")
                        .then(ClientCommandManager.argument("listing", LongArgumentType.longArg(1))
                                .executes(context -> injectInvite(LongArgumentType.getLong(context, "listing"))))));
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

    private static int injectGuildJoin(CommandContext<FabricClientCommandSource> context) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            context.getSource().sendError(Component.literal("Join a world first."));
            return 0;
        }
        connection.handleSystemChat(new ClientboundSystemChatPacket(
                WynncraftGuildChatLine.joined(StringArgumentType.getString(context, "account")), false));
        return 1;
    }

    private static int injectInvite(long listingId) {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        try {
            Method deliver = ConnectionManager.class.getDeclaredMethod(
                    "deliver", ConnectionManager.Inbound.class, Object.class);
            deliver.setAccessible(true);
            deliver.invoke(null, ConnectionManager.Inbound.PARTY_FINDER_INVITE, new ConnectionManager.PartyFinderInviteMessage(
                    listingId, player.getUUID().toString(), "rig-token", null, player.connection));
            return 1;
        } catch (ReflectiveOperationException exception) {
            SeqClient.LOGGER.error("[Bridge rig] Could not hand over an invite", exception);
            return 0;
        }
    }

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
