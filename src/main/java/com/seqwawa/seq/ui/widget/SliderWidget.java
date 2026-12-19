package com.seqwawa.seq.ui.widget;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.config.Setting.NumericSetting;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.util.Locale;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

public final class SliderWidget extends SettingWidget<NumericSetting<?>> {
    private static final float SLIDER_HEIGHT = 8;
    private static final float KNOB_RADIUS = 5;
    private static final float TEXT_BOX_WIDTH = 50;
    private static final float TEXT_BOX_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float CONTROL_GAP = 8;
    private static final float MAX_CONTROL_WIDTH = 240;

    private enum Interaction { IDLE, DRAGGING, EDITING }

    private Interaction interaction = Interaction.IDLE;
    private String editBuffer = "";
    private final String displayName;

    public SliderWidget(NumericSetting<?> setting) {
        this(setting, null);
    }

    public SliderWidget(NumericSetting<?> setting, String displayName) {
        super(setting);
        this.displayName = displayName;
    }

    @Override
    protected String getDisplayName() {
        return displayName != null ? displayName : super.getDisplayName();
    }

    private static String formatValue(Number value) {
        return value instanceof Integer ? value.toString() : String.format(Locale.ROOT, "%.2f", value.doubleValue());
    }

    @Override
    protected float labelWidth() {
        return layout().slider().x() - KNOB_RADIUS - CONTROL_GAP - indentedContentX(8);
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY) {
        boolean enabled = prepareEnabledState();
        boolean editing = interaction == Interaction.EDITING;
        SliderLayout layout = layout();
        UiBounds slider = layout.slider();
        UiBounds box = layout.textBox();
        drawLabel(canvas, enabled);

        float trackY = slider.centerY() - 2;
        float fill = slider.width() * setting.sliderPosition();
        boolean active = interaction == Interaction.DRAGGING || layout.hitArea().contains(mouseX, mouseY);
        canvas.fillRoundedRect(slider.x(), trackY, slider.width(), 4, 2, color(CONTROL_INPUT_SECONDARY));
        if (enabled && fill > 0) {
            canvas.fillRoundedRect(slider.x(), trackY, fill, 4, 2, color(ACCENT_PRIMARY));
        }
        canvas.fillCircle(slider.x() + fill, slider.centerY(), KNOB_RADIUS,
                color(!enabled ? TEXT_DISABLED : active ? ACCENT_PRIMARY_HOVER : TEXT_PRIMARY));
        drawInput(canvas, box, editing ? editBuffer : formatValue(setting.getValue()), enabled, editing,
                box.contains(mouseX, mouseY), false, UiCanvas.HorizontalAlign.CENTER);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!prepareEnabledState() || button != 0) return false;

        SliderLayout layout = layout();
        if (layout.textBox().contains(mouseX, mouseY)) {
            interaction = Interaction.EDITING;
            editBuffer = formatValue(setting.getValue());
            resetCaret();
            return true;
        }

        if (layout.hitArea().contains(mouseX, mouseY)) {
            interaction = Interaction.DRAGGING;
            updateValueFromMouse(mouseX, layout.slider());
            return true;
        }

        if (interaction == Interaction.EDITING) applyEditBuffer();
        return false;
    }

    @Override
    public boolean mouseReleased(float mouseX, float mouseY, int button) {
        if (!prepareEnabledState() || interaction != Interaction.DRAGGING) return false;
        interaction = Interaction.IDLE;
        return true;
    }

    @Override
    public boolean mouseDragged(float mouseX, float mouseY) {
        if (!prepareEnabledState() || interaction != Interaction.DRAGGING) return false;
        updateValueFromMouse(mouseX, layout().slider());
        return true;
    }

    private record SliderLayout(UiBounds slider, UiBounds textBox) {
        UiBounds hitArea() {
            return slider.inset(-KNOB_RADIUS, -KNOB_RADIUS);
        }
    }

    private SliderLayout layout() {
        float available = indentedContentWidth(8);
        float controlWidth = Math.min(MAX_CONTROL_WIDTH, available * .52f);
        float valueWidth = Math.min(TEXT_BOX_WIDTH, controlWidth * .4f);
        float right = indentedContentX(8) + available;
        float sliderX = right - controlWidth + KNOB_RADIUS;
        float sliderWidth = Math.max(1, controlWidth - valueWidth - CONTROL_GAP - KNOB_RADIUS * 2);
        float centerY = y + getHeight() / 2f;
        float boxHeight = Math.min(height, TEXT_BOX_HEIGHT);
        return new SliderLayout(
                new UiBounds(sliderX, centerY - SLIDER_HEIGHT / 2f, sliderWidth, SLIDER_HEIGHT),
                new UiBounds(right - valueWidth, centerY - boxHeight / 2f, valueWidth, boxHeight));
    }

    private void updateValueFromMouse(float mouseX, UiBounds slider) {
        setting.setFromSlider((mouseX - slider.x()) / slider.width());
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        if (!prepareEnabledState() || interaction != Interaction.EDITING) return false;
        switch (keyEvent.key()) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> applyEditBuffer();
            case InputConstants.KEY_ESCAPE -> interaction = Interaction.IDLE;
            case InputConstants.KEY_BACKSPACE -> {
                if (!editBuffer.isEmpty()) editBuffer = editBuffer.substring(0, editBuffer.length() - 1);
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent characterEvent) {
        if (!prepareEnabledState() || interaction != Interaction.EDITING) return false;
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (typedText != null && typedText.length() == 1) {
            char character = typedText.charAt(0);
            if (character >= '0' && character <= '9' || character == '.' || character == ',') {
                editBuffer += character == ',' ? '.' : character;
            } else if (character == '-' && editBuffer.isEmpty()) {
                editBuffer += character;
            }
        }
        return true;
    }

    private void applyEditBuffer() {
        try {
            setting.setFromText(Double.parseDouble(editBuffer));
        } catch (NumberFormatException ignored) {
        }
        interaction = Interaction.IDLE;
    }

    @Override
    public void onHidden() {
        interaction = Interaction.IDLE;
        editBuffer = "";
    }
}
