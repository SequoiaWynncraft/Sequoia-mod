package com.seqwawa.seq.dev;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.ui.UpdatePromptScreen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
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
 *   <li>{@code quit}: stops the game.
 * </ul>
 *
 * A step that times out, or a world that has not opened within five minutes, stops the game after
 * logging {@code [Bridge rig] FAILED}.
 */
final class RigScript {

    static final String WORLD = "sequoia-bridge-rig";

    private static final long SEED = 4_247_016_918_311L;
    private static final int SHOT_SETTLE_TICKS = 15;
    /** Five minutes for the game to start and open the world; past it the run fails. */
    private static final int WORLD_DEADLINE_TICKS = 5 * 60 * 20;

    private final List<String> steps;
    private int next;
    private int ticks;
    /** Ticks the current step has run before this one: 0 on its first. */
    private int inStep;
    private boolean worldRequested;
    private boolean inWorld;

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
                fail(mc, "opening world " + WORLD + " (screen: " + mc.screen + ")");
                return;
            }
            enterWorld(mc);
            return;
        }
        if (next >= steps.size()) {
            return;
        }
        String step = steps.get(next);
        if (run(mc, step, inStep)) {
            SeqClient.LOGGER.info("[Bridge rig] Done: {}", step);
            next++;
            inStep = 0;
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

    /** Runs one tick of {@code step}; true once it is done. */
    private boolean run(Minecraft mc, String step, int inStep) {
        if (step.startsWith("/")) {
            mc.getConnection().sendCommand(step.substring(1));
            return true;
        }
        String[] words = step.split("\\s+", 2);
        String argument = words.length > 1 ? words[1] : "";
        switch (words[0]) {
            case "wait-connected" -> {
                if (ConnectionManager.isConnected()) {
                    return true;
                }
                if (inStep > Integer.parseInt(argument) * 20) {
                    fail(mc, step);
                }
                return false;
            }
            case "sleep" -> {
                return inStep >= Integer.parseInt(argument);
            }
            case "shot" -> {
                if (inStep == 0) {
                    mc.setScreen(new ChatScreen("", false));
                }
                if (inStep == SHOT_SETTLE_TICKS) {
                    Screenshot.grab(mc.gameDirectory, argument + ".png", mc.getMainRenderTarget(), 1, message -> {});
                }
                if (inStep >= SHOT_SETTLE_TICKS + 5) {
                    mc.setScreen(null);
                    return true;
                }
                return false;
            }
            case "quit" -> {
                mc.stop();
                return true;
            }
            default -> {
                SeqClient.LOGGER.error("[Bridge rig] FAILED: unknown step '{}'", step);
                mc.stop();
                return true;
            }
        }
    }

    private void fail(Minecraft mc, String step) {
        SeqClient.LOGGER.error("[Bridge rig] FAILED: timed out at '{}'", step);
        next = steps.size();
        mc.stop();
    }
}
