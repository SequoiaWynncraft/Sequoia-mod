package com.seqwawa.seq.ui.widget;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.ui.UiMotion;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;
import java.util.List;

public class BooleanWidget extends SettingWidget<Setting.BooleanSetting> {
    private static final float SWITCH_WIDTH = 46;
    private static final float SWITCH_HEIGHT = 12;

    public BooleanWidget(Setting.BooleanSetting setting) {
        super(setting);
    }

    @Override
    protected float labelWidth() {
        return indentedContentWidth(8) - SWITCH_WIDTH - 10;
    }

    private UiBounds row() {
        return new UiBounds(x, y, width, getHeight());
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY) {
        boolean enabled = isEnabled();
        drawLabel(canvas, enabled);
        UiBounds row = row();
        drawSwitch(canvas, setting, row.right() - 8, row.centerY(), setting.getValue(), enabled, row.contains(mouseX, mouseY));
    }

    public static void drawSwitch(UiCanvas canvas, Object key, float right, float centerY, boolean on, boolean enabled, boolean hovered) {
        UiBounds track = new UiBounds(right - 22, centerY - SWITCH_HEIGHT / 2, 22, SWITCH_HEIGHT);
        var edge = !enabled ? ACCENT_DIVIDER : hovered ? ACCENT_PRIMARY_HOVER : CONTROL_BORDER;
        var ink = !enabled ? color(TEXT_DISABLED) : UiKit.legible(color(on ? ACCENT_PRIMARY : TEXT_SECONDARY),
                color(hovered ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_BODY));
        Color fill = on && enabled
                ? PixelArt.mix(color(ACCENT_SECONDARY), color(BACKGROUND_BODY_OPAQUE), 0.4f) : color(CONTROL_INPUT);
        float slid = UiMotion.toward(List.of("switch", key), on ? 1 : 0, 150);
        UiKit.panel(canvas, track, UiMotion.tint(List.of("switch fill", key), fill, 150), color(edge));
        UiKit.surface(canvas, new UiBounds(
                canvas.metrics().snap(track.x() + 3 + slid * (track.width() - 14)), track.y() + 2, 8, 8), ink);
        UiKit.label(canvas, on ? "On" : "Off", track.x() - 5, centerY, 10, ink, UiCanvas.HorizontalAlign.RIGHT, false);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isEnabled() || button != 0 || !row().contains(mouseX, mouseY)) return false;
        setting.setValue(!setting.getValue());
        return true;
    }
}
