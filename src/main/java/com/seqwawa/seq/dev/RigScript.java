package com.seqwawa.seq.dev;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.ui.UpdatePromptScreen;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Plays a chat bridge rig script unattended ({@code -Pbridge_rig_script=FILE}): it opens the rig's
 * singleplayer world, creating it the first time, then runs the file's steps one at a time, one
 * per line, ignoring blank lines and {@code #} comments.
 *
 * <ul>
 *   <li>{@code /command args}: runs a command as if typed, such as {@code /seq connect} or
 *       {@code /seqrig guild Kablob hello}.
 *   <li>{@code wait-connected SECONDS}: waits until the mod is signed in to the backend and connected.
 *   <li>{@code sleep TICKS}: waits that many ticks (20 a second).
 *   <li>{@code shot NAME}: opens chat, so every recent line shows, and saves
 *       {@code run/screenshots/NAME.png}.
 *   <li>{@code preview NAME}: hover and click the newest media link, saving both views.
 *   <li>{@code set KEY VALUE}: sets a Sequoia setting by its config key, such as
 *       {@code set chat.show_discord_ranks false}.
 *   <li>{@code option NAME VALUE}: sets a Minecraft option live: {@code guiScale}, {@code chatScale},
 *       {@code chatWidth}, {@code chatLineSpacing} or {@code chatOpacity}.
 *   <li>{@code clear-chat}: clears the chat box, keeping sent-message history.
 *   <li>{@code discord AUTHOR TEXT}: the backend rig posts TEXT from Discord as AUTHOR; {@code \n} in
 *       TEXT is a newline.
 *   <li>{@code post PATH}: an empty POST to the backend rig's control port, such as
 *       {@code post /discord/sample}.
 *   <li>{@code reload}: reloads the resource packs, as F3+T does, and waits for the reload.
 *   <li>{@code quit}: stops the game.
 * </ul>
 *
 * A step that fails or times out, or a world that has not opened within five minutes, stops the game
 * after logging {@code [Bridge rig] FAILED}.
 */
final class RigScript {

    static final String WORLD = "sequoia-bridge-rig";

    private static final long SEED = 4_247_016_918_311L;
    private static final int SHOT_SETTLE_TICKS = 15;
    /** Five minutes for the game to start and open the world; past it the run fails. */
    private static final int WORLD_DEADLINE_TICKS = 5 * 60 * 20;
    /** Ten seconds for the backend rig to answer a control call. */
    private static final Duration CONTROL_TIMEOUT = Duration.ofSeconds(10);
    /** Two minutes for a resource pack reload. */
    private static final int RELOAD_DEADLINE_TICKS = 2 * 60 * 20;

    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(CONTROL_TIMEOUT).build();

    private final List<String> steps;
    private MouseButtonEvent previewClick;
    private int next;
    private int ticks;
    /** Ticks the current step has run before this one: 0 on its first. */
    private int inStep;
    private boolean worldRequested;
    private boolean inWorld;
    /** The current step's control call or resource reload, while it runs. */
    private CompletableFuture<?> pending;

    private RigScript(List<String> steps) {
        this.steps = steps;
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
        RigScript script = new RigScript(steps);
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
            return; // the step failed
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
        // A new run folder opens the accessibility onboarding first; close it as Esc would.
        if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
            onboarding.onClose();
            return;
        }
        // A newer release's prompt: back to the title screen, without ignoring the release as Esc would.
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
                LevelSettings settings = new LevelSettings(
                        "Sequoia bridge rig",
                        GameType.CREATIVE,
                        false,
                        Difficulty.PEACEFUL,
                        true,
                        new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()),
                        WorldDataConfiguration.DEFAULT);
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

    /** Use chat's own hit test. A headless Wayland display cannot warp a hardware pointer. */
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
                var click = new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0));
                mc.setScreen(new ChatScreen("", false) {
                    @Override
                    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                        super.render(graphics, mouseX, mouseY, delta);
                        graphics.renderComponentHoverEffect(mc.font, style, (int) click.x(), (int) click.y());
                    }
                });
                return click;
            }
        }
        throw new IllegalStateException(tooltip == null ? "No visible image link" : "No tooltip matching " + tooltip);
    }

    /** Runs one tick of {@code step}; true once it is done. */
    private boolean run(Minecraft mc, String step, int inStep) {
        if (step.startsWith("/")) {
            mc.getConnection().sendCommand(step.substring(1));
            return true;
        }
        RigSteps.Step parsed = RigSteps.Step.parse(step);
        String argument = parsed.argument();
        switch (parsed.word()) {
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
                // The party finder's own invite notice, with its join and deny pills, as if the
                // backend had sent the player an invite to listing ARGUMENT from themselves.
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

    private void setSetting(Minecraft mc, String step, RigSteps.Step keyAndValue) {
        String key = keyAndValue.word();
        Setting<?> setting = SeqClient.getConfigManager().getSettings().stream()
                .filter(candidate -> (candidate.getCategory() + "." + candidate.getName()).equals(key))
                .findFirst()
                .orElse(null);
        if (setting == null) {
            fail(mc, step, "no setting " + key);
            return;
        }
        JsonElement value = RigSteps.settingValue(keyAndValue.argument());
        // A colour saves as #RRGGBB whatever form it was given in, so compare it in that form.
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

    /**
     * POSTs {@code body} to the backend rig's control port, without blocking the render thread:
     * the first tick sends, later ticks poll. Done on a 2xx answer; anything else fails the run.
     */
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
