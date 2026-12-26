package com.seqwawa.seq.ui;

import static com.seqwawa.seq.ui.theme.UiColor.*;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.RaidProfileStore;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.net.URI;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;

public final class SequoiaSidebarNavigation {
    static final float WIDTH = MenuSidebar.WIDTH;
    private static final String GITHUB_URL = "https://github.com/SequoiaWynncraft/sequoia-mod";
    private static final List<Destination> STANDARD_DESTINATIONS = List.of(
            Destination.PARTY_FINDER,
            Destination.SETTINGS,
            Destination.ACHIEVEMENTS,
            Destination.CONNECTION,
            Destination.EVENTS,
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
            Destination.EVENTS,
            Destination.INGREDIENTS,
            Destination.MAP,
            Destination.MEMBERS,
            Destination.QUESTS,
            Destination.WAR,
            Destination.GITHUB);

    private static Destination last = Destination.PARTY_FINDER;

    private SequoiaSidebarNavigation() {}

    static List<Destination> destinations() {
        return destinations(warPlannerListed());
    }

    static List<Destination> destinations(boolean warPlannerListed) {
        return warPlannerListed ? WAR_DESTINATIONS : STANDARD_DESTINATIONS;
    }

    static MenuSidebar layout(float height, Destination active, int rows) {
        return MenuSidebar.fit(height, rows, true, active == Destination.SETTINGS && SettingsScreen.princessLeaderboardVisible());
    }

    public static UiBounds button(Destination destination, float height, Destination active) {
        var items = destinations();
        return layout(height, active, items.size()).row(items.indexOf(destination));
    }

    static MenuSidebar render(UiCanvas canvas, Destination active, UiPointer pointer, float headerHeight, boolean preview) {
        var items = destinations();
        var menu = layout(canvas.metrics().height(), active, items.size());
        menu.draw(canvas, headerHeight, preview);
        menu.choose(canvas, items.indexOf(active));
        for (int i = 0; i < items.size(); i++) {
            var item = items.get(i);
            var ink = menu.item(canvas, i, item.label(), item == active, pointer);
            if (item == Destination.GITHUB) {
                var row = menu.row(i);
                UiKit.icon(canvas, UiKit.Icon.EXTERNAL, row.right() - 9, row.centerY(), 10, ink.get(TEXT_MUTED));
            }
        }
        SidebarProfile.render(canvas, menu.profile(), pointer);
        if (!preview) UiMotion.enter(canvas, active, 5, 160);
        return menu;
    }

    static Destination destinationAt(MenuSidebar menu, List<Destination> items, UiPointer pointer) {
        if (menu.profile().contains(pointer)) return Destination.QUESTS;
        int index = menu.rowAt(pointer);
        return index < 0 ? null : items.get(index);
    }

    static boolean click(UiPointer at, float height, Destination active, Screen parent) {
        if (at.x() < 0 || at.x() >= WIDTH) return false;
        var items = destinations();
        var destination = destinationAt(layout(height, active, items.size()), items, at);
        if (destination != null && destination != active) {
            switchTo(destination, destination == Destination.MAP ? SeqClient.mc.screen : parent);
        }
        return true;
    }

    private static boolean warPlannerListed() {
        return !SeqClient.getWarPlannerManager().isRefused();
    }

    public static void resume() {
        SeqClient.mc.execute(() -> switchTo(last == Destination.WAR && !warPlannerListed()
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
            case EVENTS -> SeqClient.mc.setScreen(new EventsScreen(parent));
            case WAR -> {
                if (!warPlannerListed()) return;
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
        EVENTS("Events"),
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
}
