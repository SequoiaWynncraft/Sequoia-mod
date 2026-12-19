package com.seqwawa.seq.ui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

public class StringWidget extends SettingWidget<Setting.StringSetting> {
    private boolean editing;
    private String editBuffer = "";

    public StringWidget(Setting.StringSetting setting) {
        super(setting);
        height = 42;
    }

    @Override
    protected boolean stacked() {
        return true;
    }

    private UiBounds box() {
        return new UiBounds(indentedContentX(8), y + extraHeight() + 18, indentedContentWidth(8), UiKit.CONTROL_HEIGHT);
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY) {
        boolean enabled = prepareEnabledState();
        drawLabel(canvas, enabled);
        UiBounds box = box();
        drawInput(canvas, box, editing ? editBuffer : setting.getValue(), enabled, editing,
                box.contains(mouseX, mouseY), false, UiCanvas.HorizontalAlign.LEFT);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!prepareEnabledState() || button != 0) return false;
        if (box().contains(mouseX, mouseY)) {
            editing = true;
            editBuffer = setting.getValue() != null ? setting.getValue() : "";
            resetCaret();
            return true;
        }
        if (editing) applyEditBuffer();
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        if (!prepareEnabledState() || !editing) return false;
        switch (keyEvent.key()) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> applyEditBuffer();
            case InputConstants.KEY_ESCAPE -> editing = false;
            case InputConstants.KEY_BACKSPACE -> {
                if (!editBuffer.isEmpty()) {
                    editBuffer = editBuffer.substring(0, editBuffer.offsetByCodePoints(editBuffer.length(), -1));
                }
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent characterEvent) {
        if (!prepareEnabledState() || !editing) return false;
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (typedText != null) {
            editBuffer += typedText;
        }
        return true;
    }

    private void applyEditBuffer() {
        setting.setValue(editBuffer);
        editing = false;
    }

    @Override
    public void onHidden() {
        editing = false;
        editBuffer = setting.getValue() != null ? setting.getValue() : "";
    }
}
