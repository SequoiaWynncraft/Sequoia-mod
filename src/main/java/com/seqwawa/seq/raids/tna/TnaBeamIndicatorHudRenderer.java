package com.seqwawa.seq.raids.tna;

import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_DANGER;
import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_SUCCESS;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.managers.ThemeManager;
import com.seqwawa.seq.ui.UiKit;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.Locale;

public final class TnaBeamIndicatorHudRenderer {
    static final float DEFAULT_X = 0.5f;
    static final float DEFAULT_Y = 0.58f;
    static final int DEFAULT_SIZE_PERCENT = 100;
    private static final float HUD_MARGIN = 7f;
    private static final float LAMP_RADIUS = 6f;
    private static final float LAMP_GAP = 18f;
    private static final float CONTENT_WIDTH = 48f;
    private static final float CONTENT_HEIGHT = 32f;

    private TnaBeamIndicatorHudRenderer() {}

    public static void render(UiCanvas canvas) {
        if (canvas == null || !isEnabled(SeqClient.tnaBeamIndicatorSetting)) {
            return;
        }
        TnaSahurSoundDetector.IndicatorState state =
                TnaSahurSoundDetector.indicatorState(monotonicMillis());
        if (!state.visible()) {
            return;
        }

        Bounds bounds = bounds(canvas.metrics().width(), canvas.metrics().height());
        renderIndicator(canvas, bounds, state.timerBeams(), displayText(state), state.firing(), scale());
    }

    public static void renderPreview(UiCanvas canvas, long openedMillis) {
        long into = openedMillis % (TnaSahurSoundDetector.EXPECTED_DANGER_MS + TnaSahurSoundDetector.DANGER_DISPLAY_MS);
        long remaining = Math.max(0, TnaSahurSoundDetector.EXPECTED_DANGER_MS - into);
        var state = new TnaSahurSoundDetector.IndicatorState(
                true, into * 2 < TnaSahurSoundDetector.EXPECTED_DANGER_MS ? 1 : 2, remaining == 0, remaining);
        renderIndicator(canvas, previewBounds(canvas.metrics().width(), canvas.metrics().height()),
                state.timerBeams(), displayText(state), state.firing(), scale());
    }

    public static Bounds previewBounds(float screenWidth, float screenHeight) {
        return bounds(screenWidth, screenHeight);
    }

    private static void renderIndicator(
            UiCanvas canvas,
            Bounds bounds,
            int timerBeams,
            String text,
            boolean fire,
            float scale) {
        float centerX = canvas.metrics().snap(bounds.x() + bounds.width() / 2f);
        float lampY = canvas.metrics().snap(bounds.y() + LAMP_RADIUS * scale);
        int completedBeams = fire ? 3 : timerBeams;
        for (int index = 1; index <= 3; index++) {
            float x = centerX + (index - 2) * LAMP_GAP * scale;
            Color color = ThemeManager.color(index <= completedBeams ? CONTROL_SUCCESS : CONTROL_DANGER);
            canvas.fillCircle(x, lampY, LAMP_RADIUS * scale, color);
        }

        drawText(
                canvas,
                text,
                centerX,
                lampY + 18f * scale,
                (fire ? 13f : 12f) * scale,
                fire ? bright(ThemeManager.color(CONTROL_DANGER)) : ThemeManager.color(CONTROL_SUCCESS));
    }

    static String displayText(TnaSahurSoundDetector.IndicatorState state) {
        return state.firing()
                ? "FIRE !"
                : String.format(Locale.ROOT, "%.1f", Math.ceil(state.remainingMs() / 100d) / 10d);
    }

    private static Bounds bounds(float screenWidth, float screenHeight) {
        return positionBounds(
                screenWidth,
                screenHeight,
                position(SeqClient.tnaBeamIndicatorXSetting, DEFAULT_X),
                position(SeqClient.tnaBeamIndicatorYSetting, DEFAULT_Y),
                scale());
    }

    static boolean isEnabled(Setting.BooleanSetting setting) {
        return setting == null || Boolean.TRUE.equals(setting.getValue());
    }

    static float sizeScale(Setting.IntSetting setting) {
        int percent = setting == null || setting.getValue() == null
                ? DEFAULT_SIZE_PERCENT
                : setting.getValue();
        return Math.clamp(percent, 25, 400) / 100f;
    }

    private static float scale() {
        return sizeScale(SeqClient.tnaBeamIndicatorSizeSetting);
    }

    private static float position(Setting.FloatSetting setting, float fallback) {
        return setting == null || setting.getValue() == null
                ? fallback
                : Math.clamp(setting.getValue(), 0f, 1f);
    }

    static Bounds positionBounds(
            float screenWidth, float screenHeight, float normalizedX, float normalizedY, float scale) {
        float contentWidth = CONTENT_WIDTH * scale;
        float contentHeight = CONTENT_HEIGHT * scale;
        float travelX = Math.max(0f, screenWidth - HUD_MARGIN * 2f - contentWidth);
        float travelY = Math.max(0f, screenHeight - HUD_MARGIN * 2f - contentHeight);
        return new Bounds(
                HUD_MARGIN + Math.clamp(normalizedX, 0f, 1f) * travelX,
                HUD_MARGIN + Math.clamp(normalizedY, 0f, 1f) * travelY,
                contentWidth,
                contentHeight);
    }

    static Color bright(Color danger) {
        float[] hsb = Color.RGBtoHSB(danger.getRed(), danger.getGreen(), danger.getBlue(), null);
        Color lit = Color.getHSBColor(hsb[0], Math.min(hsb[1], 0.7f), 1);
        return new Color(lit.getRed(), lit.getGreen(), lit.getBlue(), danger.getAlpha());
    }

    private static void drawText(UiCanvas canvas, String text, float x, float y, float size, Color color) {
        String font = UiRenderer.PIXEL;
        UiKit.shadowed(canvas, text, x, y, new UiCanvas.TextStyle(
                font,
                size,
                color,
                UiCanvas.HorizontalAlign.CENTER,
                UiCanvas.VerticalAlign.MIDDLE));
    }

    private static long monotonicMillis() {
        return System.nanoTime() / 1_000_000L;
    }

    public record Bounds(float x, float y, float width, float height) {}
}
