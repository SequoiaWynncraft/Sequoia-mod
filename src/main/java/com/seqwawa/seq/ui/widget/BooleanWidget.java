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
        var track = !enabled ? ACCENT_DISABLED : on ? (hovered ? ACCENT_PRIMARY_HOVER : ACCENT_PRIMARY)
                : hovered ? ACCENT_SECONDARY : CONTROL_INPUT_SECONDARY;
        UiKit.panel(canvas, box, color(CONTROL_INPUT), color(track));
        float left = on ? right - SWITCH_HEIGHT + 2 : box.x() + 2;
        UiKit.surface(canvas, new UiBounds(left, box.y() + 2, SWITCH_HEIGHT - 4, SWITCH_HEIGHT - 4),
                color(!enabled ? TEXT_DISABLED : on ? track : TEXT_MUTED));
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isEnabled() || button != 0 || !row().contains(mouseX, mouseY)) return false;
        setting.setValue(!setting.getValue());
        return true;
    }
}
