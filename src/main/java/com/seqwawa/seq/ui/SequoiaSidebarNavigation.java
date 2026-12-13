package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.RaidProfileStore;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.net.URI;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;

public final class SequoiaSidebarNavigation {
    static final float WIDTH = 140;
    static final float PADDING = 10;
    static final float BUTTON_HEIGHT = 22;
    static final float BUTTON_SPACING = 6;
    private static final String GITHUB_URL = "https://github.com/SequoiaWynncraft/sequoia-mod";
    private static final List<Destination> STANDARD_DESTINATIONS = List.of(
            Destination.PARTY_FINDER,
            Destination.SETTINGS,
            Destination.ACHIEVEMENTS,
            Destination.CONNECTION,
            Destination.INGREDIENTS,
            Destination.MAP,
            Destination.MEMBERS,
            Destination.QUESTS,
            Destination.GITHUB);
    private static final List<Destination> WAR_DESTINATIONS = List.of(
            Destination.PARTY_FINDER,
            Destination.SETTINGS,
            Destination.ACHIEVEMENTS,
            Destination.CONNECTION,
            Destination.INGREDIENTS,
            Destination.MAP,
            Destination.MEMBERS,
            Destination.QUESTS,
            Destination.WAR,
            Destination.GITHUB);

    private static Destination last = Destination.PARTY_FINDER;

    private SequoiaSidebarNavigation() {}

    static List<Destination> destinations() {
        return destinations(warPlannerAuthorized());
    }

    static List<Destination> destinations(boolean warPlannerAuthorized) {
        return warPlannerAuthorized ? WAR_DESTINATIONS : STANDARD_DESTINATIONS;
    }

    static SidebarLayout sidebarLayout(
            float screenHeight, int rowCount, float buttonHeight, float normalSpacing) {
        return sidebarLayout(screenHeight, rowCount, buttonHeight, normalSpacing, SidebarProfile.reserved(screenHeight));
    }

    static SidebarLayout sidebarLayout(
            float screenHeight, int rowCount, float buttonHeight, float normalSpacing, float reservedBelow) {
        screenHeight = Math.max(0, screenHeight - reservedBelow);
        int rows = Math.max(1, rowCount);
        float startY = 50;
        float compactStartY = 43;
        float bottomMargin = 8;
        float minimumButtonHeight = 10;
        float minimumSpacing = 1;
        float normalBlockHeight = buttonHeight * rows + normalSpacing * (rows - 1);
        if (normalBlockHeight <= screenHeight - startY - bottomMargin) {
            return new SidebarLayout(startY, buttonHeight + normalSpacing, buttonHeight, rows);
        }

        float availableHeight = Math.max(minimumButtonHeight, screenHeight - compactStartY - bottomMargin);
        float fittedButtonHeight = Math.max(
                minimumButtonHeight,
                Math.min(buttonHeight, (availableHeight - minimumSpacing * (rows - 1)) / rows));
        float fittedSpacing = rows == 1
                ? 0
                : Math.max(
                        minimumSpacing,
                        Math.min(normalSpacing, (availableHeight - fittedButtonHeight * rows) / (rows - 1)));
        return new SidebarLayout(compactStartY, fittedButtonHeight + fittedSpacing, fittedButtonHeight, rows);
    }

    static UiBounds buttonBounds(SidebarLayout layout, int row) {
        return new UiBounds(PADDING, layout.buttonY(row), WIDTH - PADDING * 2, layout.buttonHeight());
    }

    static void render(UiCanvas canvas, Destination active, UiPointer pointer, Foot foot) {
        float height = canvas.metrics().height();
        canvas.fillRect(0, 0, WIDTH, height, color(BACKGROUND_SIDEBAR));
        canvas.fillRect(WIDTH - 1, 0, 1, height, color(ACCENT_DIVIDER));
        SequoiaUiStyle.drawSidebarTitle(canvas);
        var destinations = destinations();
        var layout = sidebarLayout(height, destinations.size(), BUTTON_HEIGHT, BUTTON_SPACING, foot.reserved());
        for (int row = 0; row < destinations.size(); row++) {
            var destination = destinations.get(row);
            UiBounds button = buttonBounds(layout, row);
            boolean selected = destination == active;
            boolean hovered = button.contains(pointer);
            if (selected || hovered)
                UiKit.panel(canvas, button, SequoiaUiStyle.sidebarButtonColor(selected, hovered),
                        color(selected ? ACCENT_SECONDARY : ACCENT_DIVIDER));
            float size = Math.min(11.5f, button.height() - 2);
            UiKit.label(canvas, destination.label(), button.x() + 11, button.centerY(), size,
                    color(selected ? ACCENT_PRIMARY_HOVER : hovered ? TEXT_PRIMARY : TEXT_SECONDARY),
                    UiCanvas.HorizontalAlign.LEFT, selected);
            if (destination == Destination.GITHUB)
                UiKit.icon(canvas, UiKit.Icon.EXTERNAL, button.right() - 10, button.centerY(), 10, color(TEXT_MUTED));
        }
        if (foot.profile()) SidebarProfile.render(canvas, height, pointer.x(), pointer.y());
    }

    static Destination destinationAt(float mouseX, float mouseY, float height, boolean authorized, float reserved) {
        var destinations = destinations(authorized);
        var layout = sidebarLayout(height, destinations.size(), BUTTON_HEIGHT, BUTTON_SPACING, reserved);
        for (int row = 0; row < destinations.size(); row++) {
            if (buttonBounds(layout, row).contains(mouseX, mouseY)) return destinations.get(row);
        }
        return null;
    }

    static boolean press(UiPointer at, float height, Destination active, Screen parent, Foot foot) {
        var destination = foot.profile() && SidebarProfile.contains(at.x(), at.y(), height)
                ? Destination.QUESTS
                : destinationAt(at.x(), at.y(), height, warPlannerAuthorized(), foot.reserved());
        if (destination == null) return false;
        if (destination != active) {
            switchTo(destination, destination == Destination.MAP ? SeqClient.mc.screen : parent);
        }
        return true;
    }

    static boolean click(UiPointer at, float height, Destination active, Screen parent) {
        if (at.x() < 0 || at.x() >= WIDTH) return false;
        press(at, height, active, parent, Foot.profileCard(height));
        return true;
    }

    private static boolean warPlannerAuthorized() {
        return SeqClient.getWarPlannerManager() != null && SeqClient.getWarPlannerManager().isAuthorized();
    }

    public static void resume() {
        SeqClient.mc.execute(() -> switchTo(last == Destination.WAR && !warPlannerAuthorized()
                ? Destination.PARTY_FINDER : last, null));
    }

    public static void open(Destination destination) {
        SeqClient.mc.execute(() -> switchTo(destination, null));
    }

    private static void switchTo(Destination destination, Screen parent) {
        switch (destination) {
            case GITHUB -> {
                openGithub();
                return;
            }
            case MAP -> {
                SeqClient.mc.setScreen(new WorldMapScreen(parent));
                return;
            }
            case PARTY_FINDER -> SeqClient.mc.setScreen(new PartyFinderScreen(parent));
            case CONNECTION -> SeqClient.mc.setScreen(new ConnectionScreen(parent));
            case SETTINGS -> SeqClient.mc.setScreen(new SettingsScreen(parent));
            case INGREDIENTS -> SeqClient.mc.setScreen(new IngredientGuideScreen(parent));
            case ACHIEVEMENTS -> SeqClient.mc.setScreen(new AchievementsScreen(parent));
            case QUESTS -> SeqClient.mc.setScreen(new QuestBoardScreen(parent));
            case WAR -> {
                if (!warPlannerAuthorized()) return;
                var screen = new WarPlannerScreen(parent);
                SeqClient.mc.setScreen(screen);
                screen.refreshPlanner();
            }
            case MEMBERS -> {
                var store = RaidProfileStore.getInstance();
                if (store.hasLoadedProfiles() && store.needsSetup()) {
                    SeqClient.mc.setScreen(new RaidProfileSetupScreen(parent, true));
                    return;
                }
                SeqClient.mc.setScreen(new GuildMembersScreen(parent));
            }
        }
        last = destination;
    }

    private static void openGithub() {
        try {
            java.awt.Desktop.getDesktop().browse(URI.create(GITHUB_URL));
        } catch (Exception ignored) {
        }
    }

    public enum Destination {
        PARTY_FINDER("Party Finder"),
        WAR("War Planner"),
        CONNECTION("Connection"),
        ACHIEVEMENTS("Achievements"),
        SETTINGS("Settings"),
        MAP("Map"),
        MEMBERS("Player List"),
        QUESTS("Quests"),
        INGREDIENTS("Ingredients"),
        GITHUB("GitHub");

        private final String label;

        Destination(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    record Foot(float reserved, boolean profile) {
        static Foot profileCard(float screenHeight) {
            return new Foot(SidebarProfile.reserved(screenHeight), true);
        }
    }

    record SidebarLayout(float startY, float rowStep, float buttonHeight, int rowCount) {
        float buttonY(int row) {
            return startY + rowStep * row;
        }

        float bottom() {
            return buttonY(rowCount - 1) + buttonHeight;
        }
    }
}
