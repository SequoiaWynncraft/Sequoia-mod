package com.seqwawa.seq.ui.widget;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.UiCaret;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

public abstract class SettingWidget<T extends Setting<?>> {
    private static final float PARENT_INDENT_STEP = 14f;
    private static final float LABEL_SIZE = 12;
    private static final float DESCRIPTION_SIZE = 10;
    private static final float LINE_HEIGHT = 14;
    private static final float INPUT_SIZE = 11;
    private static final Map<String, String> DISPLAY_NAME_OVERRIDES = new HashMap<>();
    private static final Map<String, String> TOKEN_REPLACEMENTS = new HashMap<>();

    static {
        DISPLAY_NAME_OVERRIDES.put("auto_connect", "Auto connect to Sequoia backend");
        DISPLAY_NAME_OVERRIDES.put("show_discord_bridge", "Show Discord chat");
        DISPLAY_NAME_OVERRIDES.put("show_discord_ranks", "Show Discord ranks and colors in guild chat");
        DISPLAY_NAME_OVERRIDES.put("show_discord_rank_pills", "Show Discord rank on pills");
        DISPLAY_NAME_OVERRIDES.put("show_chat_insignias", "Show insignias in chat");
        DISPLAY_NAME_OVERRIDES.put("use_per_user_colors", "Use per-user colors");
        DISPLAY_NAME_OVERRIDES.put("color_discord_bridge", "Color Chatbridge with Discord ranks");
        DISPLAY_NAME_OVERRIDES.put("discord_chat_text_color", "Discord message text color");
        DISPLAY_NAME_OVERRIDES.put("in_game_guild_chat_text_color", "In-game guild message text color");
        DISPLAY_NAME_OVERRIDES.put("color_rank_pills", "Color rank pills");
        DISPLAY_NAME_OVERRIDES.put("color_usernames", "Color usernames");
        DISPLAY_NAME_OVERRIDES.put("show_rank_pill_gradients", "Use gradients");
        DISPLAY_NAME_OVERRIDES.put("show_username_gradients", "Use gradients");
        DISPLAY_NAME_OVERRIDES.put("animate_rank_gradients", "Animate gradients");
        DISPLAY_NAME_OVERRIDES.put("animate_username_gradients", "Animate gradients");
        DISPLAY_NAME_OVERRIDES.put("profile_on_shift_click", "Open Sequoia profile on shift-click");
        DISPLAY_NAME_OVERRIDES.put("auto_announce", "Auto announce raids");
        DISPLAY_NAME_OVERRIDES.put("track_guild_wars", "Track guild wars");
        DISPLAY_NAME_OVERRIDES.put("guild_wars", "Wars");
        DISPLAY_NAME_OVERRIDES.put("track_guild_storage", "Track guild storage");
        DISPLAY_NAME_OVERRIDES.put("receive_bomb_share_requests", "Receive bomb share requests");
        DISPLAY_NAME_OVERRIDES.put("guild_storage_emerald_threshold_percent", "Guild storage emerald threshold %");
        DISPLAY_NAME_OVERRIDES.put("guild_storage_aspect_threshold_percent", "Guild storage aspect threshold %");
        DISPLAY_NAME_OVERRIDES.put("check_updates", "Check for updates on startup");
        DISPLAY_NAME_OVERRIDES.put("enable_easter_eggs", "Enable easter eggs");
        DISPLAY_NAME_OVERRIDES.put("startup_video", "Startup video");
        DISPLAY_NAME_OVERRIDES.put("ui", "UI");
        DISPLAY_NAME_OVERRIDES.put("ui_size_percent", "UI size %");
        DISPLAY_NAME_OVERRIDES.put("enable_radiance_visualiser", "Enable Radiance visualiser");
        DISPLAY_NAME_OVERRIDES.put("radiance_marker_color", "Radiance marker color");
        DISPLAY_NAME_OVERRIDES.put("halcyon_ring_color", "Halcyon ring color");
        DISPLAY_NAME_OVERRIDES.put("enable_light_room_visualiser", "Light Range Visualizer in TNA");
        DISPLAY_NAME_OVERRIDES.put("light_room_ring_color", "Light Room ring color");
        DISPLAY_NAME_OVERRIDES.put("leaderboard_badges", "Badges");
        DISPLAY_NAME_OVERRIDES.put("show_raid_badges", "Show raid badges");
        DISPLAY_NAME_OVERRIDES.put("show_insignia_badges", "Show insignia badges");
        DISPLAY_NAME_OVERRIDES.put("show_own_leaderboard_badge", "Show own badges");
        DISPLAY_NAME_OVERRIDES.put("show_party_healthbars", "Show party health bars");
        DISPLAY_NAME_OVERRIDES.put("notify_tracked_world_events", "Notify tracked world events");
        DISPLAY_NAME_OVERRIDES.put("world_events", "World Events");
        DISPLAY_NAME_OVERRIDES.put("economy_resource_alerts_only", "Only filter resource alerts");

        TOKEN_REPLACEMENTS.put("discord", "Discord");
        TOKEN_REPLACEMENTS.put("bridge", "Chat");
        TOKEN_REPLACEMENTS.put("radiance", "Radiance");
        TOKEN_REPLACEMENTS.put("leaderboard", "Leaderboard");
        TOKEN_REPLACEMENTS.put("insignia", "Insignia");
    }

    protected final T setting;
    protected float x;
    protected float y;
    protected float width;
    protected float height;
    private List<String> titleLines = List.of();
    private List<String> descriptionLines = List.of();
    private float measuredWidth = -1;
    private LabelMarks marks;
    private final UiCaret caret = new UiCaret();

    @FunctionalInterface
    public interface LabelMarks {
        void draw(UiCanvas canvas, String text, float x, float y, float size);
    }

    protected SettingWidget(T setting) {
        this.setting = setting;
        height = setting.getDescription() == null ? 28 : 42;
    }

    public float getHeight() {
        return height + extraHeight();
    }

    protected float extraHeight() {
        int baseLines = stacked() || setting.getDescription() == null ? 1 : 2;
        return Math.max(0, titleLines.size() + descriptionLines.size() - baseLines) * LINE_HEIGHT;
    }

    public UiBounds layout(float x, float y, float width) {
        setPosition(x, y, width, height);
        if (width != measuredWidth) {
            measuredWidth = width;
            float available = Math.max(1, labelWidth());
            titleLines = wrap(getDisplayName(), available, LABEL_SIZE);
            descriptionLines = wrap(setting.getDescription(), available, DESCRIPTION_SIZE);
        }
        return new UiBounds(x, y, width, getHeight());
    }

    private static List<String> wrap(String value, float width, float size) {
        if (value == null) return List.of();
        String font = UiRenderer.FONT;
        if (UiRenderer.measureText(value, font, size).width() <= width) return List.of(value);
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : value.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && UiRenderer.measureText(next, font, size).width() > width) {
                lines.add(UiKit.fit(line, width, size, false));
                line = word;
            } else {
                line = next;
            }
        }
        lines.add(UiKit.fit(line, width, size, false));
        return lines;
    }

    public void setPosition(float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public abstract void render(UiCanvas canvas, float mouseX, float mouseY);

    public abstract boolean mouseClicked(float mouseX, float mouseY, int button);

    public boolean mouseReleased(float mouseX, float mouseY, int button) {
        return false;
    }

    public boolean mouseDragged(float mouseX, float mouseY) {
        return false;
    }

    public boolean keyPressed(KeyEvent keyEvent) {
        return false;
    }

    public boolean charTyped(CharacterEvent characterEvent) {
        return false;
    }

    public void onHidden() {}

    public void setMarks(LabelMarks marks) {
        this.marks = marks;
    }

    public Setting<?> getSetting() {
        return setting;
    }

    public String getDisplayName() {
        if (setting.getDisplayName() != null) {
            return setting.getDisplayName();
        }
        return toDisplayName(setting.getName());
    }

    protected boolean prepareEnabledState() {
        boolean enabled = isEnabled();
        if (!enabled) onHidden();
        return enabled;
    }

    protected boolean isEnabled() {
        return setting.isEnabled();
    }

    protected float labelIndent() {
        return setting.getIndentLevel() * PARENT_INDENT_STEP;
    }

    protected float indentedContentX(float margin) {
        return x + margin + labelIndent();
    }

    protected float indentedContentWidth(float margin) {
        return Math.max(1f, width - margin * 2f - labelIndent());
    }

    protected boolean stacked() {
        return false;
    }

    protected float labelWidth() {
        return indentedContentWidth(8);
    }

    protected void drawLabel(UiCanvas canvas, boolean enabled) {
        float left = indentedContentX(8);
        if (labelIndent() > 0) {
            canvas.fillRoundedRect(left - 9, y + 6, 2, getHeight() - 12, 1,
                    color(enabled ? ACCENT_DIVIDER : ACCENT_DISABLED));
        }
        List<String> titles = titleLines.isEmpty()
                ? List.of(UiKit.fit(getDisplayName(), labelWidth(), LABEL_SIZE, false)) : titleLines;
        int lines = titles.size() + descriptionLines.size();
        float center = stacked() ? y + 9 : y + (getHeight() - (lines - 1) * LINE_HEIGHT) / 2;
        for (String title : titles) {
            if (marks != null) marks.draw(canvas, title, left, center, LABEL_SIZE);
            UiKit.label(canvas, title, left, center, LABEL_SIZE, color(enabled ? TEXT_PRIMARY : TEXT_DISABLED),
                    UiCanvas.HorizontalAlign.LEFT, false);
            center += LINE_HEIGHT;
        }
        for (String description : descriptionLines) {
            if (marks != null) marks.draw(canvas, description, left, center, DESCRIPTION_SIZE);
            UiKit.label(canvas, description, left, center, DESCRIPTION_SIZE, color(enabled ? TEXT_MUTED : TEXT_DISABLED),
                    UiCanvas.HorizontalAlign.LEFT, false);
            center += LINE_HEIGHT;
        }
    }

    protected void resetCaret() {
        caret.reset();
    }

    protected void drawInput(UiCanvas canvas, UiBounds box, String text, boolean enabled, boolean editing,
            boolean hovered, boolean invalid, UiCanvas.HorizontalAlign align) {
        UiKit.field(canvas, box, editing, hovered, enabled, invalid);
        boolean empty = !editing && (text == null || text.isEmpty());
        caret.draw(canvas, box, empty ? "…" : text, INPUT_SIZE, color(!enabled || empty ? TEXT_DISABLED : TEXT_PRIMARY),
                align, editing);
    }

    public static String toDisplayName(String rawName) {
        if (rawName == null || rawName.isEmpty()) {
            return "";
        }

        String normalized = rawName.toLowerCase(Locale.ROOT);
        String override = DISPLAY_NAME_OVERRIDES.get(normalized);
        if (override != null) {
            return override;
        }

        String[] parts = rawName.split("[_\\s]+");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }

            String lower = part.toLowerCase(Locale.ROOT);
            String replacement = TOKEN_REPLACEMENTS.get(lower);
            String word = replacement != null
                    ? replacement
                    : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);

            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(word);
        }

        return out.toString();
    }

}
