package com.seqwawa.seq.ui.widget;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

public class ColorWidget extends SettingWidget<Setting.ColorSetting> {
    private static final float COLLAPSED_HEIGHT = 42;
    private static final float EXPANDED_HEIGHT = 146;
    private static final float MARGIN = 8;
    private static final float CONTROL_Y_OFFSET = 18;
    private static final float CONTROL_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float HEX_BOX_WIDTH = 96;
    private static final float SWATCH_WIDTH = 28;
    private static final float PREVIEW_BUTTON_WIDTH = 72;
    private static final float CONTROL_GAP = 6;
    private static final float PICKER_Y_OFFSET = 44;
    private static final float SATURATION_VALUE_HEIGHT = 72;
    private static final float HUE_BAR_GAP = 7;
    private static final float HUE_BAR_HEIGHT = 12;

    private final Consumer<Boolean> previewStateConsumer;
    private boolean editing;
    private boolean expanded;
    private boolean previewActive;
    private boolean draggingSaturationValue;
    private boolean draggingHue;
    private String editBuffer;
    private float hue;
    private float saturation;
    private float brightness;

    public ColorWidget(Setting.ColorSetting setting, Consumer<Boolean> previewStateConsumer) {
        super(setting);
        this.previewStateConsumer = previewStateConsumer;
        this.editBuffer = hexDigits(setting);
        syncPickerFromSetting();
        this.height = COLLAPSED_HEIGHT;
    }

    public void collapse() {
        expanded = false;
        draggingSaturationValue = false;
        draggingHue = false;
        height = COLLAPSED_HEIGHT;
    }

    @Override
    protected boolean stacked() {
        return true;
    }

    private record Controls(UiBounds hex, UiBounds swatch, UiBounds preview) {}

    private Controls controls() {
        float available = indentedContentWidth(MARGIN);
        float top = y + CONTROL_Y_OFFSET + extraHeight();
        float previewWidth = previewStateConsumer == null ? 0 : Math.min(PREVIEW_BUTTON_WIDTH, available * .35f);
        float swatchWidth = Math.min(SWATCH_WIDTH, available * .18f);
        float space = available - swatchWidth - CONTROL_GAP;
        if (previewWidth > 0) space -= previewWidth + CONTROL_GAP;
        UiBounds hex = new UiBounds(indentedContentX(MARGIN), top, Math.min(HEX_BOX_WIDTH, space), CONTROL_HEIGHT);
        UiBounds swatch = new UiBounds(hex.right() + CONTROL_GAP, top, swatchWidth, CONTROL_HEIGHT);
        UiBounds preview = new UiBounds(x + width - MARGIN - previewWidth, top, previewWidth, CONTROL_HEIGHT);
        return new Controls(hex, swatch, preview);
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY) {
        boolean enabled = prepareEnabledState();
        drawLabel(canvas, enabled);
        Controls controls = controls();
        UiBounds hex = controls.hex();
        drawInput(canvas, hex, "#" + (editing ? editBuffer : hexDigits(setting)), enabled, editing,
                hex.contains(mouseX, mouseY), editing && !Setting.ColorSetting.isValidHex(editBuffer),
                UiCanvas.HorizontalAlign.LEFT);

        UiBounds swatch = controls.swatch();
        boolean highlight = enabled && (expanded || swatch.contains(mouseX, mouseY));
        UiKit.surface(canvas, swatch, color(highlight ? ACCENT_PRIMARY : CONTROL_INPUT_SECONDARY));
        Color selected = new Color(setting.getValue());
        UiKit.surface(canvas, swatch.inset(2, 2), enabled ? selected
                : new Color(selected.getRed(), selected.getGreen(), selected.getBlue(), 90));

        if (previewStateConsumer != null) {
            UiBounds preview = controls.preview();
            UiKit.action(canvas, preview, previewActive && preview.width() >= 65 ? "Preview on" : "Preview",
                    preview.contains(mouseX, mouseY), !enabled ? UiKit.Tone.DISABLED
                            : previewActive ? UiKit.Tone.PRIMARY : UiKit.Tone.SECONDARY);
        }
        if (enabled && expanded) drawColorPicker(canvas);
    }

    private void drawColorPicker(UiCanvas canvas) {
        float pickerX = pickerX();
        float pickerY = pickerY();
        float pickerWidth = pickerWidth();
        Color pureHue = new Color(Color.HSBtoRGB(hue, 1f, 1f));

        canvas.fillHorizontalGradient(
                pickerX,
                pickerY,
                pickerWidth,
                SATURATION_VALUE_HEIGHT,
                Color.WHITE,
                pureHue);
        canvas.fillVerticalGradient(
                pickerX,
                pickerY,
                pickerWidth,
                SATURATION_VALUE_HEIGHT,
                new Color(0, 0, 0, 0),
                Color.BLACK);
        canvas.strokeRect(
                pickerX,
                pickerY,
                pickerWidth,
                SATURATION_VALUE_HEIGHT,
                1,
                color(BACKGROUND_BODY_OPAQUE));

        float markerX = pickerX + saturation * pickerWidth;
        float markerY = pickerY + (1f - brightness) * SATURATION_VALUE_HEIGHT;
        canvas.strokeCircle(markerX, markerY, 4, 2, Color.BLACK);
        canvas.strokeCircle(markerX, markerY, 3, 2, Color.WHITE);

        float hueY = hueBarY();
        Color[] hueStops = {
                Color.RED,
                Color.YELLOW,
                Color.GREEN,
                Color.CYAN,
                Color.BLUE,
                Color.MAGENTA,
                Color.RED
        };
        float sectionWidth = pickerWidth / (hueStops.length - 1);
        for (int i = 0; i < hueStops.length - 1; i++) {
            canvas.fillHorizontalGradient(
                    pickerX + sectionWidth * i,
                    hueY,
                    sectionWidth,
                    HUE_BAR_HEIGHT,
                    hueStops[i],
                    hueStops[i + 1]);
        }
        canvas.strokeRect(
                pickerX,
                hueY,
                pickerWidth,
                HUE_BAR_HEIGHT,
                1,
                color(BACKGROUND_BODY_OPAQUE));

        float hueMarkerX = pickerX + hue * pickerWidth;
        canvas.strokeRect(
                hueMarkerX - 2,
                hueY - 2,
                4,
                HUE_BAR_HEIGHT + 4,
                1,
                Color.WHITE);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!prepareEnabledState()) {
            return false;
        }
        Controls controls = controls();
        if (button == 1 && controls.swatch().contains(mouseX, mouseY)) {
            editing = false;
            draggingSaturationValue = false;
            draggingHue = false;
            setting.reset();
            editBuffer = hexDigits(setting);
            syncPickerFromSetting();
            return true;
        }

        if (button != 0) {
            return false;
        }

        if (controls.hex().contains(mouseX, mouseY)) {
            editing = true;
            editBuffer = hexDigits(setting);
            resetCaret();
            return true;
        }

        if (controls.swatch().contains(mouseX, mouseY)) {
            finishEditing();
            expanded = !expanded;
            height = expanded ? EXPANDED_HEIGHT : COLLAPSED_HEIGHT;
            return true;
        }

        if (previewStateConsumer != null && controls.preview().contains(mouseX, mouseY)) {
            finishEditing();
            previewActive = !previewActive;
            previewStateConsumer.accept(previewActive);
            return true;
        }

        if (expanded && new UiBounds(pickerX(), pickerY(), pickerWidth(), SATURATION_VALUE_HEIGHT)
                .contains(mouseX, mouseY)) {
            finishEditing();
            draggingSaturationValue = true;
            updateSaturationValue(mouseX, mouseY);
            return true;
        }

        if (expanded && new UiBounds(pickerX(), hueBarY(), pickerWidth(), HUE_BAR_HEIGHT).contains(mouseX, mouseY)) {
            finishEditing();
            draggingHue = true;
            updateHue(mouseX);
            return true;
        }

        if (editing) {
            finishEditing();
        }
        return false;
    }

    @Override
    public boolean mouseReleased(float mouseX, float mouseY, int button) {
        if (!prepareEnabledState()) {
            return false;
        }
        if (button != 0) {
            return false;
        }
        boolean wasDragging = draggingSaturationValue || draggingHue;
        draggingSaturationValue = false;
        draggingHue = false;
        return wasDragging;
    }

    @Override
    public boolean mouseDragged(float mouseX, float mouseY) {
        if (!prepareEnabledState()) {
            return false;
        }
        if (draggingSaturationValue) {
            updateSaturationValue(mouseX, mouseY);
            return true;
        }
        if (draggingHue) {
            updateHue(mouseX);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        if (!prepareEnabledState()) {
            return false;
        }
        if (!editing) {
            return false;
        }

        int keyCode = keyEvent.key();
        boolean shortcutModifier =
                (keyEvent.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0;

        if (shortcutModifier && keyCode == GLFW.GLFW_KEY_A) {
            editBuffer = "";
            return true;
        }
        if (shortcutModifier && keyCode == GLFW.GLFW_KEY_V) {
            pasteHexValue(SeqClient.mc.keyboardHandler.getClipboard());
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (Setting.ColorSetting.isValidHex(editBuffer)) {
                finishEditing();
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            editBuffer = hexDigits(setting);
            editing = false;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (!editBuffer.isEmpty()) {
                editBuffer = editBuffer.substring(0, editBuffer.length() - 1);
            }
            applyValidEditBuffer();
            return true;
        }

        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent characterEvent) {
        if (!prepareEnabledState()) {
            return false;
        }
        if (!editing) {
            return false;
        }
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (typedText != null
                && typedText.length() == 1
                && Character.digit(typedText.charAt(0), 16) >= 0
                && editBuffer.length() < 6) {
            editBuffer += Character.toUpperCase(typedText.charAt(0));
            applyValidEditBuffer();
        }
        return true;
    }

    public boolean previewActive() {
        return previewActive;
    }

    public void deactivatePreview() {
        if (!previewActive) {
            return;
        }
        previewActive = false;
        if (previewStateConsumer != null) {
            previewStateConsumer.accept(false);
        }
    }

    private void pasteHexValue(String clipboardValue) {
        String normalized = Setting.ColorSetting.normalizeHex(clipboardValue);
        if (normalized == null) {
            String pasted = clipboardValue == null
                    ? ""
                    : clipboardValue.trim().replaceFirst("^#", "").toUpperCase(Locale.ROOT);
            editBuffer = pasted.substring(0, Math.min(6, pasted.length()));
            return;
        }

        editBuffer = normalized.substring(1);
        applyValidEditBuffer();
    }

    private void applyValidEditBuffer() {
        if (!Setting.ColorSetting.isValidHex(editBuffer)) {
            return;
        }
        setting.setHexValue(editBuffer);
        syncPickerFromSetting();
    }

    private void finishEditing() {
        if (editing && Setting.ColorSetting.isValidHex(editBuffer)) {
            setting.setHexValue(editBuffer);
            syncPickerFromSetting();
        } else {
            editBuffer = hexDigits(setting);
        }
        editing = false;
    }

    private void updateSaturationValue(float mouseX, float mouseY) {
        saturation = clamp01((mouseX - pickerX()) / pickerWidth());
        brightness = 1f - clamp01((mouseY - pickerY()) / SATURATION_VALUE_HEIGHT);
        applyPickerColor();
    }

    private void updateHue(float mouseX) {
        hue = clamp01((mouseX - pickerX()) / pickerWidth());
        applyPickerColor();
    }

    private void applyPickerColor() {
        setting.setValue(Color.HSBtoRGB(hue, saturation, brightness));
        editBuffer = hexDigits(setting);
    }

    private void syncPickerFromSetting() {
        int rgb = setting.getValue();
        float[] hsb = Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
        hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
    }

    private static String hexDigits(Setting.ColorSetting setting) {
        return setting.getHexValue().substring(1);
    }

    private float pickerX() {
        return indentedContentX(MARGIN);
    }

    private float pickerY() {
        return y + PICKER_Y_OFFSET + extraHeight();
    }

    private float pickerWidth() {
        return Math.min(240, indentedContentWidth(MARGIN));
    }

    private float hueBarY() {
        return pickerY() + SATURATION_VALUE_HEIGHT + HUE_BAR_GAP;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    @Override
    public void onHidden() {
        editing = false;
        collapse();
        editBuffer = hexDigits(setting);
        syncPickerFromSetting();
        deactivatePreview();
    }
}
