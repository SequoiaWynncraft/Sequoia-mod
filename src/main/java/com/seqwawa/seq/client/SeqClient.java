package com.seqwawa.seq.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.seqwawa.seq.LightRoomTnaRange.LightRoom;
import com.seqwawa.seq.chat.BridgeLines;
import com.seqwawa.seq.command.SeqCommand;
import com.seqwawa.seq.config.ConfigManager;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.halcyon.HalcyonRangeVisualiserClient;
import com.seqwawa.seq.images.DiscordEmotes;
import com.seqwawa.seq.images.ImagePreviewSettings;
import com.seqwawa.seq.images.ImagePreviews;
import com.seqwawa.seq.managers.AssetManager;
import com.seqwawa.seq.managers.BombShareManager;
import com.seqwawa.seq.managers.ChatManager;
import com.seqwawa.seq.managers.ChatRegexFilterManager;
import com.seqwawa.seq.managers.CombatState;
import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.managers.GearSharingProtectionManager;
import com.seqwawa.seq.managers.GlobalSoundListener;
import com.seqwawa.seq.managers.GuildEventsService;
import com.seqwawa.seq.managers.GuildRaidProgressService;
import com.seqwawa.seq.managers.GuildRewardAutomationManager;
import com.seqwawa.seq.managers.GuildStorageTracker;
import com.seqwawa.seq.managers.GuildWarTrackerHandle;
import com.seqwawa.seq.managers.GuildWarTrackers;
import com.seqwawa.seq.managers.IngredientGuideManager;
import com.seqwawa.seq.managers.LeaderboardBadgeService;
import com.seqwawa.seq.managers.MinecraftWarTowerTracker;
import com.seqwawa.seq.managers.NicknameResolverCache;
import com.seqwawa.seq.managers.PartyFinderManager;
import com.seqwawa.seq.managers.PartyHealthCache;
import com.seqwawa.seq.managers.PrincessMode;
import com.seqwawa.seq.managers.PrincessRaidStatsManager;
import com.seqwawa.seq.managers.PrivateMessageGuildTagDecorator;
import com.seqwawa.seq.managers.RaidPartySnapshotTracker;
import com.seqwawa.seq.managers.RaidTracker;
import com.seqwawa.seq.managers.RankProfileRoster;
import com.seqwawa.seq.managers.SeqBadgeNametagRendererHandle;
import com.seqwawa.seq.managers.SeqBadgeNametagRenderers;
import com.seqwawa.seq.managers.SequoiaGuildMembership;
import com.seqwawa.seq.managers.ThemeManager;
import com.seqwawa.seq.managers.TreasuryOutManager;
import com.seqwawa.seq.managers.WarPlannerManager;
import com.seqwawa.seq.managers.WarTerritoryBoundsReminder;
import com.seqwawa.seq.managers.WarTerritoryQueueManager;
import com.seqwawa.seq.managers.WorldEventManager;
import com.seqwawa.seq.managers.WynnPartySyncManager;
import com.seqwawa.seq.map.IngredientWaypointRenderer;
import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.network.LeafEventStream;
import com.seqwawa.seq.network.WynncraftServerPolicy;
import com.seqwawa.seq.network.auth.MinecraftAuthService;
import com.seqwawa.seq.radiance.RadianceCheckerClient;
import com.seqwawa.seq.raids.tna.TnaLineupHelper;
import com.seqwawa.seq.raids.tna.TnaSahurSoundDetector;
import com.seqwawa.seq.scroll.CraftedScrollRangeVisualiserClient;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.ui.EventCounterHudRenderer;
import com.seqwawa.seq.ui.PrincessRaidCelebration;
import com.seqwawa.seq.ui.SequoiaSidebarNavigation.Destination;
import com.seqwawa.seq.ui.SequoiaSidebarNavigation;
import com.seqwawa.seq.ui.WarTerritoryQueueHudRenderer;
import com.seqwawa.seq.ui.unlock.UnlockPreview;
import com.seqwawa.seq.update.UpdateManager;
import com.seqwawa.seq.utils.WynnClassCache;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

public class SeqClient implements ClientModInitializer {
    private static final long MAIN_SCOPE_RECOVERY_INTERVAL_MS = 60_000L;

    public static final Logger LOGGER = LogUtils.getLogger();

    public static final Minecraft mc = Minecraft.getInstance();

    public static ConfigManager configManager;

    public static PartyFinderManager getPartyFinderManager() {
        return SessionManager.getInstance().current().partyFinder();
    }

    public static WarPlannerManager getWarPlannerManager() {
        return SessionManager.getInstance().current().warPlanner();
    }

    public static WarTerritoryQueueManager getWarTerritoryQueueManager() {
        return SessionManager.getInstance().current().warQueue();
    }

    public static WarTerritoryBoundsReminder warTerritoryBoundsReminder;

    public static PrincessRaidStatsManager getPrincessRaidStatsManager() {
        return SessionManager.getInstance().current().princessStats();
    }

    public static MinecraftAuthService authService;
    public static ChatManager chatManager;
    public static ChatRegexFilterManager chatRegexFilterManager;
    public static BombShareManager bombShareManager;
    public static TreasuryOutManager treasuryOutManager;
    public static Setting.BooleanSetting autoConnectSetting;
    public static Setting.BooleanSetting showDiscordChatSetting;
    public static final Setting.BooleanSetting revealNicknamesSetting =
            new Setting.BooleanSetting("reveal_nicknames", "chat", false);
    public static Setting.BooleanSetting showPrivateMessageGuildTagsSetting;
    public static Setting.BooleanSetting announceAchievementsSetting;
    public static Setting.BooleanSetting autoDisableWynntilsGearsharingSetting;
    public static Setting.BooleanSetting showDiscordRanksSetting;
    public static Setting.BooleanSetting showDiscordRankPillsSetting;
    public static Setting.BooleanSetting showChatInsigniasSetting;
    public static Setting.BooleanSetting usePerUserColorsSetting;
    public static Setting.BooleanSetting colorDiscordBridgeSetting;
    public static Setting.ColorSetting discordChatTextColorSetting;
    public static Setting.ColorSetting inGameGuildChatTextColorSetting;
    public static Setting.BooleanSetting showRankPillGradientsSetting;
    public static Setting.BooleanSetting showUsernameGradientsSetting;
    public static Setting.BooleanSetting colorRankPillsSetting;
    public static Setting.BooleanSetting colorUsernamesSetting;
    public static Setting.BooleanSetting colorPartyChatSetting;
    public static Setting.BooleanSetting animateRankGradientsSetting;
    public static Setting.BooleanSetting animateUsernameGradientsSetting;
    public static Setting.BooleanSetting profileOnShiftClickSetting;
    public static Setting.BooleanSetting linkWorldNamesSetting;
    public static Setting.BooleanSetting worldLinkRunsSwitchSetting;
    public static Setting.BooleanSetting raidAutoAnnounceSetting;
    public static Setting.BooleanSetting trackGuildWarsSetting;
    public static Setting.BooleanSetting checkUpdatesSetting;
    public static Setting.BooleanSetting askBeforeUpdatesSetting;
    public static Setting.BooleanSetting betaUpdatesSetting;
    public static Setting.BooleanSetting trackGuildStorageSetting;
    public static Setting.IntSetting guildStorageEmeraldNotifyValueSetting;
    public static Setting.IntSetting guildStorageAspectNotifyValueSetting;
    public static Setting.BooleanSetting easterEggsSetting;
    public static Setting.BooleanSetting startupVideoSetting;
    public static Setting.IntSetting uiSizePercentSetting;
    public static Setting.ChoiceSetting themeSetting;
    public static Setting.BooleanSetting announceOpenPartiesSetting;
    public static Setting.IntSetting announceOpenPartiesIntervalMinutesSetting;
    public static Setting.BooleanSetting syncWynnPartySetting;
    public static Setting.BooleanSetting receiveBombShareRequestsSetting;
    public static Setting.BooleanSetting radianceCheckerSetting;
    public static Setting.ColorSetting radianceMarkerColorSetting;
    public static Setting.BooleanSetting halcyonRangeVisualiserSetting;
    public static Setting.ColorSetting halcyonRingColorSetting;
    public static Setting.BooleanSetting lightRoomVisualiserSetting;
    public static Setting.ColorSetting lightRoomRingColorSetting;
    public static Setting.ColorSetting craftedScrollRangeColorSetting;
    public static Setting.BooleanSetting tnaRoomThreeHelperSetting;
    public static Setting.BooleanSetting tnaBeamIndicatorSetting;
    public static Setting.IntSetting tnaBeamIndicatorSizeSetting;
    public static Setting.FloatSetting tnaBeamIndicatorXSetting;
    public static Setting.FloatSetting tnaBeamIndicatorYSetting;
    public static Setting.BooleanSetting showRaidBadgesSetting;
    public static Setting.BooleanSetting showInsigniaBadgesSetting;
    public static Setting.BooleanSetting showOwnLeaderboardBadgeSetting;
    public static Setting.BooleanSetting showNametagRanksSetting;
    public static Setting.BooleanSetting showPartyHealthBarsSetting;
    public static Setting.BooleanSetting notifyTrackedWorldEventsSetting;
    public static Setting.BooleanSetting collectWorldEventLootSetting;
    public static Setting.BooleanSetting warPlannerResourceColorsSetting;
    public static Setting.BooleanSetting warPlannerShowPlayersSetting;
    public static Setting.IntSetting warPlannerBackgroundOpacitySetting;
    public static Setting.IntSetting warQueueHudSizeSetting;
    public static Setting.FloatSetting warQueueHudXSetting;
    public static Setting.FloatSetting warQueueHudYSetting;
    public static Setting.FloatSetting leafPopupXSetting;
    public static Setting.FloatSetting leafPopupYSetting;
    public static Setting.IntSetting leafPopupSizeSetting;
    public static Setting.BooleanSetting warQueueHudEnabledSetting;
    public static Setting.BooleanSetting warQueueHudOnlyOwnedOrJoinedSetting;
    public static Setting.BooleanSetting warQueueAutoWaypointSetting;
    public static Setting.BooleanSetting warQueueMissMessagesSetting;
    public static Setting.BooleanSetting warQueueBoundsReminderSetting;
    public static Setting.BooleanSetting warQueueBoundsReminderTitleSetting;
    public static Setting.IntSetting warQueueBoundsReminderTitleCountdownSetting;
    public static Setting.IntSetting warQueueHudMaxRowsSetting;
    public static Setting.BooleanSetting warPlannerLockTerritoriesSetting;
    public static Setting.BooleanSetting eventPopupsSetting;
    public static Setting.BooleanSetting eventNoticesSetting;
    public static Setting.BooleanSetting eventCounterSetting;
    public static Setting.FloatSetting eventCounterXSetting;
    public static Setting.FloatSetting eventCounterYSetting;
    public static Setting.IntSetting eventCounterSizeSetting;
    public static Setting.StringSetting eventsSeenStartedSetting;
    public static Setting.StringSetting eventsSeenLastDaySetting;
    public static Setting.StringSetting eventsSeenEndedSetting;
    public static Setting.StringSetting eventsCelebratedSetting;
    public static WynnPartySyncManager wynnPartySyncManager;
    public static GuildWarTrackerHandle guildWarTracker;
    public static GuildStorageTracker guildStorageTracker;
    public static GuildRewardAutomationManager guildRewardAutomationManager;
    public static LeaderboardBadgeService leaderboardBadgeService;
    public static DiscordRankService discordRankService;
    public static SeqBadgeNametagRendererHandle seqBadgeNametagRenderer;
    public static WorldEventManager worldEventManager;
    public static IngredientGuideManager ingredientGuideManager;

    private boolean revealingNicknames;
    private static KeyMapping openScreenKey;
    private static KeyMapping openPartyFinderKey;
    private static KeyMapping openWarPlannerKey;
    private static KeyMapping openWorldMapKey;
    private static KeyMapping openIngredientGuideKey;
    private static KeyMapping shareBombsKey;
    private static WynnClassType lastBroadcastPartyClass;
    private static WynncraftServerPolicy.Scope lastServerScope = WynncraftServerPolicy.Scope.BLOCKED;
    private static String lastServerHost;
    private static long lastProductionRecoveryAttemptAtMs;

    @Override
    public void onInitializeClient() {
        ClientThread.install();
        TnaSahurSoundDetector.initialize();
        PartyFinderManager.listen();
        warTerritoryBoundsReminder = new WarTerritoryBoundsReminder();
        wynnPartySyncManager = new WynnPartySyncManager();
        guildWarTracker = GuildWarTrackers.create();
        guildStorageTracker = GuildStorageTracker.getInstance();
        guildRewardAutomationManager = new GuildRewardAutomationManager();
        chatManager = new ChatManager();
        BridgeLines.listen();
        bombShareManager = new BombShareManager();
        treasuryOutManager = new TreasuryOutManager();
        ConnectionManager.listen(ConnectionManager.Inbound.TREASURY_OUT_RECORDED, treasuryOutManager::handleRecorded);
        ConnectionManager.claim(ConnectionManager.Inbound.TREASURY_OUT_ERROR, treasuryOutManager::handleError);
        configManager = new ConfigManager();
        chatRegexFilterManager = new ChatRegexFilterManager();
        chatRegexFilterManager.settings().forEach(configManager::register);
        chatRegexFilterManager.registerIncomingHooks();
        configManager.load();
        configManager.migrateToken();
        ThemeManager.initialize();
        leaderboardBadgeService = LeaderboardBadgeService.getInstance();
        discordRankService = DiscordRankService.getInstance();
        seqBadgeNametagRenderer = SeqBadgeNametagRenderers.createIfAvailable();
        worldEventManager = WorldEventManager.getInstance();
        ingredientGuideManager = IngredientGuideManager.getInstance();
        authService = MinecraftAuthService.getInstance();
        SessionManager.getInstance();
        SeqCommand.register();
        ImagePreviews.initialize();
        DiscordEmotes.initialize();
        PrincessRaidCelebration.initialize();
        UnlockPreview.initializeIfRequested();
        if (com.seqwawa.seq.network.BuildConfig.LOCAL_BACKEND) {
            com.seqwawa.seq.dev.LocalBridgeRig.initialize();
        }
        com.seqwawa.seq.ui.CheapestQueueEffect.initialize();
        com.seqwawa.seq.managers.GuildWarStateObserver.initialize();
        RadianceCheckerClient.initialize();
        HalcyonRangeVisualiserClient.initialize();
        CraftedScrollRangeVisualiserClient.initialize();
        IngredientWaypointRenderer.initialize();
        TnaLineupHelper.initialize();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> NicknameResolverCache.reset());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            RaidTracker.onDisconnect();
            NicknameResolverCache.reset();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            LeafEventStream.getInstance().stop();
            GlobalSoundListener.shutdown();
            MinecraftUiRenderer.shutdown();
        });
        GearSharingProtectionManager gearSharingProtectionManager = new GearSharingProtectionManager();
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, world) -> {
            RadianceCheckerClient.reset();
            gearSharingProtectionManager.onWorldChange(
                    autoDisableWynntilsGearsharingSetting != null && autoDisableWynntilsGearsharingSetting.getValue());
            resetWarTrackingState();
            warTerritoryBoundsReminder.clear();
        });
        LightRoom.init();

        KeyMapping.Category category =
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sequoia-mod", "controls"));

        openScreenKey = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.sequoia-mod.open_settings", InputConstants.Type.KEYSYM, InputConstants.KEY_O, category));
        openPartyFinderKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.sequoia-mod.open_party_finder", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));
        openWarPlannerKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.sequoia-mod.open_war_planner", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));
        openWorldMapKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.sequoia-mod.open_world_map", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));
        openIngredientGuideKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.sequoia-mod.open_ingredient_guide",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                category));
        shareBombsKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.sequoia-mod.share_bombs", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            LeafEventStream.getInstance().tick(true);
            CombatState.tick();
            if (revealingNicknames != revealNicknamesSetting.getValue()) {
                revealingNicknames = revealNicknamesSetting.getValue();
                client.gui.getChat().rescaleChat();
            }
            PrivateMessageGuildTagDecorator.tick();
            ConnectionManager.tickGuildRankObservations();
            com.seqwawa.seq.managers.GuildAllianceSnapshotManager.getInstance()
                    .tick(client.player == null ? -1 : client.player.containerMenu.containerId);
            while (openScreenKey.consumeClick()) {
                if (client.screen == null) {
                    SequoiaSidebarNavigation.resume();
                }
            }
            while (openPartyFinderKey.consumeClick()) {
                if (client.screen == null) {
                    SequoiaSidebarNavigation.open(Destination.PARTY_FINDER);
                }
            }
            while (openWarPlannerKey.consumeClick()) {
                if (client.screen == null) {
                    SequoiaSidebarNavigation.open(Destination.WAR);
                }
            }
            while (openWorldMapKey.consumeClick()) {
                if (client.screen == null) {
                    SequoiaSidebarNavigation.open(Destination.MAP);
                }
            }
            while (openIngredientGuideKey.consumeClick()) {
                if (client.screen == null) {
                    SequoiaSidebarNavigation.open(Destination.INGREDIENTS);
                }
            }
            while (shareBombsKey.consumeClick()) {
                if (bombShareManager != null) {
                    bombShareManager.tryHotkeyShareLatestPendingPrompt();
                }
            }

            WynncraftServerPolicy.Scope serverScope = WynncraftServerPolicy.currentScope();
            String currentHost = WynncraftServerPolicy.currentNormalizedHost();
            WynncraftServerPolicy.Scope previousServerScope = lastServerScope;
            logServerScopeChange(serverScope, currentHost);
            if (previousServerScope == WynncraftServerPolicy.Scope.MAIN
                    && serverScope != WynncraftServerPolicy.Scope.MAIN) {
                SequoiaGuildMembership.getInstance().reset();
                NicknameResolverCache.reset();
            }
            boolean minecraftAccountChanged =
                    SessionManager.getInstance().checkAccount(currentMinecraftProfileId(), currentMinecraftUsername());
            com.seqwawa.seq.managers.WorldEventLootTracker.getInstance().tick(client);
            if (worldEventManager != null) {
                worldEventManager.tick(
                        client,
                        serverScope,
                        notifyTrackedWorldEventsSetting != null && notifyTrackedWorldEventsSetting.getValue());
            }
            if (serverScope == WynncraftServerPolicy.Scope.BLOCKED) {
                RadianceCheckerClient.reset();
                ConnectionManager.disconnectForBlockedServer();
                forgetPartyClassBroadcast();
                if (wynnPartySyncManager != null) {
                    wynnPartySyncManager.reset();
                }
                RaidPartySnapshotTracker.onServerUnavailable();
                resetWarTrackingState();
                if (guildStorageTracker != null) {
                    guildStorageTracker.reset();
                }
                if (currentHost == null) {
                    resetWarPlanningStateForWorldTransition();
                } else {
                    resetWarPlanningState();
                }
                GuildRaidProgressService.getInstance().tick(false);
                GuildEventsService.getInstance().tick(false);
                return;
            }
            if (serverScope == WynncraftServerPolicy.Scope.UNKNOWN) {
                RadianceCheckerClient.reset();
                RaidPartySnapshotTracker.onServerUnavailable();
                ConnectionManager.flushPendingOutbound();
                resetWarTrackingState();
                resetWarPlanningStateForWorldTransition();
                GuildRaidProgressService.getInstance().tick(false);
                GuildEventsService.getInstance().tick(false);
                return;
            }

            GuildRaidProgressService.getInstance().tick();
            GuildEventsService.getInstance().tick(true);
            if (minecraftAccountChanged) {
                return;
            }

            maybeRecoverProductionConnection(serverScope, previousServerScope, currentHost);

            getWarPlannerManager().tick();
            getWarTerritoryQueueManager().tick();
            if (warTerritoryBoundsReminder != null) {
                warTerritoryBoundsReminder.tick(client);
            }

            getPartyFinderManager().tickOpenPartyAnnouncements();
            if (wynnPartySyncManager != null) {
                wynnPartySyncManager.tick();
            }
            if (showPartyHealthBarsSetting == null || showPartyHealthBarsSetting.getValue()) {
                PartyHealthCache.tick();
            }
            RaidPartySnapshotTracker.tick();
            if (guildWarTracker != null) {
                guildWarTracker.tick();
            }
            if (guildStorageTracker != null) {
                guildStorageTracker.tick();
            }
            if (guildRewardAutomationManager != null) {
                guildRewardAutomationManager.tick();
            }
            RankProfileRoster.getInstance().tick();
            if (showDiscordRanksSetting != null && showDiscordRanksSetting.getValue()) {
                SequoiaGuildMembership.getInstance().tick();
            }
            if (seqBadgeNametagRenderer != null) {
                seqBadgeNametagRenderer.tick();
            }
            RadianceCheckerClient.tick(client);
            ConnectionManager.flushPendingOutbound();

            if (!getPartyFinderManager().isInParty()) {
                forgetPartyClassBroadcast();
                return;
            }
            if (!ConnectionManager.isConnected()) return;
            WynnClassType currentClass = WynnClassCache.resolveLocalClassType();
            if (currentClass != null && currentClass != lastBroadcastPartyClass) {
                ConnectionManager.getInstance().sendPartyClassUpdate(currentClass);
                lastBroadcastPartyClass = currentClass;
            }
        });
    }

    public static void forgetPartyClassBroadcast() {
        lastBroadcastPartyClass = null;
    }

    private static void resetWarTrackingState() {
        if (guildWarTracker != null) {
            guildWarTracker.reset();
        } else {
            MinecraftWarTowerTracker.getInstance().reset();
        }
    }

    private static void resetWarPlanningState() {
        ConnectionManager.warState().clear();
        getWarPlannerManager().reset();
        getWarTerritoryQueueManager().reset();
    }

    private static void resetWarPlanningStateForWorldTransition() {
        getWarTerritoryQueueManager().resetForWorldTransition();
        getWarPlannerManager().reset();
    }

    public static UUID currentMinecraftProfileId() {
        if (mc == null || mc.getUser() == null) {
            return null;
        }
        return mc.getUser().getProfileId();
    }

    private static String currentMinecraftUsername() {
        if (mc == null || mc.getUser() == null) {
            return null;
        }
        return mc.getUser().getName();
    }

    private static void logServerScopeChange(WynncraftServerPolicy.Scope serverScope, String currentHost) {
        if (serverScope == lastServerScope && Objects.equals(currentHost, lastServerHost)) {
            return;
        }
        LOGGER.info(
                "[Seq] Wynncraft scope changed {} -> {} host={} previousHost={}",
                lastServerScope,
                serverScope,
                currentHost,
                lastServerHost);
        lastServerScope = serverScope;
        lastServerHost = currentHost;
    }

    private static void maybeRecoverProductionConnection(
            WynncraftServerPolicy.Scope serverScope,
            WynncraftServerPolicy.Scope previousScope,
            String currentHost) {
        if (serverScope != WynncraftServerPolicy.Scope.MAIN || autoConnectSetting == null || !autoConnectSetting.getValue()) {
            return;
        }

        if (ConnectionManager.isConnected()) {
            lastProductionRecoveryAttemptAtMs = System.currentTimeMillis();
            return;
        }

        if (!ConnectionManager.canAutoConnectNow()) {
            return;
        }

        long now = System.currentTimeMillis();
        AutoConnectTrigger trigger = determineAutoConnectTrigger(
                true,
                serverScope,
                previousScope,
                true,
                now,
                lastProductionRecoveryAttemptAtMs,
                MAIN_SCOPE_RECOVERY_INTERVAL_MS);
        if (trigger == AutoConnectTrigger.NONE) {
            return;
        }

        lastProductionRecoveryAttemptAtMs = now;
        LOGGER.info(
                "[Seq] Triggering production reconnect reason={} host={} manualSuppressed={}",
                trigger.logName,
                currentHost,
                ConnectionManager.isAutoConnectSuppressedByManualDisconnect());
        ConnectionManager.getInstance().connect();
    }

    enum AutoConnectTrigger {
        NONE("none"),
        SCOPE_RECOVERY("scope_recovery"),
        PERIODIC_RECOVERY("periodic_recovery");

        private final String logName;

        AutoConnectTrigger(String logName) {
            this.logName = logName;
        }
    }

    static AutoConnectTrigger determineAutoConnectTrigger(
            boolean autoConnectEnabled,
            WynncraftServerPolicy.Scope currentScope,
            WynncraftServerPolicy.Scope previousScope,
            boolean canAutoConnectNow,
            long nowMs,
            long lastRecoveryAttemptAtMs,
            long recoveryIntervalMs) {
        if (!autoConnectEnabled || currentScope != WynncraftServerPolicy.Scope.MAIN || !canAutoConnectNow) {
            return AutoConnectTrigger.NONE;
        }
        if (previousScope != WynncraftServerPolicy.Scope.MAIN) {
            return AutoConnectTrigger.SCOPE_RECOVERY;
        }
        if (nowMs - lastRecoveryAttemptAtMs >= recoveryIntervalMs) {
            return AutoConnectTrigger.PERIODIC_RECOVERY;
        }
        return AutoConnectTrigger.NONE;
    }

    public static boolean isBombShareHotkeyDown() {
        return shareBombsKey != null && shareBombsKey.isDown();
    }

    public static void onMinecraftFinishedLoading() {
        GlobalSoundListener.initialize();
        MinecraftUiRenderer.initialize();
        AssetManager.load();

        autoConnectSetting = new Setting.BooleanSetting("auto_connect", "network", true);
        showDiscordChatSetting = new Setting.BooleanSetting("show_discord_bridge", "chat", true);
        ImagePreviewSettings.mediaSetting().setParentSetting(showDiscordChatSetting);
        DiscordEmotes.setting().setParentSetting(showDiscordChatSetting);
        showPrivateMessageGuildTagsSetting = new Setting.BooleanSetting("show_private_message_guild_tags", "chat", true);
        announceAchievementsSetting = new Setting.BooleanSetting("announce_badges_in_guild_chat", "chat", false);
        autoDisableWynntilsGearsharingSetting = GearSharingProtectionManager.createSetting();
        revealNicknamesSetting.setPresentation(
                "Reveal nicknames", "Show the account name after a Wynncraft nickname.", "Usernames");
        showPrivateMessageGuildTagsSetting.setPresentation(
                "Show guild tags in private messages",
                "Show the other player's guild tag before their name in /msg conversations.",
                "Private messages");
        announceAchievementsSetting.setPresentation(
                "Announce your new badges in guild chat",
                "Send a /g message as you when you earn a badge or raid tier. Discord's Campfire channel shows them either way.",
                "Achievements");
        showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", true);
        showDiscordRankPillsSetting = new Setting.BooleanSetting("show_discord_rank_pills", "chat", true);
        showChatInsigniasSetting = new Setting.BooleanSetting("show_chat_insignias", "chat", false);
        usePerUserColorsSetting = new Setting.BooleanSetting("use_per_user_colors", "chat", true);
        colorDiscordBridgeSetting = new Setting.BooleanSetting("color_discord_bridge", "chat", true);
        discordChatTextColorSetting = new Setting.ColorSetting("discord_chat_text_color", "chat", 0x55FFFF)
                .withValueOverride(PrincessMode::paletteColorOverride);
        inGameGuildChatTextColorSetting =
                new Setting.ColorSetting("in_game_guild_chat_text_color", "chat", 0x55FFFF)
                        .withValueOverride(PrincessMode::paletteColorOverride);
        colorRankPillsSetting = new Setting.BooleanSetting("color_rank_pills", "chat", true);
        colorUsernamesSetting = new Setting.BooleanSetting("color_usernames", "chat", true);
        colorPartyChatSetting = new Setting.BooleanSetting("color_party_chat", "chat", true);
        showRankPillGradientsSetting = new Setting.BooleanSetting("show_rank_pill_gradients", "chat", true);
        showUsernameGradientsSetting = new Setting.BooleanSetting("show_username_gradients", "chat", true);
        animateRankGradientsSetting = new Setting.BooleanSetting("animate_rank_gradients", "chat", false);
        animateUsernameGradientsSetting =
                new Setting.BooleanSetting("animate_username_gradients", "chat", false);
        profileOnShiftClickSetting = new Setting.BooleanSetting("profile_on_shift_click", "chat", false);
        linkWorldNamesSetting = new Setting.BooleanSetting("link_world_names", "chat", true);
        worldLinkRunsSwitchSetting = new Setting.BooleanSetting("world_link_runs_switch", "chat", true);

        showDiscordChatSetting.setPresentation(
                "Show Discord chat", "Display messages forwarded from the Sequoia Discord.", "Discord chat");
        colorDiscordBridgeSetting.setPresentation(
                "Style Discord messages like guild chat",
                "Use rank badges, Discord colors and the guild-chat message style.",
                "Discord chat");
        colorDiscordBridgeSetting.setParentSetting(showDiscordChatSetting);
        colorDiscordBridgeSetting.setEnabledCondition(showDiscordRanksSetting::getValue);
        discordChatTextColorSetting.setPresentation(
                "Discord message text color",
                "Choose the text color used for messages forwarded from Discord.",
                "Chat colors");
        discordChatTextColorSetting.setParentSetting(showDiscordChatSetting);
        inGameGuildChatTextColorSetting.setPresentation(
                "In-game guild message text color",
                "Choose the text color used for native Wynncraft guild messages.",
                "Chat colors");

        showDiscordRanksSetting.setPresentation(
                "Show Discord ranks and colors",
                "Show Sequoia Discord ranks in guild chat and member colors in supported chat channels.",
                "Discord ranks");
        showDiscordRankPillsSetting.setPresentation(
                "Show Discord rank on pills",
                "Use the Sequoia Discord rank instead of the Wynncraft guild rank on in-game chat pills.",
                "Rank pills");
        showDiscordRankPillsSetting.setParentSetting(showDiscordRanksSetting);
        showChatInsigniasSetting.setPresentation(
                "Show insignias", "Display a member's Sequoia insignia beside their chat name.", "Discord ranks");
        showChatInsigniasSetting.setParentSetting(showDiscordRanksSetting);
        usePerUserColorsSetting.setPresentation(
                "Use per-user colors",
                "Prefer each member's individual Discord palette over their progression rank's colors.",
                "Discord ranks");
        usePerUserColorsSetting.setParentSetting(showDiscordRanksSetting);
        colorRankPillsSetting.setPresentation(
                "Color rank pills",
                "Use each member's Discord role color on their rank pill.",
                "Rank pills");
        colorRankPillsSetting.setParentSetting(showDiscordRanksSetting);
        showRankPillGradientsSetting.setPresentation(
                "Use gradients",
                "Show the complete gradient or holographic role palette on rank pills.",
                "Rank pills");
        showRankPillGradientsSetting.setParentSetting(colorRankPillsSetting);
        animateRankGradientsSetting.setPresentation(
                "Animate gradients",
                "Move gradient colors across rank pills while chat is rendered.",
                "Rank pills");
        animateRankGradientsSetting.setParentSetting(showRankPillGradientsSetting);
        colorUsernamesSetting.setPresentation(
                "Color chat usernames",
                "Use each member's Discord role color on guild, party and Discord bridge names.",
                "Usernames");
        colorUsernamesSetting.setParentSetting(showDiscordRanksSetting);
        colorPartyChatSetting.setPresentation(
                "Color party chat",
                "Apply Sequoia member colors to player names in Wynncraft party chat.",
                "Usernames");
        colorPartyChatSetting.setParentSetting(colorUsernamesSetting);
        showUsernameGradientsSetting.setPresentation(
                "Use gradients",
                "Show the complete gradient or holographic role palette on usernames.",
                "Usernames");
        showUsernameGradientsSetting.setParentSetting(colorUsernamesSetting);
        animateUsernameGradientsSetting.setPresentation(
                "Animate gradients",
                "Move gradient colors across guild, party and Discord bridge names while chat is rendered.",
                "Usernames");
        animateUsernameGradientsSetting.setParentSetting(showUsernameGradientsSetting);

        profileOnShiftClickSetting.setPresentation(
                "Open Sequoia profile on shift-click",
                "Opens the Sequoia website player profile.",
                "Chat behavior");
        linkWorldNamesSetting.setPresentation(
                "Link world names in chat",
                "Turn a world named in chat, such as NA6, into a link that switches you to it.",
                "Chat behavior");
        worldLinkRunsSwitchSetting.setPresentation(
                "Switch on click",
                "Click a world name to switch straight away. When off, the /switch command is typed"
                        + " into your chat box so you can send it yourself.",
                "Chat behavior");
        worldLinkRunsSwitchSetting.setParentSetting(linkWorldNamesSetting);
        raidAutoAnnounceSetting = new Setting.BooleanSetting("auto_announce", "raids", true);
        radianceCheckerSetting = new Setting.BooleanSetting("enable_radiance_visualiser", "raids", true);
        radianceMarkerColorSetting = new Setting.ColorSetting("radiance_marker_color", "raids", 0xFF0000)
                .withValueOverride(PrincessMode::paletteColorOverride);
        radianceMarkerColorSetting.setParentSetting(radianceCheckerSetting);
        halcyonRangeVisualiserSetting = new Setting.BooleanSetting("enable_halcyon_range_visualiser", "raids", true);
        halcyonRingColorSetting = new Setting.ColorSetting("halcyon_ring_color", "raids", 0x00FFFF)
                .withValueOverride(PrincessMode::paletteColorOverride);
        halcyonRingColorSetting.setParentSetting(halcyonRangeVisualiserSetting);
        lightRoomVisualiserSetting = new Setting.BooleanSetting("enable_light_room_visualiser", "raids", true);
        lightRoomRingColorSetting = new Setting.ColorSetting("light_room_ring_color", "raids", 0x00FFFF)
                .withValueOverride(PrincessMode::paletteColorOverride);
        lightRoomRingColorSetting.setParentSetting(lightRoomVisualiserSetting);
        craftedScrollRangeColorSetting =
                new Setting.ColorSetting("crafted_scroll_range_color", "raids", 0x00FFFF)
                        .withValueOverride(PrincessMode::paletteColorOverride);
        craftedScrollRangeColorSetting.setPresentation(
                "Crafted scroll range color", null, "Raid helpers");
        tnaRoomThreeHelperSetting = new Setting.BooleanSetting("enable_tna_room_3_helper", "raids", true);
        tnaRoomThreeHelperSetting.setPresentation(
                "VM lineup", null, "Raid helpers");
        tnaBeamIndicatorSetting = new Setting.BooleanSetting("enable_tna_beam_indicator", "raids", true);
        tnaBeamIndicatorSetting.setPresentation(
                "TNA beam indicator",
                "Show the predicted beam countdown during Challenges: 3/4.",
                "Raid helpers");
        tnaBeamIndicatorSizeSetting =
                new Setting.IntSetting("tna_beam_indicator_size_percent", "raids", 100, 25, 400, 5);
        tnaBeamIndicatorSizeSetting.setPresentation(
                "TNA beam indicator size", "Scale the beam countdown.", "Raid helpers");
        tnaBeamIndicatorSizeSetting.setParentSetting(tnaBeamIndicatorSetting);
        tnaBeamIndicatorXSetting =
                new Setting.FloatSetting("tna_beam_indicator_x", "raids", 0.5f, 0f, 1f, 0.001f);
        tnaBeamIndicatorYSetting =
                new Setting.FloatSetting("tna_beam_indicator_y", "raids", 0.58f, 0f, 1f, 0.001f);
        tnaBeamIndicatorXSetting.setVisibilityCondition(() -> false);
        tnaBeamIndicatorYSetting.setVisibilityCondition(() -> false);
        trackGuildWarsSetting = new Setting.BooleanSetting("track_guild_wars", "guild_wars", true);
        checkUpdatesSetting = new Setting.BooleanSetting("check_updates", "updates", true);
        checkUpdatesSetting.setPresentation("Check for updates on startup",
                "Small fixes install when you close the game. Bigger updates ask first.", null);
        askBeforeUpdatesSetting = new Setting.BooleanSetting("ask_before_every_update", "updates", false,
                on -> UpdateManager.getInstance().settingsChanged(false));
        askBeforeUpdatesSetting.setPresentation("Ask before every update",
                "Show the update prompt for small fixes and betas too.", null);
        askBeforeUpdatesSetting.setParentSetting(checkUpdatesSetting);
        betaUpdatesSetting = new Setting.BooleanSetting("beta_updates", "updates", false,
                on -> UpdateManager.getInstance().settingsChanged(on));
        betaUpdatesSetting.setPresentation("Get beta versions",
                "New things first, on any day of the week. They can have bugs.", null);
        trackGuildStorageSetting = new Setting.BooleanSetting("track_guild_storage", "guild_storage", true);
        guildStorageEmeraldNotifyValueSetting =
                new Setting.IntSetting("guild_storage_emerald_threshold_percent", "guild_storage", 100, 0, 100);
        guildStorageAspectNotifyValueSetting =
                new Setting.IntSetting("guild_storage_aspect_threshold_percent", "guild_storage", 100, 0, 100);
        guildStorageEmeraldNotifyValueSetting.setParentSetting(trackGuildStorageSetting);
        guildStorageAspectNotifyValueSetting.setParentSetting(trackGuildStorageSetting);
        easterEggsSetting = new Setting.BooleanSetting("enable_easter_eggs", "ui", true);
        startupVideoSetting = new Setting.BooleanSetting("startup_video", "ui", false);
        uiSizePercentSetting = new Setting.IntSetting("ui_size_percent", "ui", 100, 75, 150, 5)
                .allowOutOfRangeManualInput();
        themeSetting = new Setting.ChoiceSetting(
                "theme",
                "ui",
                ThemeManager.currentTheme().name(),
                ThemeManager.loadedThemeNames(),
                ThemeManager::setCurrentTheme);
        announceOpenPartiesSetting = new Setting.BooleanSetting("announce_open_parties", "party_finder", true);
        announceOpenPartiesIntervalMinutesSetting =
                new Setting.IntSetting("announce_open_parties_interval_minutes", "party_finder", 5, 1, 60);
        announceOpenPartiesIntervalMinutesSetting.setParentSetting(announceOpenPartiesSetting);
        syncWynnPartySetting = new Setting.BooleanSetting("sync_with_wynn_party", "party_finder", true);
        receiveBombShareRequestsSetting = new Setting.BooleanSetting("receive_bomb_share_requests", "network", true);
        showRaidBadgesSetting =
                new Setting.BooleanSetting("show_raid_badges", "leaderboard_badges", true);
        showInsigniaBadgesSetting =
                new Setting.BooleanSetting("show_insignia_badges", "leaderboard_badges", true);
        showOwnLeaderboardBadgeSetting =
                new Setting.BooleanSetting("show_own_leaderboard_badge", "leaderboard_badges", true);
        showNametagRanksSetting = new Setting.BooleanSetting("show_nametag_ranks", "nametags", false);
        showNametagRanksSetting.setPresentation(
                "Show Sequoia ranks on nametags",
                "Show a member's Sequoia rank and colors above their head.",
                null);
        showPartyHealthBarsSetting = new Setting.BooleanSetting("show_party_healthbars", "raids", true);
        notifyTrackedWorldEventsSetting =
                new Setting.BooleanSetting("notify_tracked_world_events", "world_events", false);
        collectWorldEventLootSetting =
                new Setting.BooleanSetting("collect_world_event_loot", "world_events", true);
        collectWorldEventLootSetting.setPresentation(
                "Collect world event rewards",
                "Share event reward chest contents with Sequoia to measure observed drop rates.",
                null);
        warPlannerResourceColorsSetting =
                new Setting.BooleanSetting("resource_colors", "war_planner", false);
        warPlannerShowPlayersSetting =
                new Setting.BooleanSetting("show_players", "war_planner", true);
        warPlannerBackgroundOpacitySetting =
                new Setting.IntSetting("background_opacity_percent", "war_planner", 100, 0, 100, 5);
        warQueueHudSizeSetting =
                new Setting.IntSetting("queue_hud_size_percent", "war_planner", 100, 50, 200, 5);
        warQueueHudXSetting = new Setting.FloatSetting("queue_hud_x", "war_planner", 1f, 0f, 1f, 0.001f);
        warQueueHudYSetting = new Setting.FloatSetting("queue_hud_y", "war_planner", 0f, 0f, 1f, 0.001f);
        warQueueHudXSetting.setVisibilityCondition(() -> false);
        warQueueHudYSetting.setVisibilityCondition(() -> false);
        leafPopupXSetting = new Setting.FloatSetting("leaf_popup_x", "ui", 1f, 0f, 1f, 0.001f);
        leafPopupYSetting = new Setting.FloatSetting("leaf_popup_y", "ui", 0f, 0f, 1f, 0.001f);
        leafPopupSizeSetting = new Setting.IntSetting("leaf_popup_size_percent", "ui", 100, 50, 200, 5);
        leafPopupSizeSetting.setVisibilityCondition(() -> false);
        leafPopupXSetting.setVisibilityCondition(() -> false);
        leafPopupYSetting.setVisibilityCondition(() -> false);
        warQueueHudEnabledSetting = WarTerritoryQueueHudRenderer.createEnabledSetting();
        warQueueHudOnlyOwnedOrJoinedSetting =
                new Setting.BooleanSetting("queue_hud_only_owned_or_joined", "war_planner", false);
        warQueueAutoWaypointSetting =
                new Setting.BooleanSetting("queue_auto_waypoint", "war_planner", true);
        warQueueMissMessagesSetting =
                new Setting.BooleanSetting("queue_miss_messages", "war_planner", false);
        warQueueBoundsReminderSetting =
                new Setting.BooleanSetting("queue_bounds_reminders", "war_planner", false);
        warQueueBoundsReminderTitleSetting =
                new Setting.BooleanSetting("queue_bounds_reminder_title", "war_planner", true);
        warQueueBoundsReminderTitleCountdownSetting =
                new Setting.IntSetting("queue_bounds_reminder_title_countdown_seconds", "war_planner", 15, 5, 60);
        warQueueHudMaxRowsSetting =
                new Setting.IntSetting("queue_hud_max_rows", "war_planner", 6, 1, 20);
        warPlannerLockTerritoriesSetting =
                new Setting.BooleanSetting("lock_territories", "war_planner", false);
        List.of(
                        warPlannerResourceColorsSetting,
                        warPlannerShowPlayersSetting,
                        warPlannerBackgroundOpacitySetting,
                        warQueueHudEnabledSetting,
                        warQueueHudSizeSetting,
                        warQueueHudOnlyOwnedOrJoinedSetting,
                        warQueueAutoWaypointSetting,
                        warQueueMissMessagesSetting,
                        warQueueBoundsReminderSetting,
                        warQueueBoundsReminderTitleSetting,
                        warQueueBoundsReminderTitleCountdownSetting,
                        warQueueHudMaxRowsSetting,
                        warPlannerLockTerritoriesSetting)
                .forEach(setting -> setting.setPresentationCategory("guild_wars"));
        warPlannerResourceColorsSetting.setPresentation(
                "Color by resource type",
                "Fill map territories using their resource production colors.",
                "War planner display");
        warPlannerShowPlayersSetting.setPresentation(
                "Show telemetry players",
                "Show opted-in player heads on the war map.",
                "War planner display");
        warPlannerBackgroundOpacitySetting.setPresentation(
                "Panel opacity %",
                "Adjust planner panel backgrounds without fading the map or controls.",
                "War planner display");
        warQueueHudSizeSetting.setPresentation(
                "Queue HUD size %",
                "Scale the territory queue timers on the game HUD.",
                "War queue HUD");
        warQueueHudOnlyOwnedOrJoinedSetting.setPresentation(
                "Only show my queues",
                "Only show territories you queued or joined on the war map and top-right queue HUD.",
                "War queue HUD");
        warQueueMissMessagesSetting.setPresentation(
                "Queue miss messages",
                "Show a blame message when nobody enters a queued territory war.",
                "War queue messages");
        warQueueAutoWaypointSetting.setPresentation(
                "Auto-waypoint my next war",
                "Show a waypoint at the territory of your soonest war queue. Only includes wars you personally queued.",
                "War queue HUD");
        warQueueBoundsReminderSetting.setPresentation(
                "Queued war in-bounds alerts",
                "Show chat reminders when you move in and out of bounds of an impending war.",
                "War queue messages");
        warQueueBoundsReminderTitleSetting.setPresentation(
                "Show war countdown title",
                "Show a warning title when in bounds of an impending war.",
                "War queue messages");
        warQueueBoundsReminderTitleCountdownSetting.setPresentation(
                "Title countdown (seconds)",
                "Show the war countdown title during the configured final seconds before a war starts.",
                "War queue messages");
        warQueueHudMaxRowsSetting.setPresentation(
                "Maximum queue rows",
                "Set how many territory queues can appear in the top-right HUD.",
                "War queue HUD");
        warPlannerLockTerritoriesSetting.setPresentation(
                "Lock territories",
                "Manager-only view that hides territories not assigned to a zone.",
                "War planner display");
        warPlannerLockTerritoriesSetting.setVisibilityCondition(
                () -> getWarPlannerManager().canManage());
        eventPopupsSetting = new Setting.BooleanSetting("popups", "events", true);
        eventPopupsSetting.setPresentation(
                "Show event progress after raids",
                "After a raid that counts for a live event, show the guild's progress and your own, and a ceremony"
                        + " when a milestone is reached.",
                null);
        eventNoticesSetting = new Setting.BooleanSetting("chat_notices", "events", true);
        eventNoticesSetting.setPresentation(
                "Announce events in chat",
                "Say in chat when an event starts, enters its last 24 hours, reaches a guild goal milestone or ends.",
                null);
        eventCounterSetting = EventCounterHudRenderer.createEnabledSetting();
        eventCounterXSetting = new Setting.FloatSetting("counter_x", "events", 1f, 0f, 1f, 0.001f);
        eventCounterYSetting = new Setting.FloatSetting("counter_y", "events", EventCounterHudRenderer.START_Y, 0f, 1f, 0.001f);
        eventCounterSizeSetting = new Setting.IntSetting("counter_size_percent", "events", 100, 50, 200, 5);
        List.of(eventCounterXSetting, eventCounterYSetting, eventCounterSizeSetting)
                .forEach(setting -> setting.setVisibilityCondition(() -> false));
        eventsSeenStartedSetting = new Setting.StringSetting("seen_started", "events", "");
        eventsSeenLastDaySetting = new Setting.StringSetting("seen_last_day", "events", "");
        eventsSeenEndedSetting = new Setting.StringSetting("seen_ended", "events", "");
        eventsCelebratedSetting = new Setting.StringSetting("celebrated", "events", "");
        List.of(eventsSeenStartedSetting, eventsSeenLastDaySetting, eventsSeenEndedSetting, eventsCelebratedSetting)
                .forEach(setting -> setting.setVisibilityCondition(() -> false));
        configManager.register(
                eventPopupsSetting, eventNoticesSetting, eventCounterSetting, eventCounterXSetting, eventCounterYSetting,
                eventCounterSizeSetting, eventsSeenStartedSetting, eventsSeenLastDaySetting,
                eventsSeenEndedSetting, eventsCelebratedSetting);
        configManager.register(
                com.seqwawa.seq.map.WorldMapSettings.getInstance().gatheringNodeSourceSetting(),
                autoConnectSetting, showDiscordChatSetting, ImagePreviewSettings.mediaSetting(),
                ImagePreviewSettings.setting(), ImagePreviewSettings.borderSetting(), DiscordEmotes.setting(),
                showPrivateMessageGuildTagsSetting,
                announceAchievementsSetting, autoDisableWynntilsGearsharingSetting, colorDiscordBridgeSetting,
                discordChatTextColorSetting, inGameGuildChatTextColorSetting, showDiscordRanksSetting,
                showDiscordRankPillsSetting, showChatInsigniasSetting, usePerUserColorsSetting,
                colorRankPillsSetting, revealNicknamesSetting);
        configManager.registerWithLegacyKeys(showRankPillGradientsSetting, "chat.show_rank_gradients");
        configManager.register(
                animateRankGradientsSetting, colorUsernamesSetting, colorPartyChatSetting);
        configManager.registerWithLegacyKeys(showUsernameGradientsSetting, "chat.show_rank_gradients");
        configManager.register(
                animateUsernameGradientsSetting, profileOnShiftClickSetting, linkWorldNamesSetting,
                worldLinkRunsSwitchSetting, raidAutoAnnounceSetting, trackGuildWarsSetting, checkUpdatesSetting,
                askBeforeUpdatesSetting, betaUpdatesSetting,
                trackGuildStorageSetting, guildStorageEmeraldNotifyValueSetting,
                guildStorageAspectNotifyValueSetting, easterEggsSetting,
                com.seqwawa.seq.ui.CheapestQueueEffect.setting(), startupVideoSetting,
                com.seqwawa.seq.ui.UiMotion.setting(), uiSizePercentSetting,
                themeSetting, announceOpenPartiesSetting, announceOpenPartiesIntervalMinutesSetting,
                syncWynnPartySetting, receiveBombShareRequestsSetting, radianceCheckerSetting,
                radianceMarkerColorSetting, halcyonRangeVisualiserSetting, halcyonRingColorSetting,
                lightRoomVisualiserSetting, lightRoomRingColorSetting, craftedScrollRangeColorSetting,
                tnaRoomThreeHelperSetting, tnaBeamIndicatorSetting, tnaBeamIndicatorSizeSetting,
                tnaBeamIndicatorXSetting, tnaBeamIndicatorYSetting, showRaidBadgesSetting,
                showInsigniaBadgesSetting, showOwnLeaderboardBadgeSetting, showNametagRanksSetting,
                showPartyHealthBarsSetting, notifyTrackedWorldEventsSetting, collectWorldEventLootSetting,
                warPlannerResourceColorsSetting, warPlannerShowPlayersSetting,
                warPlannerBackgroundOpacitySetting, warPlannerLockTerritoriesSetting, warQueueHudEnabledSetting,
                warQueueHudOnlyOwnedOrJoinedSetting, warQueueAutoWaypointSetting, warQueueHudMaxRowsSetting,
                warQueueHudSizeSetting, warQueueHudXSetting, warQueueHudYSetting,
                leafPopupXSetting, leafPopupYSetting, leafPopupSizeSetting,
                warQueueMissMessagesSetting, warQueueBoundsReminderSetting, warQueueBoundsReminderTitleSetting,
                warQueueBoundsReminderTitleCountdownSetting);
        configManager.replaces(warQueueHudSizeSetting, "war_planner.queue_hud_text_size",
                size -> new com.google.gson.JsonPrimitive(Math.round(size.getAsInt() * 100 / 9f)));
        configManager.load();

        if (autoConnectSetting.getValue() && WynncraftServerPolicy.currentScope() == WynncraftServerPolicy.Scope.MAIN) {
            ConnectionManager.getInstance().connect();
        }
    }

    public static void onGameStart() {
        UpdateManager.getInstance().start(checkUpdatesSetting == null || checkUpdatesSetting.getValue());
    }
}
