package com.seqwawa.seq.ui.widget;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.utils.rendering.UiCanvas;

public class BooleanWidget extends SettingWidget<Setting.BooleanSetting> {
    private static final float SWITCH_WIDTH = 30;
    private static final float SWITCH_HEIGHT = 16;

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
        drawSwitch(canvas, row.right() - 8, row.centerY(), setting.getValue(), enabled, row.contains(mouseX, mouseY));
    }

    public static void drawSwitch(UiCanvas canvas, float right, float centerY, boolean on, boolean enabled, boolean hovered) {
        UiBounds box = new UiBounds(right - SWITCH_WIDTH, centerY - SWITCH_HEIGHT / 2, SWITCH_WIDTH, SWITCH_HEIGHT);
        var edge = !enabled ? ACCENT_DIVIDER : hovered ? ACCENT_PRIMARY_HOVER : on ? STATUS_SUCCESS_BORDER : CONTROL_BORDER;
        var fill = color(on ? STATUS_SUCCESS_BACKGROUND : CONTROL_INPUT);
        var ink = enabled ? UiKit.legible(color(on ? STATUS_SUCCESS_BORDER : TEXT_SECONDARY), fill) : color(TEXT_DISABLED);
        UiKit.panel(canvas, box, fill, color(edge));
        UiKit.label(canvas, on ? "On" : "Off", box.centerX(), centerY, 10, ink, UiCanvas.HorizontalAlign.CENTER, false);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isEnabled() || button != 0 || !row().contains(mouseX, mouseY)) return false;
        setting.setValue(!setting.getValue());
        return true;
    }
}
