package com.seqwawa.seq.ui.unlock;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.images.DiscordEmotes;
import com.seqwawa.seq.managers.IngredientGuideManager;
import com.seqwawa.seq.managers.LeafQuestService;
import com.seqwawa.seq.map.GatheringNodeService;
import com.seqwawa.seq.map.GatheringNodeSource;
import com.seqwawa.seq.map.WorldEventService;
import com.seqwawa.seq.model.LeafAccount;
import com.seqwawa.seq.model.LeafEvents;
import com.seqwawa.seq.model.LeafQuests;
import com.seqwawa.seq.model.Activity;
import com.seqwawa.seq.model.Listing;
import com.seqwawa.seq.model.Member;
import com.seqwawa.seq.model.PartyJoinPolicy;
import com.seqwawa.seq.model.PartyRegion;
import com.seqwawa.seq.model.PartyRole;
import com.seqwawa.seq.model.PartyStatus;
import com.seqwawa.seq.model.ReservedSlot;
import com.seqwawa.seq.model.WynnClassType;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.ui.AchievementsScreen;
import com.seqwawa.seq.ui.ConnectionScreen;
import com.seqwawa.seq.ui.GuildMembersScreen;
import com.seqwawa.seq.ui.IngredientGuideScreen;
import com.seqwawa.seq.ui.PartyFinderScreen;
import com.seqwawa.seq.ui.PremadePartyEditorScreen;
import com.seqwawa.seq.ui.QuestBoardScreen;
import com.seqwawa.seq.ui.RaidProfileSetupScreen;
import com.seqwawa.seq.ui.SequoiaScreen;
import com.seqwawa.seq.ui.SettingsScreen;
import com.seqwawa.seq.ui.ThemeEditorScreen;
import com.seqwawa.seq.ui.UpdatePromptScreen;
import com.seqwawa.seq.ui.WarQueueHudEditorScreen;
import com.seqwawa.seq.ui.WhatsNewScreen;
import com.seqwawa.seq.ui.WorldMapScreen;
import com.seqwawa.seq.update.ReleaseNotes;
import com.seqwawa.seq.update.UpdateState;
import com.seqwawa.seq.utils.PlayerNameCache;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;

public final class UnlockPreview {

    private static final long SEED = 4_247_016_918_311L;
    private static final int FRAME_EVERY_TICKS = 2;

    private enum Stage { WAIT_FOR_TITLE, WAIT_FOR_WORLD, SETTLE, BOARD, POPUPS, MAP, GALLERY, CHAT, DONE }

    private record GalleryScreen(String name, Function<Screen, Screen> open) {}

    private static final List<GalleryScreen> GALLERY = List.of(
            new GalleryScreen("main-menu", parent -> new SequoiaScreen()),
            new GalleryScreen("settings", SettingsScreen::new),
            new GalleryScreen("connection", ConnectionScreen::new),
            new GalleryScreen("party-finder", PartyFinderScreen::new),
            new GalleryScreen("achievements", AchievementsScreen::new),
            new GalleryScreen("quests", QuestBoardScreen::new),
            new GalleryScreen("ingredients", IngredientGuideScreen::new),
            new GalleryScreen("members", GuildMembersScreen::new),
            new GalleryScreen("theme-editor", ThemeEditorScreen::new),
            new GalleryScreen("raid-profile-setup", parent -> new RaidProfileSetupScreen(parent, true)),
            new GalleryScreen("premade-party-editor", parent -> new PremadePartyEditorScreen(parent, null)),
            new GalleryScreen("update-prompt", UpdatePromptScreen::new),
            new GalleryScreen("hud-editor", WarQueueHudEditorScreen::new));
    private static final List<GalleryScreen> PARTY_GALLERY = List.of(
            new GalleryScreen("party-finder-create", parent -> {
                SeqClient.getPartyFinderManager().reset();
                return new PartyFinderScreen(parent, true);
            }),
            new GalleryScreen("party-finder-party", parent -> {
                SeqClient.getPartyFinderManager().reset();
                showSampleParties();
                return new PartyFinderScreen(parent);
            }));

    private static final ReleaseNotes SAMPLE_NOTES = ReleaseNotes.parse("""
            ## Sequoia 1.16.0

            Patch notes open in game: the update prompt shows a short summary, and What's new shows the rest.
            Discord's release post starts with the same summary.

            ### New

            - **What's new.** The update prompt has a What's new button that opens the release's full notes.
              - Scroll with the mouse wheel, drag the scrollbar, or drag the text itself.
              - Esc or Back returns to the prompt.
            - **Summary.** Two to four lines about the release show under the prompt's title.
            - After an update, `/seq update` shows the notes of the version you are running.

            ### Changed

            - The update prompt grows taller when the summary needs the room, and keeps inside the window.
            - With four buttons, the prompt's buttons share its width instead of running off its edges.
            - The toast after Sequoia updates itself says how to see what's new.
            - Discord's release post shows the summary, then as many whole items as fit, then a link to the full patch notes.
            """);
    private static final UpdateState SAMPLE_UPDATE = new UpdateState.Available(new UpdateState.Release("v1.16.0", "1.16.0",
            URI.create("https://github.com/SequoiaWynncraft/Sequoia-mod/releases/tag/v1.16.0"),
            new UpdateState.Asset("sequoia-1.16.0.jar", URI.create("https://example.invalid/sequoia-1.16.0.jar"), 18_200_000),
            null, null, SAMPLE_NOTES), null);
    private static final String NOTES_SCROLLED = "whats-new-end";
    private static final List<GalleryScreen> NOTES_GALLERY = List.of(
            new GalleryScreen("update-prompt-notes", parent -> new UpdatePromptScreen(parent, () -> SAMPLE_UPDATE)),
            new GalleryScreen("whats-new", parent -> new WhatsNewScreen(parent, "What's new in Sequoia 1.16.0", SAMPLE_NOTES)),
            new GalleryScreen(NOTES_SCROLLED, parent -> new WhatsNewScreen(parent, "What's new in Sequoia 1.16.0", SAMPLE_NOTES)));

    private record Shot(GalleryScreen screen, boolean narrow) {}

    private static final List<Shot> SHOTS = Stream.of(
                    GALLERY.stream().map(screen -> new Shot(screen, false)),
                    GALLERY.stream().map(screen -> new Shot(screen, true)),
                    PARTY_GALLERY.stream().map(screen -> new Shot(screen, true)),
                    PARTY_GALLERY.stream().map(screen -> new Shot(screen, false)),
                    NOTES_GALLERY.stream().map(screen -> new Shot(screen, false)),
                    NOTES_GALLERY.stream().map(screen -> new Shot(screen, true)))
            .flatMap(Function.identity())
            .toList();
    private static final int GALLERY_SETUP_TICKS = 40;
    private static final int GALLERY_TICKS_PER_SCREEN = 20;
    private static final MinecraftUiRenderer.PreviewPointer GALLERY_POINTER = new MinecraftUiRenderer.PreviewPointer(70, 61);

    private static Stage stage = Stage.WAIT_FOR_TITLE;
    private static int ticks;
    private static int stageStart;
    private static int frame;
    private static volatile boolean running;
    private static final List<String> pendingShots = new ArrayList<>();
    private static int heldTicks;
    private static final int MAX_HOLD_TICKS = 200;
    private static volatile long animationMs = 1_000_000;

    private UnlockPreview() {}

    public static void initializeIfRequested() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment() || !Boolean.getBoolean("seq.unlockPreview")) return;
        SeqClient.LOGGER.info("[Unlock preview] Running the scripted tour");
        running = true;
        ClientTickEvents.END_CLIENT_TICK.register(UnlockPreview::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(UnlockPreview::restore);
    }

    private static void tick(Minecraft mc) {
        ticks++;
        if (!pendingShots.isEmpty()) {
            if (++heldTicks <= MAX_HOLD_TICKS) {
                stageStart++;
                return;
            }
            SeqClient.LOGGER.warn("[Unlock preview] Gave up on {}: no frame was drawn without a loading screen", pendingShots);
            pendingShots.clear();
            heldTicks = 0;
        }
        animationMs += 50;
        int inStage = ticks - stageStart;
        if (inStage > 4 * 60 * 20) {
            SeqClient.LOGGER.warn("[Unlock preview] Stuck at {}, giving up", stage);
            mc.stop();
            return;
        }
        switch (stage) {
            case WAIT_FOR_TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
                    onboarding.onClose();
                } else if (mc.screen instanceof TitleScreen && SeqClient.assetManager != null
                        && SeqClient.assetManager.getAsset("unlock_medal_gold") != null && inStage > 60) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    createWorld(mc);
                    next(Stage.WAIT_FOR_WORLD);
                }
            }
            case WAIT_FOR_WORLD -> {
                if (mc.level != null && mc.player != null && mc.screen == null && mc.getConnection() != null) {
                    mc.getConnection().sendCommand("time set 1000");
                    mc.getConnection().sendCommand("weather clear");
                    next(Stage.SETTLE);
                }
            }
            case SETTLE -> {
                if (inStage > 140) {
                    LeafQuestService.getInstance().showPreview(sampleBoard());
                    mc.setScreen(new QuestBoardScreen(null));
                    next(Stage.BOARD);
                }
            }
            case BOARD -> {
                if (inStage == 40) grab("preview-quest-board.png");
                if (inStage == 44 && mc.screen instanceof QuestBoardScreen board) {
                    board.scrollBy(10_000);
                }
                if (inStage == 52) grab("preview-quest-board-recent.png");
                if (inStage == 54) {
                    MinecraftUiRenderer.previewUiScale = 1.5f;
                    mc.resizeDisplay();
                }
                if (inStage == 62) grab("preview-quest-board-narrow.png");
                if (inStage == 64) {
                    MinecraftUiRenderer.previewUiScale = null;
                    mc.resizeDisplay();
                }
                if (inStage == 70) {
                    mc.setScreen(null);
                    for (UnlockPopup popup : samplePopups()) UnlockOverlay.getInstance().enqueue(popup);
                    next(Stage.POPUPS);
                }
            }
            case POPUPS -> {
                if (inStage % FRAME_EVERY_TICKS == 0) grab(String.format("preview-unlock-%04d.png", frame++));
                if (inStage > 40 && UnlockOverlay.getInstance().isIdle()) {
                    mc.setScreen(new WorldMapScreen(null));
                    GatheringNodeService.getInstance().requestRefresh(GatheringNodeSource.STATIC);
                    WorldEventService.getInstance().requestRefresh();
                    next(Stage.MAP);
                }
            }
            case MAP -> {
                List<String> statuses = List.of(
                        GatheringNodeService.getInstance().status(GatheringNodeSource.STATIC),
                        IngredientGuideManager.getInstance().status(),
                        WorldEventService.getInstance().status());
                if (inStage > 20 && statuses.stream().noneMatch(each -> each.endsWith("...") || each.equals("Not loaded"))) {
                    SeqClient.LOGGER.info("[Unlock preview] World map data: {}", String.join("; ", statuses));
                    grab("preview-world-map.png");
                    next(Stage.GALLERY);
                }
            }
            case GALLERY -> {
                if (inStage == 1) {
                    mc.setScreen(null);
                    enclosePlayer(mc);
                    mc.options.hideGui = true;
                    MinecraftUiRenderer.previewPointer = GALLERY_POINTER;
                }
                int galleryTick = inStage - GALLERY_SETUP_TICKS;
                if (galleryTick < 0) return;
                int step = galleryTick / GALLERY_TICKS_PER_SCREEN;
                if (step >= SHOTS.size()) {
                    MinecraftUiRenderer.previewUiScale = null;
                    mc.resizeDisplay();
                    checkEscapeGoesBack(mc);
                    MinecraftUiRenderer.previewPointer = null;
                    mc.setScreen(null);
                    next(Stage.CHAT);
                    return;
                }
                Shot shot = SHOTS.get(step);
                if (galleryTick % GALLERY_TICKS_PER_SCREEN == 0) {
                    if (step > 0 && SHOTS.get(step - 1).narrow() != shot.narrow()) {
                        MinecraftUiRenderer.previewUiScale = shot.narrow() ? 1.5f : null;
                        mc.resizeDisplay();
                    }
                    LeafQuestService.getInstance().showPreview(sampleBoard());
                    mc.setScreen(shot.screen().open().apply(null));
                }
                if (galleryTick % GALLERY_TICKS_PER_SCREEN == GALLERY_TICKS_PER_SCREEN / 2
                        && shot.screen().name().equals(NOTES_SCROLLED) && mc.screen instanceof WhatsNewScreen notes) {
                    notes.scrollBy(10_000);
                }
                if (galleryTick % GALLERY_TICKS_PER_SCREEN == GALLERY_TICKS_PER_SCREEN - 1) {
                    grab("gallery-" + shot.screen().name() + (shot.narrow() ? "-narrow" : "") + ".png");
                }
            }
            case CHAT -> chat(mc, inStage);
            case DONE -> {
                if (inStage == 20) {
                    SeqClient.LOGGER.info("[Unlock preview] Done, {} frames saved", frame);
                    mc.stop();
                }
            }
        }
    }

    public static boolean isRunning() {
        return running;
    }

    private static void restore(Minecraft mc) {
        MinecraftUiRenderer.previewUiScale = null;
        MinecraftUiRenderer.previewPointer = null;
        if (chatWidth != null) mc.options.chatWidth().set(chatWidth);
        if (emotesWere != null) DiscordEmotes.setting().setValue(emotesWere);
    }

    private static final List<String> SAMPLE_BRIDGE_FRAMES = List.of(
            """
            {"type":"discord_chat","username":"Alice","message":"gg :steamhappy: :cat_pleading: :steamhappy:","media_urls":[],\
            "emojis":[{"name":"steamhappy","id":"1221539839619633363","animated":false},\
            {"name":"cat_pleading","id":"1221552852917424199","animated":false},\
            {"name":"steamhappy","id":"1221539839619633363","animated":false}]}""",
            """
            {"type":"discord_chat","username":"Bramble","message":"raid in 5 :seqHype: :foxnom:","media_urls":[],\
            "emojis":[{"name":"seqHype","id":"1134143577438564402","animated":true},\
            {"name":"foxnom","id":"1158370923360026726","animated":true}]}""",
            """
            {"type":"discord_chat","username":"Cedar","message":"where did :ghost: go 😭 @Kablob","media_urls":[],\
            "emojis":[{"name":"ghost","id":"1000000000000000001","animated":false}]}""",
            """
            {"type":"discord_chat","username":"Dahlia","message":"long one: we cleared :seqHype: the whole raid \
            without a single death and :steamhappy: everyone got their aspects :cat_pleading: see you at eight","media_urls":[],\
            "emojis":[{"name":"seqHype","id":"1134143577438564402","animated":true},\
            {"name":"steamhappy","id":"1221539839619633363","animated":false},\
            {"name":"cat_pleading","id":"1221552852917424199","animated":false}]}""",
            """
            {"type":"discord_chat","username":"Elm","message":"older backend :steamhappy: stays text"}""",
            """
            {"type":"discord_chat","username":"Fern","message":"two lines :foxnom:\\nsecond :cat_pleading: line","media_urls":[],\
            "emojis":[{"name":"foxnom","id":"1158370923360026726","animated":true},\
            {"name":"cat_pleading","id":"1221552852917424199","animated":false}]}""");
    private static Double chatWidth;

    private static final String LONG_NAME_FRAME = """
            {"type":"discord_chat","username":"Gale","message":"look :seqHypeAVeryLongEmoteNameForWrap: ok","media_urls":[],\
            "emojis":[{"name":"seqHypeAVeryLongEmoteNameForWrap","id":"1134143577438564402","animated":true}]}""";

    private static void chat(Minecraft mc, int inStage) {
        if (inStage == 1) {
            mc.gui.getChat().clearMessages(false);
            mc.setScreen(new ChatScreen("", false));
            feed(SAMPLE_BRIDGE_FRAMES);
        }
        if (inStage == 3) grab("preview-chat-emotes-loading.png");
        if (inStage < 10) return;
        boolean waits = switch (chatStep) {
            case 0, 15, 23, 32 -> true;
            default -> false;
        };
        if (waits && !DiscordEmotes.settled() && ++chatWaited < 30 * 20) return;
        chatWaited = 0;
        switch (chatStep++) {
            case 0 -> grab("preview-chat-emotes.png");
            case 3 -> grab("preview-chat-emotes-later.png");
            case 4 -> pointAt(mc, 619, 583);
            case 6 -> grab("preview-chat-emote-hover.png");
            case 7 -> {
                pointAt(mc, 0, 0);
                chatWidth = mc.options.chatWidth().get();
                mc.options.chatWidth().set(0.45);
                mc.gui.getChat().rescaleChat();
            }
            case 10 -> grab("preview-chat-emotes-narrow.png");
            case 11 -> {
                DiscordEmotes.clear();
                mc.gui.getChat().clearMessages(false);
                feed(List.of(SAMPLE_BRIDGE_FRAMES.getFirst(), LONG_NAME_FRAME));
            }
            case 13 -> grab("preview-chat-emotes-narrow-cold-loading.png");
            case 15 -> grab("preview-chat-emotes-narrow-cold-loaded.png");
            case 16 -> {
                mc.options.chatWidth().set(chatWidth);
                chatWidth = null;
                mc.gui.getChat().rescaleChat();
                DiscordEmotes.clear();
                mc.gui.getChat().clearMessages(false);
            }
            case 18 -> {
                feed(SAMPLE_BRIDGE_FRAMES);
                for (int i = 1; i <= 30; i++) mc.gui.getChat().addMessage(Component.literal("Newer line " + i));
                mc.gui.getChat().scrollChat(18);
            }
            case 20 -> grab("preview-chat-emotes-scrolled-loading.png");
            case 23 -> grab("preview-chat-emotes-scrolled-loaded.png");
            case 24 -> {
                mc.gui.getChat().resetChatScroll();
                emotesWere = DiscordEmotes.setting().getValue();
                DiscordEmotes.setting().setValue(false);
            }
            case 26 -> feed(SAMPLE_BRIDGE_FRAMES.subList(0, 2));
            case 28 -> grab("preview-chat-emotes-off.png");
            case 29 -> {
                DiscordEmotes.setting().setValue(emotesWere);
                emotesWere = null;
                SeqClient.LOGGER.info("[Unlock preview] Wynntils chat tabs: {}", enableWynntilsChatTabs());
                mc.gui.getChat().clearMessages(false);
                mc.setScreen(new ChatScreen("", false));
                feed(SAMPLE_BRIDGE_FRAMES);
            }
            case 32 -> grab("preview-chat-emotes-wynntils.png");
            case 34 -> {
                mc.options.hideGui = false;
                mc.setScreen(null);
                next(Stage.DONE);
            }
            default -> {}
        }
    }

    private static void feed(List<String> frames) {
        for (String frame : frames) ConnectionManager.receivePreviewBridgeFrame(frame);
    }

    private static int chatWaited;
    private static int chatStep;
    private static Boolean emotesWere;

    private static String enableWynntilsChatTabs() {
        try {
            Object chatTabs = Class.forName("com.wynntils.core.components.Services").getField("ChatTab").get(null);
            Object features = Class.forName("com.wynntils.core.components.Managers").getField("Feature").get(null);
            Object feature = null;
            for (Object each : (List<?>) features.getClass().getMethod("getFeatures").invoke(features))
                if (each.getClass().getName().equals("com.wynntils.features.chat.ChatTabsFeature")) feature = each;
            if (feature == null) return "no ChatTabsFeature";
            var field = feature.getClass().getDeclaredField("chatTabs");
            field.setAccessible(true);
            Object config = field.get(feature);
            Object tabs = config.getClass().getMethod("get").invoke(config);
            chatTabs.getClass().getMethod("setChatTabs", List.class).invoke(chatTabs, tabs);
            chatTabs.getClass().getMethod("enable").invoke(chatTabs);
            boolean on = (boolean) chatTabs.getClass().getMethod("isEnabled").invoke(chatTabs);
            return on
                    ? "on, " + ((List<?>) tabs).size() + " tabs, showing "
                            + chatTabs.getClass().getMethod("getFocusedTab").invoke(chatTabs)
                            + ", chat is " + Minecraft.getInstance().gui.getChat().getClass().getName()
                    : "still off";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return "unavailable: " + e;
        }
    }

    private static void pointAt(Minecraft mc, double x, double y) {
        try {
            for (String name : List.of("xpos", "ypos")) {
                var field = MouseHandler.class.getDeclaredField(name);
                field.setAccessible(true);
                field.setDouble(mc.mouseHandler, name.equals("xpos") ? x : y);
            }
        } catch (ReflectiveOperationException e) {
            SeqClient.LOGGER.warn("[Unlock preview] Couldn't move the pointer: {}", e.toString());
        }
    }

    private static void enclosePlayer(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return;
        BlockPos feet = mc.player.blockPosition();
        String fill = String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:white_concrete hollow",
                feet.getX() - 3, feet.getY() - 1, feet.getZ() - 3, feet.getX() + 3, feet.getY() + 3, feet.getZ() + 3);
        server.execute(() -> {
            try {
                int blocks = server.getCommands().getDispatcher().execute(fill,
                        server.createCommandSourceStack().withSuppressedOutput());
                SeqClient.LOGGER.info("[Unlock preview] Closed the player in with {} blocks", blocks);
            } catch (Exception e) {
                SeqClient.LOGGER.warn("[Unlock preview] Couldn't close the player in: {}", e.getMessage());
            }
        });
    }

    private static void showSampleParties() {
        var partyFinder = SeqClient.getPartyFinderManager();
        String me = Minecraft.getInstance().player.getUUID().toString();
        Instant at = Instant.parse("2026-11-19T00:00:00Z");
        String healer = "00000000-0000-4000-8000-000000000100";
        PlayerNameCache.put(healer, "Willowmere");
        partyFinder.handlePartyFinderUpdate("UPDATED", new Listing(40,
                List.of(new Activity(0, "NOTG", 4), new Activity(1, "TNA", 4)), null, me, PartyRegion.EU, null,
                PartyStatus.OPEN, null, null,
                List.of(new Member(me, PartyRole.TANK, WynnClassType.WARRIOR, at),
                        new Member(healer, PartyRole.HEALER, WynnClassType.SHAMAN, at)),
                List.of(new ReservedSlot(null, PartyRole.DPS, at)), at, PartyJoinPolicy.OPEN));
        String[] raids = {"NOTG", "TNA", "TCC", "NOL", "TWP", "ANNI"};
        WynnClassType[] classes = WynnClassType.values();
        for (int i = 1; i <= 9; i++) {
            String leader = String.format(Locale.ROOT, "00000000-0000-4000-8000-0000000000%02d", i);
            PlayerNameCache.put(leader, "Leader" + i);
            partyFinder.handlePartyFinderUpdate("UPDATED", new Listing(40 + i,
                    List.of(new Activity(i % raids.length, raids[i % raids.length], 4)), null, leader, PartyRegion.NA,
                    null, i % 3 == 0 ? PartyStatus.CLOSED : PartyStatus.OPEN, null, null,
                    List.of(new Member(leader, PartyRole.DPS, classes[i % classes.length], at)), List.of(), at,
                    i % 4 == 0 ? PartyJoinPolicy.INVITE_ONLY : PartyJoinPolicy.OPEN));
        }
        partyFinder.setExpanded(40, true);
        partyFinder.setExpanded(41, true);
    }

    private static void checkEscapeGoesBack(Minecraft mc) {
        for (GalleryScreen entry : GALLERY) {
            if (!List.of("settings", "connection", "party-finder").contains(entry.name())) continue;
            Screen parent = new SequoiaScreen();
            mc.setScreen(parent);
            Screen screen = entry.open().apply(parent);
            mc.setScreen(screen);
            screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0));
            String outcome = mc.screen == parent ? "went back to the main menu"
                    : mc.screen == null ? "closed to the game"
                    : "went to " + mc.screen.getClass().getSimpleName();
            SeqClient.LOGGER.info("[Unlock preview] Esc on {} {}", entry.name(), outcome);
        }
    }

    private static void next(Stage nextStage) {
        stage = nextStage;
        stageStart = ticks;
    }

    private static void grab(String name) {
        pendingShots.add(name);
    }

    static long animationMs() {
        return animationMs;
    }

    public static void afterFrame(Minecraft mc) {
        if (pendingShots.isEmpty() || mc.getOverlay() != null) return;
        heldTicks = 0;
        for (String name : pendingShots) {
            Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), 1, message -> {});
        }
        pendingShots.clear();
    }

    private static void createWorld(Minecraft mc) {
        LevelSettings settings = new LevelSettings("Sequoia unlock preview", GameType.SURVIVAL, false, Difficulty.PEACEFUL,
                true, new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel("sequoia-unlock-preview-" + System.currentTimeMillis(), settings,
                new WorldOptions(SEED, false, false), WorldPresets::createNormalWorldDimensions, mc.screen);
    }

    static LeafQuestService.Snapshot sampleBoard() {
        Instant now = Instant.now();
        Instant timedEnds = now.plus(Duration.ofMinutes(97));
        LeafQuests quests = new LeafQuests(
                new LeafQuests.Daily(2, 3, now.plus(Duration.ofMinutes(372))),
                new LeafQuests.Timed(timedEnds, timedEnds.plus(Duration.ofHours(2))),
                List.of(
                        quest("daily", "Complete 3 NOL raids or 9 wars", 300, 150, null,
                                new LeafQuests.Goal("raids", "nol", "Complete 3 NOL raids", 1, 3),
                                new LeafQuests.Goal("wars", null, "Take part in 9 wars", 4, 9)),
                        quest("weekly", "Earn 6,000 season rating", 800, 400, now.plus(Duration.ofHours(70)),
                                new LeafQuests.Goal("season_rating", null, "Earn 6,000 season rating", 2_350, 6_000)),
                        quest("timed", "Complete 2 TNA raids or 6 wars", 500, 250, timedEnds,
                                new LeafQuests.Goal("raids", "tna", "Complete 2 TNA raids", 1, 2),
                                new LeafQuests.Goal("wars", null, "Take part in 6 wars", 2, 6))),
                List.of());
        Instant at = Instant.now();
        LeafEvents recent = LeafEvents.of(List.of(
                event(6, "leaf_earned", at.minus(Duration.ofMinutes(12)),
                        "{\"source\":\"raid\",\"leaf\":330,\"xp\":330,\"detail\":\"The Nameless Anomaly\"}"),
                event(5, "leaf_earned", at.minus(Duration.ofMinutes(41)),
                        "{\"source\":\"war\",\"leaf\":146,\"xp\":146,\"detail\":\"Detlas\",\"in_claim\":true}"),
                event(4, "quest_completed", at.minus(Duration.ofMinutes(75)), FINISHED_BY_WARS),
                event(3, "achievement_paid", at.minus(Duration.ofHours(3)),
                        "{\"ladder\":\"raid:NOTG\",\"milestone\":\"gold\",\"tier\":\"gold\",\"threshold\":100,"
                                + "\"label\":\"Gold\",\"leaf\":1000,\"xp\":1000}"),
                event(2, "level_up", at.minus(Duration.ofHours(3)), "{\"level\":7,\"leaf\":225}"),
                event(1, "leaf_earned", at.minus(Duration.ofHours(5)),
                        "{\"source\":\"war\",\"leaf\":26,\"xp\":26,\"detail\":\"Ragni\",\"in_claim\":false}")));
        return new LeafQuestService.Snapshot(new LeafAccount(12_480, 13_120, new LeafAccount.Level(7, 640, 2_500)), quests,
                recent);
    }

    private static LeafEvents.Event event(long id, String type, Instant at, String data) {
        return new LeafEvents.Event(id, type, at, JsonParser.parseString(data).getAsJsonObject());
    }

    private static final String FINISHED_BY_WARS = "{\"quest\":{\"slot\":\"daily\","
            + "\"title\":\"Complete 3 NOL raids or 9 wars\",\"objective\":{\"type\":\"wars\",\"raid\":null},"
            + "\"progress\":9,\"target\":9,\"goals\":["
            + "{\"type\":\"raids\",\"raid\":\"nol\",\"title\":\"Complete 3 NOL raids\",\"progress\":1,\"target\":3},"
            + "{\"type\":\"wars\",\"raid\":null,\"title\":\"Take part in 9 wars\",\"progress\":9,\"target\":9}],"
            + "\"reward\":{\"leaf\":300,\"xp\":150}}}";

    private static LeafQuests.Quest quest(String slot, String title, long leaf, long xp, Instant expiresAt,
            LeafQuests.Goal... goals) {
        Instant now = Instant.now();
        LeafQuests.Goal leading = goals[0];
        for (LeafQuests.Goal goal : goals) {
            if ((double) goal.progress() / goal.target() > (double) leading.progress() / leading.target()) leading = goal;
        }
        return new LeafQuests.Quest(slot + ":1", slot, title, new LeafQuests.Objective(leading.type(), leading.raid()),
                leading.progress(), leading.target(), List.of(goals), new LeafQuests.Reward(leaf, xp),
                now.minus(Duration.ofHours(3)), expiresAt, null, switch (slot) {
                    case LeafQuests.DAILY -> 0L;
                    case LeafQuests.WEEKLY -> 100L;
                    default -> null;
                });
    }

    static List<UnlockPopup> samplePopups() {
        return List.of(
                popup("leaf_earned", "{\"source\":\"raid\",\"leaf\":330,\"xp\":330,\"detail\":\"The Nameless Anomaly\"}"),
                popup("leaf_earned", "{\"source\":\"war\",\"leaf\":146,\"xp\":146,\"detail\":\"Detlas\",\"in_claim\":true}"),
                popup("quest_completed", FINISHED_BY_WARS),
                popup("achievement_paid", "{\"ladder\":\"raid:NOTG\",\"milestone\":\"gold\",\"tier\":\"gold\","
                        + "\"threshold\":100,\"label\":\"Gold\",\"leaf\":1000,\"xp\":1000}"),
                popup("achievement_paid", "{\"ladder\":\"raid:TNA\",\"milestone\":\"diamond\",\"tier\":\"diamond\","
                        + "\"threshold\":1000,\"label\":\"Diamond\",\"leaf\":5000,\"xp\":5000}"),
                popup("level_up", "{\"level\":8,\"leaf\":250}"));
    }

    private static UnlockPopup popup(String type, String data) {
        JsonObject json = JsonParser.parseString(data).getAsJsonObject();
        return UnlockPopup.fromEvent(type, json);
    }
}
