package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.SettingsSearch.Text;
import com.seqwawa.seq.ui.widget.BooleanWidget;
import com.seqwawa.seq.ui.widget.SettingWidget;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SettingsSearchTest {
    private static final Setting.BooleanSetting COUNTER_SETTING = EventCounterHudRenderer.createEnabledSetting();
    private static final Text COUNTER = new Text(COUNTER_SETTING.getDisplayName(), null, "Events",
            COUNTER_SETTING.getDescription(), COUNTER_SETTING.getName());
    private static final List<Text> SETTINGS = List.of(
            new Text("Auto connect to Sequoia backend", null, "Network", null, "auto_connect"),
            new Text("Show image and GIF previews", "Discord chat", "Chat",
                    "Hover or click to load a preview. The media host sees your IP address when it loads.",
                    "show_image_previews"),
            new Text("Style Discord messages like guild chat", "Discord chat", "Chat",
                    "Use rank badges, Discord colors and the guild-chat message style.", "color_discord_bridge"),
            new Text("Show Discord ranks and colors", "Discord ranks", "Chat",
                    "Show Sequoia Discord ranks in guild chat and member colors in supported chat channels.",
                    "show_discord_ranks"),
            new Text("Startup video", null, "UI", null, "startup_video"),
            new Text("Show guild tags in private messages", "Private messages", "Chat",
                    "Show the other player's guild tag before their name in /msg conversations.",
                    "show_private_message_guild_tags"),
            new Text("Announce your new badges in guild chat", "Achievements", "Chat",
                    "Send a /g message as you when you earn a badge or raid tier.", "announce_badges_in_guild_chat"),
            new Text("Color rank pills", "Rank pills", "Chat",
                    "Use each member's Discord role color on their rank pill.", "color_rank_pills"),
            new Text("Animate gradients", "Rank pills", "Chat",
                    "Move gradient colors across rank pills while chat is rendered.", "animate_rank_gradients"),
            new Text("Show Sequoia ranks on nametags", null, "Nametags",
                    "Show a member's Sequoia rank and colors above their head.", "show_nametag_ranks"),
            new Text("Show party health bars", null, "Raids", null, "show_party_healthbars"),
            new Text("Queue HUD text size", "War queue HUD", "Wars",
                    "Adjust the territory queue text shown at the top right of the game HUD.", "queue_hud_text_size"),
            new Text("Auto-waypoint my next war", "War queue HUD", "Wars",
                    "Show a waypoint at the territory of your soonest war queue.", "queue_auto_waypoint"),
            COUNTER,
            new Text("Theme", null, "UI", null, "theme"),
            new Text("UI size %", null, "UI", null, "ui_size_percent"));

    private static SettingsSearch<Text> search(String query) {
        return new SettingsSearch<>(query, SETTINGS, text -> text);
    }

    @ParameterizedTest
    @CsvSource({
        "pills color, Color rank pills",
        "rank color pill, Color rank pills",
        "color rank, Color rank pills",
        "gradeints, Animate gradients",
        "nmaetag, Show Sequoia ranks on nametags",
        "name tag, Show Sequoia ranks on nametags",
        "waypiont, Auto-waypoint my next war",
        "autowaypoint, Auto-waypoint my next war",
        "healthbar, Show party health bars",
        "hp bars, Show party health bars",
        "turn off photos, Show image and GIF previews",
        "screenshot, Show image and GIF previews",
        "stop achievement message, Announce your new badges in guild chat",
        "/g badge, Announce your new badges in guild chat",
        "whisper, Show guild tags in private messages",
        "hud bigger, Queue HUD text size",
        "skin, Theme",
        "event counter, Show an event counter",
        "event hud, Show an event counter",
        "event box, Show an event counter",
        "login, Auto connect to Sequoia backend",
        "ui, UI size %"
    })
    void findsWhatPlayersMean(String query, String title) {
        var search = search(query);
        assertFalse(search.matches().isEmpty(), query);
        assertEquals(title, search.matches().getFirst().title(), query);
        assertFalse(search.closest(), query);
    }

    @Test
    void aWordSpelledRightNeverMatchesLookalikes() {
        assertTrue(search("rank").matches().stream()
                .allMatch(text -> (text.title() + text.description() + text.key()).toLowerCase().contains("rank")));
    }

    @Test
    void photosAreNotVideos() {
        assertTrue(search("photos").matches().stream().noneMatch(text -> text.title().contains("video")));
    }

    @Test
    void anUnknownWordStillLeadsToTheClosestSettings() {
        var search = search("waypoint sandwich");
        assertTrue(search.closest());
        assertEquals("Auto-waypoint my next war", search.matches().getFirst().title());
        assertEquals(List.of(), search("xyzzy").matches());
    }

    @Test
    void marksCoverTheMatchedLettersOrTheWholeRelatedWord() {
        assertEquals(List.of("Color", "pill"), marked("color pill", "Color rank pills"));
        assertEquals(List.of("gradients"), marked("gradeints", "Animate gradients"));
        assertEquals(List.of("image", "GIF"), marked("photo", "Show image and GIF previews"));
    }

    private static List<String> marked(String query, String text) {
        return search(query).marks(text).stream().map(mark -> text.substring(mark.start(), mark.end())).toList();
    }

    @Test
    void aControlThatIsOffBringsTheSettingThatTurnsItOn() {
        var parent = new Setting.BooleanSetting("parent", "chat", false);
        var child = new Setting.BooleanSetting("child", "chat", true);
        var other = new Setting.BooleanSetting("other", "chat", true);
        child.setParentSetting(parent);
        SettingWidget<?> first = new BooleanWidget(parent), second = new BooleanWidget(child), third = new BooleanWidget(other);
        Map<Setting<?>, SettingWidget<?>> all = new LinkedHashMap<>();
        for (var widget : List.of(first, second, third)) all.put(widget.getSetting(), widget);
        List<SettingWidget<?>> ranked = List.of(third, second);
        var ordered = new LinkedHashSet<SettingWidget<?>>();
        for (var widget : ranked) SettingsScreen.place(widget, ranked, all, ordered);
        assertEquals(List.of(third, first, second), List.copyOf(ordered));
        parent.setValue(true);
        ordered.clear();
        for (var widget : ranked) SettingsScreen.place(widget, ranked, all, ordered);
        assertEquals(List.of(third, second), List.copyOf(ordered));
    }
}
