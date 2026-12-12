package com.seqwawa.seq.ui.widget;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.config.Setting.NumericSetting;
import com.seqwawa.seq.ui.DropdownMenu;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.Locale;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

public final class SliderWidget extends SettingWidget<NumericSetting<?>> {
    private static final float SLIDER_HEIGHT = 8;
    private static final float KNOB_RADIUS = 4;
    private static final float FONT_SIZE = 12;
    private static final float TEXT_BOX_WIDTH = 50;
    private static final float TEXT_BOX_HEIGHT = 18;
    private static final float CONTROL_GAP = 8;
    private static final float MAX_CONTROL_WIDTH = 240;

    private enum Interaction { IDLE, DRAGGING, EDITING }

    private Interaction interaction = Interaction.IDLE;
    private String editBuffer = "";
    private int cursorBlink;
    private final String displayName;

    public SliderWidget(NumericSetting<?> setting) {
        this(setting, null);
    }

    public SliderWidget(NumericSetting<?> setting, String displayName) {
        super(setting);
        this.displayName = displayName;
        height = 28;
    }

    @Override
    protected String getDisplayName() {
        return displayName != null ? displayName : super.getDisplayName();
    }

    private static String formatValue(Number value) {
        return value instanceof Integer ? value.toString() : String.format(Locale.ROOT, "%.2f", value.doubleValue());
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY) {
        boolean enabled = prepareEnabledState();
        boolean editing = interaction == Interaction.EDITING;
        cursorBlink++;
        String fontName = UiRenderer.FONT;
        Color text = color(enabled ? TEXT_PRIMARY : TEXT_DISABLED);
        SliderLayout layout = layout();
        UiBounds slider = layout.slider();
        UiBounds box = layout.textBox();
        drawParentGuide(canvas, enabled);
        DropdownMenu.label(canvas, indentedContentX(8), y + height / 2f,
                Math.max(0, slider.x() - KNOB_RADIUS - CONTROL_GAP - indentedContentX(8)),
                getDisplayName(), text, FONT_SIZE);

        float trackY = slider.y() + (SLIDER_HEIGHT - 4) / 2f;
        canvas.fillRect(slider.x(), trackY, slider.width(), 4, color(CONTROL_INPUT_SECONDARY));
        float fillWidth = slider.width() * setting.sliderPosition();
        canvas.fillRect(slider.x(), trackY, fillWidth, 4, color(enabled ? ACCENT_PRIMARY : CONTROL_INPUT_SECONDARY));
        canvas.fillRect(slider.x() + fillWidth - KNOB_RADIUS, slider.centerY() - KNOB_RADIUS,
                KNOB_RADIUS * 2, KNOB_RADIUS * 2, text);

        Color boxBg = !enabled
                ? color(CONTROL_INPUT_SECONDARY)
                : editing ? color(CONTROL_INPUT_HOVER) : color(CONTROL_INPUT);
        canvas.fillRect(box.x(), box.y(), box.width(), box.height(), boxBg);
        if (editing) {
            canvas.strokeRect(box.x(), box.y(), box.width(), box.height(), 1, color(CONTROL_BORDER));
        }

        canvas.drawText(editing ? editBuffer : formatValue(setting.getValue()), box.centerX(), box.centerY(),
                new UiCanvas.TextStyle(fontName, FONT_SIZE, text,
                        UiCanvas.HorizontalAlign.CENTER, UiCanvas.VerticalAlign.MIDDLE));
        if (editing && (cursorBlink / 1000) % 2 == 0) {
            float textW = UiRenderer.measureText(editBuffer, fontName, FONT_SIZE).width();
            float cursorX = box.x() + (box.width() + textW) / 2f + 1;
            canvas.fillRect(cursorX, box.y() + 3, 1, box.height() - 6, text);
        }
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!prepareEnabledState() || button != 0) return false;

        SliderLayout layout = layout();
        if (layout.textBox().contains(mouseX, mouseY)) {
            interaction = Interaction.EDITING;
            editBuffer = formatValue(setting.getValue());
            cursorBlink = 0;
            return true;
        }

        if (layout.slider().inset(-KNOB_RADIUS, -KNOB_RADIUS).contains(mouseX, mouseY)) {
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

    private record SliderLayout(UiBounds slider, UiBounds textBox) {}

    private SliderLayout layout() {
        float available = indentedContentWidth(8);
        float controlWidth = Math.min(MAX_CONTROL_WIDTH, available * .6f);
        float valueWidth = Math.min(TEXT_BOX_WIDTH, controlWidth * .4f);
        float right = indentedContentX(8) + available;
        float sliderX = right - controlWidth + KNOB_RADIUS;
        float sliderWidth = Math.max(1, controlWidth - valueWidth - CONTROL_GAP - KNOB_RADIUS * 2);
        float centerY = y + height / 2f;
        return new SliderLayout(
                new UiBounds(sliderX, centerY - SLIDER_HEIGHT / 2f, sliderWidth, SLIDER_HEIGHT),
                new UiBounds(right - valueWidth, centerY - TEXT_BOX_HEIGHT / 2f, valueWidth, TEXT_BOX_HEIGHT));
    }

    private void updateValueFromMouse(float mouseX, UiBounds slider) {
        setting.setFromSlider((mouseX - slider.x()) / slider.width());
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        if (!prepareEnabledState() || interaction != Interaction.EDITING) return false;
        switch (keyEvent.key()) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> applyEditBuffer();
            case GLFW.GLFW_KEY_ESCAPE -> interaction = Interaction.IDLE;
            case GLFW.GLFW_KEY_BACKSPACE -> {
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

    private boolean prepareEnabledState() {
        boolean enabled = isEnabled();
        if (!enabled) onHidden();
        return enabled;
    }
}
