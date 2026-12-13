package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.model.war.WarCompositionRole;
import com.seqwawa.seq.model.war.WarPlannerSnapshot;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.Team;

import com.seqwawa.seq.model.war.WarPlannerSnapshot.RosterMember;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.util.List;
import java.util.Locale;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.AssetManager;
import java.awt.Color;

final class WarPlannerDialogUi {
    static final float PADDING = 12;
    static final float BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;
    static final float TEAM_EDITOR_SEARCH_HEIGHT = UiKit.CONTROL_HEIGHT;
    static final float TEAM_EDITOR_SEARCH_OFFSET = 90;
    static final float TEAM_EDITOR_LIST_OFFSET = 118;
    static final int TEAM_EDITOR_SEARCH_MAX_LENGTH = 64;
    private static final float COMPOSITION_ICON_SIZE = 12;
    private static final float COMPOSITION_ICON_GAP = 3;

    private WarPlannerDialogUi() {}

    static int backgroundOpacityPercent() {
        return SeqClient.warPlannerBackgroundOpacitySetting == null
                ? 100
                : SeqClient.warPlannerBackgroundOpacitySetting.getValue();
    }

    static Color plannerBackground(Color source) {
        int alpha = opacityAlpha(source.getAlpha(), backgroundOpacityPercent());
        return new Color(source.getRed(), source.getGreen(), source.getBlue(), alpha);
    }

    static int opacityAlpha(int sourceAlpha, int opacityPercent) {
        return Math.round(Math.max(0, Math.min(255, sourceAlpha))
                * Math.max(0, Math.min(100, opacityPercent))
                / 100f);
    }

    static boolean shouldBlurBackground(int opacityPercent) {
        return opacityPercent >= 100;
    }

    static void button(UiCanvas canvas, float mx, float my, UiBounds bounds,
            String label, boolean danger, boolean disabled) {
        button(canvas, mx, my, bounds, label, danger ? UiKit.Tone.DANGER : UiKit.Tone.SECONDARY, disabled);
    }

    static void button(UiCanvas canvas, float mx, float my, UiBounds bounds,
            String label, UiKit.Tone tone, boolean disabled) {
        UiKit.action(canvas, bounds, label, !disabled && bounds.contains(mx, my),
                disabled ? UiKit.Tone.DISABLED : tone);
    }

    static void iconButton(UiCanvas canvas, float mx, float my, UiBounds bounds, UiKit.Icon icon, boolean disabled) {
        button(canvas, mx, my, bounds, "", UiKit.Tone.SECONDARY, disabled);
        UiKit.icon(canvas, icon, bounds.centerX(), bounds.centerY(), 12, color(disabled ? TEXT_DISABLED : TEXT_PRIMARY));
    }

    static void inputText(UiCanvas canvas, UiBounds area, String value, float size, Color ink, boolean editing) {
        float width = editing && !value.isEmpty() ? UiRenderer.measureText(value, UiRenderer.FONT, size).width() : 0;
        float start = editing ? Math.min(area.x(), area.right() - width - 2) : area.x();
        canvas.save();
        canvas.scissor(area.x(), area.y(), area.width(), area.height());
        text(canvas, value, start, area.centerY(), size, ink, false);
        if (editing && (monotonicMillis() / 500) % 2 == 0) {
            canvas.fillRect(start + width + 1, area.centerY() - size / 2, 1, size, color(ACCENT_PRIMARY));
        }
        canvas.restore();
    }

    static String rosterSearchText(RosterMember member) {
        return String.join(
                        "\n",
                        member.displayName(),
                        member.minecraftUsername() == null ? "" : member.minecraftUsername(),
                        member.discordUsername() == null ? "" : member.discordUsername(),
                        member.playerUuid() == null ? "" : member.playerUuid())
                .toLowerCase(Locale.ROOT);
    }

    static float renderCompositionIcons(
            UiCanvas canvas, List<WarCompositionRole> compositionRoles, float x, float y) {
        float nextX = x;
        for (WarCompositionRole role : WarCompositionRole.ordered(compositionRoles)) {
            UiImage asset = AssetManager.get(role.assetKey());
            if (asset != null) {
                canvas.drawImage(asset, nextX, y, COMPOSITION_ICON_SIZE, COMPOSITION_ICON_SIZE, 1f);
            } else {
                canvas.fillRect(nextX, y, COMPOSITION_ICON_SIZE, COMPOSITION_ICON_SIZE,
                        color(CONTROL_INPUT));
                text(canvas, role.name().substring(0, 1), nextX + COMPOSITION_ICON_SIZE / 2,
                        y + COMPOSITION_ICON_SIZE / 2, 8, color(TEXT_SECONDARY), true);
            }
            nextX += COMPOSITION_ICON_SIZE + COMPOSITION_ICON_GAP;
        }
        return nextX;
    }

    static int availableCharacters(float left, float right, float fontSize, int maximum) {
        float approximateCharacterWidth = fontSize * .55f;
        return Math.max(1, Math.min(maximum, (int) ((right - left) / approximateCharacterWidth)));
    }

    static boolean samePlayer(String left, String right) {
        return left != null && right != null && left.equalsIgnoreCase(right);
    }

    static int clampRows(int value, int size) {
        return Math.max(0, Math.min(value, Math.max(0, size - 1)));
    }

    static String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 1)) + "…";
    }

    static void text(UiCanvas canvas, String value, float x, float y, float size, Color textColor, boolean centered) {
        text(canvas, value, x, y, size, textColor,
                centered ? UiCanvas.HorizontalAlign.CENTER : UiCanvas.HorizontalAlign.LEFT);
    }

    static void text(
            UiCanvas canvas,
            String value,
            float x,
            float y,
            float size,
            Color textColor,
            UiCanvas.HorizontalAlign alignment) {
        UiKit.label(canvas, value == null ? "" : value, x, y, size, textColor, alignment, false);
    }

    static long monotonicMillis() {
        return System.nanoTime() / 1_000_000L;
    }

    static String teamName(WarPlannerSnapshot snapshot, Long id) {
        Team team = snapshot.team(id);
        return team == null ? "Team #" + id : team.name();
    }

    static Color parseColor(String value, Color fallback) {
        try {
            return Color.decode(value == null ? "" : value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
