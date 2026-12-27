package com.seqwawa.seq.dev;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.ui.SequoiaSidebarNavigation;
import com.seqwawa.seq.ui.SettingsScreen;
import com.seqwawa.seq.ui.UpdatePromptScreen;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

public final class RigScript {

    static final String WORLD = "sequoia-bridge-rig";

    private static final long SEED = 4_247_016_918_311L;
    private static final int SHOT_SETTLE_TICKS = 15;
    private static final int WORLD_DEADLINE_TICKS = 5 * 60 * 20;
    private static final Duration CONTROL_TIMEOUT = Duration.ofSeconds(10);
    private static final int RELOAD_DEADLINE_TICKS = 2 * 60 * 20;

    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(CONTROL_TIMEOUT).build();

    private static FlushSample sample;

    public static void beginFlush() {
        Minecraft mc = Minecraft.getInstance();
        if (clip != null && MinecraftUiRenderer.previewPointer != null && mc.screen != null) {
            UiRenderer.renderScreen(mc.screen, RigScript::drawCursor);
        }
        if (sample == null || sample.done()) return;
        sample.bytes = sample.thread.getCurrentThreadAllocatedBytes();
        sample.cpu = sample.thread.getCurrentThreadCpuTime();
        sample.start = System.nanoTime();
    }

    public static void endFlush() {
        if (clip != null) clip.frame();
        if (sample == null || sample.done()) return;
        long elapsed = System.nanoTime() - sample.start;
        long cpu = sample.thread.getCurrentThreadCpuTime() - sample.cpu;
        long bytes = sample.thread.getCurrentThreadAllocatedBytes() - sample.bytes;
        int i = sample.frame++;
        if (i < 0) return;
        sample.wallNs[i] = elapsed;
        sample.cpuNs[i] = cpu;
        sample.allocated[i] = bytes;
    }

    private static final class FlushSample {
        private final ThreadMXBean thread = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        private final long[] wallNs = new long[60], cpuNs = new long[60], allocated = new long[60];
        private final Screen screen;
        private long bytes, cpu, start;
        private int frame = -20;

        FlushSample(Screen screen) {
            if (screen == null || thread == null || !thread.isThreadAllocatedMemoryEnabled() || !thread.isThreadCpuTimeEnabled())
                throw new IllegalStateException("UI benchmark needs an open screen and thread allocation and CPU counters");
            this.screen = screen;
        }

        boolean done() {
            return frame == wallNs.length;
        }

        private static String percentiles(long[] values) {
            Arrays.sort(values);
            int mid = values.length / 2;
            return (values[mid - 1] + values[mid]) / 2 + "/" + values[values.length * 95 / 100 - 1];
        }

        void report(String name) {
            SeqClient.LOGGER.info("[Bridge rig] UI flush {} frames={} p50/p95 wall_ns={} cpu_ns={} bytes={}",
                    name, frame, percentiles(wallNs), percentiles(cpuNs), percentiles(allocated));
        }
    }

    private static Clip clip;

    private static final class Clip {
        private static final int FPS = 60;
        private static final int WRITING = 6;

        private final Minecraft mc;
        private final String[] words;
        private final int frames;
        private final long start = PreviewClient.nanos();
        private final AtomicInteger writing = new AtomicInteger();
        private int taken;
        private int ticked = -1;
        private FloatConsumer play;

        Clip(Minecraft mc, String[] words) {
            this.mc = mc;
            this.words = words;
            frames = Integer.parseInt(words[1]) * FPS / 20;
            PreviewClient.holdClock(start);
        }

        void frame() {
            if (taken >= frames || writing.get() >= WRITING) return;
            grab(String.format("clips/%s/%04d.png", words[0], taken));
            for (int i = 2; i < words.length; i++) {
                String[] still = words[i].split("@");
                if (Integer.parseInt(still[1]) * FPS / 20 == taken) grab(still[0] + ".png");
            }
            taken++;
            PreviewClient.holdClock(start + taken * 1_000_000_000L / FPS);
            if (play != null) play.accept(taken / (float) FPS);
        }

        void tick() {
            if (taken == ticked) frame();
            ticked = taken;
        }

        private void grab(String name) {
            writing.incrementAndGet();
            Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), 1, m -> writing.decrementAndGet());
        }

        boolean done() {
            return taken >= frames && writing.get() == 0;
        }
    }

    private final List<String> steps;
    private final Path folder;
    private int eventsServed;
    private int eventsReadAt;
    private MouseButtonEvent previewClick;
    private int next;
    private int ticks;
    private int inStep;
    private int beat;
    private boolean worldRequested;
    private boolean inWorld;
    private CompletableFuture<?> pending;

    private RigScript(List<String> steps, Path folder) {
        this.steps = steps;
        this.folder = folder;
    }

    static void start(Path file) {
        List<String> steps = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(file)) {
                String step = line.strip();
                if (!step.isEmpty() && !step.startsWith("#")) {
                    steps.add(step);
                }
            }
        } catch (IOException exception) {
            SeqClient.LOGGER.error("[Bridge rig] FAILED: cannot read script {}", file, exception);
            return;
        }
        SeqClient.LOGGER.info("[Bridge rig] Playing {} steps from {}", steps.size(), file);
        RigScript script = new RigScript(steps, file.toAbsolutePath().getParent());
        ClientTickEvents.END_CLIENT_TICK.register(script::tick);
    }

    private void tick(Minecraft mc) {
        ticks++;
        if (!inWorld) {
            if (ticks > WORLD_DEADLINE_TICKS) {
                fail(mc, "opening world " + WORLD + " (screen: " + mc.screen + ")", "timed out");
                return;
            }
            enterWorld(mc);
            return;
        }
        if (next >= steps.size()) {
            return;
        }
        String step = steps.get(next);
        boolean done;
        try {
            done = run(mc, step, inStep);
        } catch (RuntimeException exception) {
            SeqClient.LOGGER.error("[Bridge rig] Step '{}' threw", step, exception);
            fail(mc, step, exception.toString());
            return;
        }
        if (next >= steps.size()) {
            return;
        }
        if (done) {
            SeqClient.LOGGER.info("[Bridge rig] Done: {}", step);
            next++;
            inStep = 0;
            pending = null;
        } else {
            inStep++;
        }
    }

    private void enterWorld(Minecraft mc) {
        if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
            onboarding.onClose();
            return;
        }
        if (mc.screen instanceof UpdatePromptScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (!worldRequested && mc.screen instanceof TitleScreen && ticks > 40) {
            mc.getTutorial().setStep(TutorialSteps.NONE);
            worldRequested = true;
            if (mc.getLevelSource().levelExists(WORLD)) {
                mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
            } else {
                LevelSettings settings = PreviewClient.level("Sequoia bridge rig", GameType.CREATIVE);
                mc.createWorldOpenFlows()
                        .createFreshLevel(
                                WORLD,
                                settings,
                                new WorldOptions(SEED, false, false),
                                WorldPresets::createNormalWorldDimensions,
                                mc.screen);
            }
            return;
        }
        if (worldRequested && mc.level != null && mc.player != null && mc.screen == null && mc.getConnection() != null) {
            SeqClient.LOGGER.info("[Bridge rig] In world {}", WORLD);
            inWorld = true;
        }
    }

    /** Vanilla's click finder ignores hover-only styles. Hit-test the same visible text for tooltips. */
    private static ActiveTextCollector.ClickableStyleFinder tooltipFinder(Minecraft mc, int x, int y) {
        return new ActiveTextCollector.ClickableStyleFinder(mc.font, x, y) {
            private Style hovered;

            @Override
            public void accept(TextAlignment align, int left, int top, ActiveTextCollector.Parameters params,
                               FormattedCharSequence text) {
                var state = new GuiTextRenderState(mc.font, text, params.pose(), align.calculateLeft(left, mc.font, text),
                        top, -1, 0, true, true, params.scissor());
                ActiveTextCollector.findElementUnderCursor(state, x, y, style -> hovered = style);
            }

            @Override
            public Style result() {
                return hovered;
            }
        };
    }

    private static void startClip(Minecraft mc, String[] words) {
        try {
            Path frames = mc.gameDirectory.toPath().resolve("screenshots/clips/" + words[0]);
            Files.createDirectories(frames);
            if (PreviewClient.clockRead()) {
                Files.writeString(frames.resolve("fps"), String.valueOf(Clip.FPS));
                clip = new Clip(mc, words);
            }
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void point(float x, float y, boolean down) {
        MinecraftUiRenderer.previewPointer = new MinecraftUiRenderer.PreviewPointer(x, y);
        PreviewClient.pressed = down;
    }

    private static void press(Minecraft mc, float x, float y) {
        point(x, y, true);
        click(mc, x, y);
    }

    private static void wheel(Minecraft mc, double lines) {
        float scale = MinecraftUiRenderer.metrics().guiUnitsPerUiUnit();
        var at = MinecraftUiRenderer.previewPointer;
        mc.screen.mouseScrolled(at.x() * scale, at.y() * scale, 0, lines);
    }

    private interface FloatConsumer {
        void accept(float value);
    }

    private record Move(float at, float x, float y, String act) {}

    private static final Move[] HUD_TOUR = {
        new Move(0, 700, 300, "settings"), new Move(0.4f, 885, 22, ""), new Move(0.6f, 885, 22, "click"),
        new Move(1.5f, 885, 22, ""), new Move(1.9f, 850, 40, "press"), new Move(2.8f, 300, 210, ""),
        new Move(3.6f, 130, 46, ""), new Move(3.9f, 124, 46, "release"),
        new Move(4.5f, 480, 310, "press"), new Move(4.9f, 510, 290, "ctrl"), new Move(5.6f, 575, 240, ""),
        new Move(6.3f, 650, 300, "shift"), new Move(7.0f, 640, 330, ""), new Move(7.7f, 400, 320, ""),
        new Move(7.9f, 410, 310, "none"), new Move(8.6f, 482, 272, ""), new Move(8.9f, 482, 272, "release"),
        new Move(9.4f, 509, 289, "press"), new Move(10.2f, 580, 336, ""), new Move(10.7f, 540, 310, ""),
        new Move(11.0f, 540, 310, "release"), new Move(11.6f, 860, 30, "press"), new Move(12.4f, 420, 400, ""),
        new Move(12.7f, 430, 405, "escape"), new Move(12.8f, 430, 405, "release"), new Move(13.6f, 430, 405, "help"),
        new Move(15.2f, 430, 405, "help"), new Move(15.6f, 430, 405, "undo"), new Move(16.1f, 430, 405, "undo"),
        new Move(16.6f, 430, 405, "undo"), new Move(18.0f, 430, 405, ""),
    };

    private static final Move[] SHARE_TOUR = {
        new Move(0, 420, 330, "chat"), new Move(0.9f, 235, 484, "link"), new Move(1.7f, 235, 484, "follow"),
        new Move(3.4f, 560, 200, ""), new Move(4.2f, 686, 25, "click"), new Move(5.4f, 160, 508, "press"),
        new Move(5.5f, 160, 508, "release"), new Move(6.4f, 94, 441, "click"), new Move(6.9f, 94, 441, "1"),
        new Move(7.0f, 94, 441, "0"), new Move(7.1f, 94, 441, "0"), new Move(7.5f, 94, 441, "tab"),
        new Move(7.8f, 94, 441, "9"), new Move(7.9f, 94, 441, "0"), new Move(8.2f, 94, 441, "enter"),
        new Move(9.6f, 503, 25, "click"), new Move(10.0f, 503, 25, "1"), new Move(10.1f, 503, 25, "0"),
        new Move(10.2f, 503, 25, "0"), new Move(10.6f, 503, 25, "enter"), new Move(12.0f, 655, 25, "click"),
        new Move(13.0f, 560, 100, "click"), new Move(14.5f, 560, 100, ""),
    };

    private static final Move[] COUNTER_TOUR = {
        new Move(0, 700, 300, "settings"), new Move(0.4f, 885, 22, ""), new Move(0.6f, 885, 22, "click"),
        new Move(1.8f, 910, 146, ""), new Move(2.2f, 910, 146, "press"), new Move(3.4f, 230, 250, ""),
        new Move(3.7f, 230, 250, "release"), new Move(4.3f, 230, 250, "up"), new Move(4.6f, 230, 250, "up"),
        new Move(4.9f, 230, 250, "up"), new Move(5.2f, 230, 250, "up"), new Move(6.8f, 230, 250, ""),
    };

    private Move[] moves = HUD_TOUR;

    private void tour(Minecraft mc, float seconds) {
        float scale = MinecraftUiRenderer.metrics().guiUnitsPerUiUnit();
        var button = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        while (beat < moves.length && moves[beat].at() <= seconds) {
            Move move = moves[beat++];
            point(move.x(), move.y(), PreviewClient.pressed);
            var at = new MouseButtonEvent(move.x() * scale, move.y() * scale, button);
            switch (move.act()) {
                case "settings" -> mc.setScreen(new SettingsScreen(null));
                case "click" -> mc.screen.mouseClicked(at, false);
                case "press" -> {
                    mc.screen.mouseClicked(at, false);
                    PreviewClient.pressed = true;
                }
                case "release" -> {
                    mc.screen.mouseReleased(at);
                    PreviewClient.pressed = false;
                }
                case "up" -> wheel(mc, 1);
                case "none" -> PreviewClient.keys = 0;
                case "shift" -> PreviewClient.keys = InputConstants.MOD_SHIFT;
                case "ctrl" -> PreviewClient.keys = InputConstants.MOD_CONTROL;
                case "escape" -> {
                    mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_ESCAPE, 0));
                    PreviewClient.pressed = false;
                }
                case "help" -> mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_F1, 0));
                case "undo" -> mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_Z, InputConstants.MOD_CONTROL));
                case "chat" -> mc.setScreen(new ChatScreen("", false));
                case "link" -> previewClick = hover(mc, "Click to try");
                case "follow" -> mc.screen.mouseClicked(previewClick, false);
                case "enter" -> mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_RETURN, 0));
                case "tab" -> mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_TAB, 0));
                default -> move.act().codePoints().forEach(c -> mc.screen.charTyped(PreviewClient.character(c)));
            }
        }
        if (beat == 0 || beat >= moves.length) return;
        Move from = moves[beat - 1], to = moves[beat];
        float share = (seconds - from.at()) / (to.at() - from.at());
        share = share * share * (3 - 2 * share);
        float x = from.x() + (to.x() - from.x()) * share, y = from.y() + (to.y() - from.y()) * share;
        point(x, y, PreviewClient.pressed);
        if (PreviewClient.pressed) mc.screen.mouseDragged(new MouseButtonEvent(x * scale, y * scale, button), 0, 0);
    }

    private static final String[] CURSOR = {
        "#", "##", "#.#", "#..#", "#...#", "#....#", "#.....#", "#......#", "#.....####", "#..#..#", "#.# #..#", "##  #..#", "     ##"};

    private static void drawCursor(UiCanvas canvas) {
        var at = MinecraftUiRenderer.previewPointer;
        if (at == null) return;
        for (int row = 0; row < CURSOR.length; row++) {
            for (int column = 0; column < CURSOR[row].length(); column++) {
                char dot = CURSOR[row].charAt(column);
                if (dot != ' ') canvas.fillRect(at.x() + column, at.y() + row, 1, 1, dot == '#' ? java.awt.Color.BLACK : java.awt.Color.WHITE);
            }
        }
    }

    private static void motion(Minecraft mc, int tick) {
        switch (tick) {
            case 0 -> {
                point(500, 400, false);
                mc.setScreen(new SettingsScreen(null));
            }
            case 14 -> point(788, 22, false);
            case 20 -> point(885, 22, false);
            case 25 -> point(885, 22, true);
            case 30 -> point(885, 22, false);
            case 36 -> point(400, 60, false);
            case 40, 128 -> press(mc, 400, tick == 40 ? 60 : 266);
            case 52 -> point(911, 89, false);
            case 56, 64 -> press(mc, 911, 89);
            case 72 -> point(500, 300, false);
            case 76, 79, 82 -> wheel(mc, -3);
            case 94, 97, 100 -> wheel(mc, 3);
            case 108 -> point(80, 143, false);
            case 112 -> press(mc, 80, 143);
            case 113 -> {
                SeqClient.getPartyFinderManager().reset();
                com.seqwawa.seq.ui.unlock.PartySamples.show();
            }
            case 124 -> point(400, 266, false);
            case 144 -> press(mc, 400, 266);
            case 152 -> point(470, 22, false);
            case 156 -> press(mc, 470, 22);
            case 164 -> point(440, 90, false);
            case 168 -> point(440, 134, false);
            case 176 -> press(mc, 470, 22);
            case 184 -> {
                SeqClient.getPartyFinderManager().reset();
                mc.setScreen(new com.seqwawa.seq.ui.PartyFinderScreen(null, true));
                point(480, 420, false);
            }
            case 198 -> press(mc, 555, 294);
            case 206 -> press(mc, 603, 294);
            case 218 -> {
                mc.setScreen(null);
                MinecraftUiRenderer.previewPointer = null;
                PreviewClient.pressed = false;
            }
            default -> {}
        }
    }

    private static void click(Minecraft mc, float x, float y) {
        float scale = MinecraftUiRenderer.metrics().guiUnitsPerUiUnit();
        mc.screen.mouseClicked(new MouseButtonEvent(x * scale, y * scale, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
    }

    private static void search(Minecraft mc, String query) {
        mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_F, InputConstants.MOD_CONTROL));
        query.codePoints().forEach(c -> mc.screen.charTyped(PreviewClient.character(c)));
    }

    private static MouseButtonEvent hover(Minecraft mc, String tooltip) {
        int height = mc.getWindow().getGuiScaledHeight();
        for (int y = height - 27; y > height - 110; y -= 3) {
            for (int x = 5; x < Math.min(360, mc.getWindow().getGuiScaledWidth()); x += 6) {
                var finder = tooltip == null ? new ActiveTextCollector.ClickableStyleFinder(mc.font, x, y)
                        : tooltipFinder(mc, x, y);
                mc.gui.getChat().captureClickableText(finder, height, mc.gui.getGuiTicks(), true);
                Style style = finder.result();
                if (style == null) continue;
                if (tooltip == null) {
                    if (style.getInsertion() == null || !style.getInsertion().startsWith("seqimg:")) continue;
                } else if (!(style.getHoverEvent() instanceof HoverEvent.ShowText event)
                        || !event.value().getString().contains(tooltip)) continue;
                var click = new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
                mc.setScreen(PreviewClient.hover(style, x, y));
                return click;
            }
        }
        throw new IllegalStateException(tooltip == null ? "No visible image link" : "No tooltip matching " + tooltip);
    }

    private boolean run(Minecraft mc, String step, int inStep) {
        if (step.startsWith("/")) {
            mc.getConnection().sendCommand(step.substring(1));
            return true;
        }
        RigSteps.Step parsed = RigSteps.Step.parse(step);
        String argument = parsed.argument();
        switch (parsed.word()) {
            case "ui", "ui-bench" -> {
                String name = argument.replace("-large", "");
                boolean parties = name.startsWith("party");
                if (inStep == 0) {
                    MinecraftUiRenderer.previewUiScale = argument.endsWith("-large") ? 1.5f : null;
                    if (parties) SeqClient.getPartyFinderManager().reset();
                    if (name.equals("home")) SequoiaSidebarNavigation.resume();
                    else mc.setScreen(switch (name) {
                        case "party", "party-scroll", "party-empty", "party-search", "party-filter", "settings-search" -> new com.seqwawa.seq.ui.PartyFinderScreen(null);
                        case "party-create", "party-reserve" -> new com.seqwawa.seq.ui.PartyFinderScreen(null, true);
                        case "settings", "settings-open", "settings-hover" -> new SettingsScreen(null);
                        case "members" -> new com.seqwawa.seq.ui.GuildMembersScreen(null);
                        case "achievements" -> new com.seqwawa.seq.ui.AchievementsScreen(null);
                        case "connection" -> new com.seqwawa.seq.ui.ConnectionScreen(null);
                        case "theme" -> new com.seqwawa.seq.ui.ThemeEditorScreen(null);
                        case "hud" -> new SettingsScreen(null);
                        case "quests" -> new com.seqwawa.seq.ui.QuestBoardScreen(null);
                        case "events", "events-next", "events-hover" -> RigEvents.screen();
                        case "ingredients" -> new com.seqwawa.seq.ui.IngredientGuideScreen(null);
                        case "map", "map-insights", "map-events", "map-ingredients" -> new com.seqwawa.seq.ui.WorldMapScreen(null);
                        case "war" -> new com.seqwawa.seq.ui.WarPlannerScreen(null);
                        case "profile" -> new com.seqwawa.seq.ui.RaidProfileSetupScreen(null, true);
                        default -> throw new IllegalArgumentException(argument);
                    });
                }
                if (inStep == 5 && name.equals("settings-hover")) {
                    var row = SequoiaSidebarNavigation.button(SequoiaSidebarNavigation.Destination.PARTY_FINDER,
                            MinecraftUiRenderer.screenHeight(), SequoiaSidebarNavigation.Destination.SETTINGS);
                    MinecraftUiRenderer.previewPointer = new MinecraftUiRenderer.PreviewPointer(row.centerX(), row.centerY());
                }
                if (name.equals("settings-search")) {
                    if (inStep == 5) {
                        var row = SequoiaSidebarNavigation.button(SequoiaSidebarNavigation.Destination.SETTINGS,
                                MinecraftUiRenderer.screenHeight(),
                                SequoiaSidebarNavigation.Destination.PARTY_FINDER);
                        click(mc, row.centerX(), row.centerY());
                    }
                    if (inStep == 9) {
                        if (!(mc.screen instanceof SettingsScreen)) throw new IllegalStateException("Settings click");
                        mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_ESCAPE, 0));
                        if (mc.screen != null) throw new IllegalStateException("Esc left a page open");
                        SequoiaSidebarNavigation.resume();
                    }
                    if (inStep == 12) {
                        if (!(mc.screen instanceof SettingsScreen)) throw new IllegalStateException("Settings resume");
                        search(mc, "guild");
                    }
                }
                if (inStep == 10 && name.equals("settings-open")) click(mc, 200, 54);
                if (inStep == 5 && name.equals("hud")) {
                    float panel = MinecraftUiRenderer.screenWidth() - 140;
                    var pinned = MinecraftUiRenderer.previewPointer;
                    MinecraftUiRenderer.previewPointer = null;
                    click(mc, 140 + (panel + Math.min(760, panel - 32)) / 2 - 45, 22);
                    MinecraftUiRenderer.previewPointer = pinned;
                }
                if (inStep == 5 && name.equals("map-insights")) click(mc, 180, 22);
                if (name.equals("map-events") || name.equals("map-ingredients")) {
                    if (inStep == 5) click(mc, 60, 22);
                    if (inStep == 8) click(mc, 60, name.equals("map-events") ? 70 : 94);
                }
                if (name.equals("members") && mc.screen instanceof com.seqwawa.seq.ui.RaidProfileSetupScreen)
                    mc.setScreen(new com.seqwawa.seq.ui.GuildMembersScreen(null));
                if (inStep == 25 && parties && !name.equals("party-empty") && !name.equals("party-create") && !name.equals("party-reserve")) {
                    SeqClient.getPartyFinderManager().reset();
                    com.seqwawa.seq.ui.unlock.PartySamples.show();
                }
                if (name.equals("party-reserve")) {
                    float cx = (MinecraftUiRenderer.screenWidth() + 140) / 2;
                    float cy = MinecraftUiRenderer.screenHeight() / 2;
                    if (inStep == 8 || inStep == 12) click(mc, cx + 39, cy - 34);
                    if (inStep == 16) click(mc, cx - 39, cy - 34);
                }
                if (name.equals("party-filter")) {
                    if (inStep == 29) click(mc, 468, 22);
                    if (inStep == 33) click(mc, 438, 134);
                }
                if (inStep == 33 && name.equals("party-search")) search(mc, "tna");
                if (inStep == 33 && name.equals("party-scroll")) mc.screen.mouseScrolled(100, 100, 0, -100);
                if (inStep == 8 && name.equals("events-next")) {
                    mc.screen.keyPressed(PreviewClient.key(InputConstants.KEY_RIGHT, 0));
                    float scale = MinecraftUiRenderer.metrics().guiUnitsPerUiUnit();
                    mc.screen.mouseScrolled(MinecraftUiRenderer.screenWidth() / 2 * scale,
                            MinecraftUiRenderer.screenHeight() / 2 * scale, 0, -100);
                }
                int snap = parties || name.startsWith("map") ? 40 : 16;
                if (inStep == snap) Screenshot.grab(mc.gameDirectory, argument + ".png", mc.getMainRenderTarget(), 1, m -> {});
                if (inStep < snap + 4) return false;
                if (parsed.word().equals("ui-bench")) {
                    if (sample == null) sample = new FlushSample(mc.screen);
                    if (mc.screen != sample.screen) throw new IllegalStateException("Screen changed during UI benchmark");
                    if (inStep >= snap + 20 * 20) throw new IllegalStateException("UI benchmark timed out");
                    if (!sample.done()) return false;
                    sample.report(argument);
                    sample = null;
                }
                mc.setScreen(null);
                MinecraftUiRenderer.previewPointer = null;
                MinecraftUiRenderer.previewUiScale = null;
                return true;
            }
            case "ui-motion" -> {
                if (inStep == 0) {
                    PreviewClient.nanos();
                    startClip(mc, new String[] {argument, "222"});
                    beat = 0;
                }
                if (inStep > 5_000) throw new IllegalStateException("No frames to record");
                while (beat <= clip.taken * 20 / Clip.FPS) motion(mc, beat++);
                clip.tick();
                if (!clip.done()) return false;
                clip = null;
                PreviewClient.releaseClock();
                return true;
            }
            case "hud-motion" -> {
                if (inStep == 0) {
                    moves = switch (parsed.rest().argument()) {
                        case "share" -> SHARE_TOUR;
                        case "counter" -> COUNTER_TOUR;
                        default -> HUD_TOUR;
                    };
                    PreviewClient.nanos();
                    startClip(mc, new String[] {parsed.rest().word(), String.valueOf(Math.round(moves[moves.length - 1].at() * 20))});
                    beat = 0;
                    clip.play = seconds -> tour(mc, seconds);
                }
                if (inStep > 5_000) throw new IllegalStateException("No frames to record");
                clip.tick();
                if (!clip.done()) return false;
                clip = null;
                MinecraftUiRenderer.previewPointer = null;
                PreviewClient.pressed = false;
                PreviewClient.keys = 0;
                PreviewClient.releaseClock();
                mc.setScreen(null);
                return true;
            }
            case "search-settings" -> {
                if (inStep == 0) mc.setScreen(new SettingsScreen(null));
                if (inStep == 5) search(mc, parsed.rest().argument());
                if (inStep == 12) Screenshot.grab(mc.gameDirectory, parsed.rest().word() + ".png", mc.getMainRenderTarget(), 1, m -> {});
                if (inStep < 16) return false;
                mc.setScreen(null);
                return true;
            }
            case "wait-connected" -> {
                if (ConnectionManager.isConnected()) {
                    return true;
                }
                if (inStep > Integer.parseInt(argument) * 20) {
                    fail(mc, step, "timed out");
                }
                return false;
            }
            case "sleep" -> {
                return inStep >= Integer.parseInt(argument);
            }
            case "preview" -> {
                if (inStep == 0) mc.setScreen(new ChatScreen("", false));
                if (inStep == SHOT_SETTLE_TICKS) previewClick = hover(mc, null);
                if (inStep == 135)
                    Screenshot.grab(mc.gameDirectory, argument + "-hover.png", mc.getMainRenderTarget(), 1, m -> {});
                if (inStep == 140 && !mc.screen.mouseClicked(previewClick, false))
                    throw new IllegalStateException("Preview click missed");
                if (inStep == 165)
                    Screenshot.grab(mc.gameDirectory, argument + "-open.png", mc.getMainRenderTarget(), 1, m -> {});
                if (inStep >= 170) {
                    mc.setScreen(null);
                    return true;
                }
                return false;
            }
            case "hover-link" -> {
                if (inStep == 0) mc.setScreen(new ChatScreen("", false));
                if (inStep < SHOT_SETTLE_TICKS) return false;
                previewClick = hover(mc, null);
                return true;
            }
            case "click-link" -> {
                if (!mc.screen.mouseClicked(previewClick, false)) throw new IllegalStateException("Preview click missed");
                return true;
            }
            case "scroll" -> {
                String[] at = argument.split("\\s+");
                mc.screen.mouseScrolled(Double.parseDouble(at[0]), Double.parseDouble(at[1]), 0, Double.parseDouble(at[2]));
                return true;
            }
            case "close-screen" -> {
                mc.setScreen(null);
                return true;
            }
            case "shot", "hover-text" -> {
                boolean tooltip = parsed.word().equals("hover-text");
                if (inStep == 0) mc.setScreen(new ChatScreen("", false));
                if (tooltip && inStep == SHOT_SETTLE_TICKS) hover(mc, parsed.rest().argument());
                int capture = tooltip ? SHOT_SETTLE_TICKS * 2 : SHOT_SETTLE_TICKS;
                if (inStep == capture) {
                    String name = tooltip ? parsed.rest().word() : argument;
                    Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1, message -> {});
                }
                if (inStep >= capture + 5) {
                    mc.setScreen(null);
                    return true;
                }
                return false;
            }
            case "events" -> {
                if (inStep == 0) {
                    try {
                        RigEvents.serve(folder.resolve(argument));
                    } catch (IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                    eventsServed = RigEvents.served();
                    eventsReadAt = -1;
                    if (!RigEvents.refetch()) return true;
                }
                if (eventsReadAt < 0 && RigEvents.served() > eventsServed) eventsReadAt = inStep;
                if (eventsReadAt >= 0) return inStep >= eventsReadAt + 4;
                if (inStep > CONTROL_TIMEOUT.toSeconds() * 20) fail(mc, step, "the mod did not read the events fixture");
                return false;
            }
            case "raid-finish" -> {
                mc.getConnection().handleSystemChat(new ClientboundSystemChatPacket(
                        RigEvents.raidLine(mc.getUser().getName(), argument), false));
                return true;
            }
            case "leaf-event" -> {
                var event = parsed.rest();
                UnlockOverlay.getInstance().enqueue(UnlockPopup.fromEvent(event.word(),
                        JsonParser.parseString(event.argument()).getAsJsonObject()));
                return true;
            }
            case "hud" -> {
                if (inStep == 0) Screenshot.grab(mc.gameDirectory, argument + ".png", mc.getMainRenderTarget(), 1, m -> {});
                return inStep >= 2;
            }
            case "hide-hud" -> {
                PreviewClient.hideHud(mc, argument.equals("on"));
                return true;
            }
            case "hold" -> {
                if (PreviewClient.clockRead()) PreviewClient.holdClock(PreviewClient.nanos());
                return true;
            }
            case "record" -> {
                String[] words = argument.split("\\s+");
                if (inStep == 0) {
                    startClip(mc, words);
                }
                if (clip != null) {
                    if (inStep > Integer.parseInt(words[1]) * 20 + 1_200) throw new IllegalStateException("No frames to record");
                    clip.tick();
                    if (!clip.done()) return false;
                    clip = null;
                    PreviewClient.releaseClock();
                    return true;
                }
                Screenshot.grab(mc.gameDirectory, String.format("clips/%s/%04d.png", words[0], inStep),
                        mc.getMainRenderTarget(), 1, m -> {});
                for (int i = 2; i < words.length; i++) {
                    String[] still = words[i].split("@");
                    if (Integer.parseInt(still[1]) == inStep) {
                        Screenshot.grab(mc.gameDirectory, still[0] + ".png", mc.getMainRenderTarget(), 1, m -> {});
                    }
                }
                return inStep + 1 >= Integer.parseInt(words[1]);
            }
            case "pointer" -> {
                var at = parsed.rest();
                MinecraftUiRenderer.previewPointer = argument.equals("off") ? null
                        : new MinecraftUiRenderer.PreviewPointer(Float.parseFloat(at.word()), Float.parseFloat(at.argument()));
                return true;
            }
            case "look" -> {
                var angles = parsed.rest();
                mc.player.setYRot(Float.parseFloat(angles.word()));
                mc.player.setXRot(Float.parseFloat(angles.argument()));
                return true;
            }
            case "set" -> {
                setSetting(mc, step, parsed.rest());
                return true;
            }
            case "option" -> {
                setOption(mc, step, parsed.rest());
                return true;
            }
            case "clear-chat" -> {
                mc.gui.getChat().clearMessages(false);
                return true;
            }
            case "nickname-samples" -> {
                Style prefix = Style.EMPTY.withFont(WynncraftGuildChatLine.MARKER_FONT);
                var party = Component.empty()
                        .append(Component.literal("\uDAFF\uDFFC\uE005\uDAFF\uDFFF\uE002\uDAFF\uDFFE ")
                                .withStyle(prefix.withColor(0xFFFF55)))
                        .append(nickname("RigObserver", "Red Fox", 0xFFAA00))
                        .append(Component.literal(": Ready?").withColor(0xFFFF55));
                var whisper = Component.empty()
                        .append(Component.literal("\uDAFF\uDFFC\uE007\uDAFF\uDFFF\uE002\uDAFF\uDFFE ")
                                .withStyle(prefix.withColor(0xDDCC99)))
                        .append(nickname("Kablob", "Bee", 0xDDCC99))
                        .append(Component.literal(" \uE003 ").withStyle(prefix.withColor(0xDDCC99)))
                        .append(Component.literal("You: At the bank").withColor(0xDDCC99));
                var local = Component.empty().append(nickname("SeqRig", "Pine Cone", 0xFFFFFF))
                        .append(": Meet by the gate");
                for (Component line : List.of(party, whisper, local)) {
                    mc.getConnection().handleSystemChat(new ClientboundSystemChatPacket(line, false));
                }
                return true;
            }
            case "guild-wrap" -> {
                // Wynncraft pre-wraps long messages. Each explicit break carries its own marker.
                var guild = parsed.rest();
                String[] rows = RigSteps.unescape(guild.argument()).split("\n", -1);
                var line = WynncraftGuildChatLine.of(guild.word(), null, rows[0]).copy();
                for (int i = 1; i < rows.length; i++) {
                    line.append("\n").append(Component.literal(WynncraftGuildChatLine.GUILD_BAR)
                            .withStyle(Style.EMPTY.withFont(WynncraftGuildChatLine.MARKER_FONT)))
                            .append(" " + rows[i]);
                }
                mc.getConnection().handleSystemChat(new ClientboundSystemChatPacket(line, false));
                return true;
            }
            case "bridge-frame" -> {
                ConnectionManager.receivePreviewBridgeFrame(argument);
                return true;
            }
            case "discord" -> {
                return control(mc, step, inStep, "/discord/messages", RigSteps.discordBody(argument));
            }
            case "post" -> {
                return control(mc, step, inStep, argument, "");
            }
            case "party-invite" -> {
                SeqClient.getPartyFinderManager().handlePartyFinderInvite(
                        Long.parseLong(argument), mc.player.getStringUUID(), "rig", null, mc.player.connection);
                return true;
            }
            case "reload" -> {
                if (inStep == 0) {
                    pending = mc.reloadResourcePacks();
                }
                if (pending.isDone() && mc.getOverlay() == null) {
                    return true;
                }
                if (inStep > RELOAD_DEADLINE_TICKS) {
                    fail(mc, step, "timed out");
                }
                return false;
            }
            case "quit" -> {
                mc.stop();
                return true;
            }
            default -> {
                fail(mc, step, "unknown step");
                return true;
            }
        }
    }

    private static Component nickname(String account, String name, int color) {
        return Component.literal(name).withStyle(Style.EMPTY.withItalic(true).withColor(color)
                .withInsertion(account).withHoverEvent(new HoverEvent.ShowText(
                        Component.literal(name + "'s real name is " + account))));
    }

    private void setSetting(Minecraft mc, String step, RigSteps.Step keyAndValue) {
        String key = keyAndValue.word();
        Setting<?> setting = SeqClient.configManager.getSettings().stream()
                .filter(candidate -> (candidate.getCategory() + "." + candidate.getName()).equals(key))
                .findFirst()
                .orElse(null);
        if (setting == null) {
            fail(mc, step, "no setting " + key);
            return;
        }
        JsonElement value = RigSteps.settingValue(keyAndValue.argument());
        if (setting instanceof Setting.ColorSetting
                && Setting.ColorSetting.normalizeHex(keyAndValue.argument()) != null) {
            value = new JsonPrimitive(Setting.ColorSetting.normalizeHex(keyAndValue.argument()));
        }
        setting.deserialize(value);
        if (!RigSteps.accepted(value, setting.serialize())) {
            fail(mc, step, key + " did not take " + value + "; it is " + setting.serialize());
            return;
        }
        SeqClient.LOGGER.info("[Bridge rig] {} = {}", key, setting.serialize());
    }

    private void setOption(Minecraft mc, String step, RigSteps.Step nameAndValue) {
        String value = nameAndValue.argument();
        switch (nameAndValue.word()) {
            case "guiScale" -> {
                if (setOption(mc, step, mc.options.guiScale(), Integer.valueOf(value))) {
                    mc.resizeDisplay();
                }
            }
            case "chatScale" -> setChatOption(mc, step, mc.options.chatScale(), value);
            case "chatWidth" -> setChatOption(mc, step, mc.options.chatWidth(), value);
            case "chatLineSpacing" -> setChatOption(mc, step, mc.options.chatLineSpacing(), value);
            case "chatOpacity" -> setChatOption(mc, step, mc.options.chatOpacity(), value);
            default -> fail(mc, step, "no option " + nameAndValue.word());
        }
    }

    private void setChatOption(Minecraft mc, String step, OptionInstance<Double> option, String value) {
        if (setOption(mc, step, option, Double.valueOf(value))) {
            mc.gui.getChat().rescaleChat();
        }
    }

    private <T> boolean setOption(Minecraft mc, String step, OptionInstance<T> option, T value) {
        option.set(value);
        if (!option.get().equals(value)) {
            fail(mc, step, "the option refused " + value + "; it is " + option.get());
            return false;
        }
        return true;
    }

    private boolean control(Minecraft mc, String step, int inStep, String path, String body) {
        if (inStep == 0) {
            String base = System.getProperty("seq.bridgeRig.control");
            if (base == null || base.isBlank()) {
                fail(mc, step, "no seq.bridgeRig.control: run with -Pbackend_environment=local");
                return false;
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(CONTROL_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            pending = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            return false;
        }
        if (!pending.isDone()) {
            if (inStep > CONTROL_TIMEOUT.toSeconds() * 20 + 20) {
                pending.cancel(true);
                fail(mc, step, "timed out");
            }
            return false;
        }
        HttpResponse<?> response;
        try {
            response = (HttpResponse<?>) pending.get();
        } catch (InterruptedException | ExecutionException exception) {
            fail(mc, step, exception.getCause() == null ? exception.toString() : exception.getCause().toString());
            return false;
        }
        if (response.statusCode() / 100 != 2) {
            fail(mc, step, "HTTP " + response.statusCode() + " " + response.body());
            return false;
        }
        return true;
    }

    private void fail(Minecraft mc, String step, String why) {
        SeqClient.LOGGER.error("[Bridge rig] FAILED: {} at '{}'", why, step);
        next = steps.size();
        mc.stop();
    }
}
