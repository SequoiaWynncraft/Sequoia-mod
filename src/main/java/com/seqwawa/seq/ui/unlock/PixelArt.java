package com.seqwawa.seq.ui.unlock;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.AssetManager;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;

public final class PixelArt {

    private static final String FONT = "mc";

    private PixelArt() {}

    public static final float SOLID = 1.05f;
    public static final float SEE_THROUGH = 0.72f;

    public static void pixelPanel(UiCanvas canvas, float x, float y, float w, float h, float p, Color accent, float a) {
        pixelPanel(canvas, x, y, w, h, p, accent, a, SOLID);
    }

    public static void pixelPanel(UiCanvas canvas, float x, float y, float w, float h, float p, Color accent, float a,
            float fill) {
        canvas.fillRect(x + p, y + p, w - 2 * p, h - 2 * p, withAlpha(color(BACKGROUND_POPUP), Math.min(1f, a * fill)));
        pixelBorder(canvas, x, y, w, h, p, withAlpha(accent, a));
        canvas.fillRect(x + p, y + p, w - 2 * p, p, withAlpha(accent, 0.42f * a));
        if (h >= 8 * p) canvas.fillRect(x + p, y + 2 * p, w - 2 * p, p, withAlpha(accent, 0.16f * a));
        canvas.fillRect(x + p, y + h - 2 * p, w - 2 * p, p, withAlpha(mix(accent, Color.BLACK, 0.6f), 0.4f * a));
    }

    public static void pixelBorder(UiCanvas canvas, float x, float y, float w, float h, float p, Color colour) {
        canvas.fillRect(x + p, y, w - 2 * p, p, colour);
        canvas.fillRect(x + p, y + h - p, w - 2 * p, p, colour);
        canvas.fillRect(x, y + p, p, h - 2 * p, colour);
        canvas.fillRect(x + w - p, y + p, p, h - 2 * p, colour);
    }

    public static void progressBar(UiCanvas canvas, float x, float y, float w, float h, float p, float ratio,
            Color fill, float a) {
        progressBar(canvas, x, y, w, h, p, ratio, fill, a, 0);
    }

    public static void progressBar(UiCanvas canvas, float x, float y, float w, float h, float p, float ratio,
            Color fill, float a, int notches) {
        if (w < 3 * p || h < 3 * p) return;
        drawBar(canvas, x, y, w, h, p, ratio, fill, a);
        float innerW = w - 2 * p;
        notches = notchesThatFit(notches, innerW, p);
        if (notches < 2) return;
        Color line = withAlpha(new Color(8, 6, 12), 0.45f * a);
        for (int i = 1; i < notches; i++) {
            float nx = x + p + snap(innerW * i / notches, p);
            canvas.fillRect(nx, y + p, p, h - 2 * p, line);
        }
    }

    static int notchesThatFit(int notches, float inner, float p) {
        return Math.min(notches, (int) Math.floor(inner / p / 3));
    }

    private static void drawBar(UiCanvas canvas, float x, float y, float w, float h, float p, float ratio,
            Color fill, float a) {
        Color outline = withAlpha(mix(fill, new Color(8, 6, 12), 0.8f), a);
        pixelBorder(canvas, x, y, w, h, p, outline);
        float innerW = w - 2 * p;
        float innerH = h - 2 * p;
        canvas.fillRect(x + p, y + p, innerW, innerH, withAlpha(mix(fill, new Color(8, 6, 12), 0.7f), a));
        canvas.fillRect(x + p, y + p, innerW, p, withAlpha(new Color(0, 0, 0), 0.35f * a));
        float filled = barFill(innerW, p, ratio);
        if (filled <= 0) return;
        canvas.fillRect(x + p, y + p, filled, innerH, withAlpha(fill, a));
        canvas.fillRect(x + p, y + p, filled, p, withAlpha(mix(fill, Color.WHITE, 0.45f), a));
        if (innerH >= 3 * p) {
            canvas.fillRect(x + p, y + h - 2 * p, filled, p, withAlpha(mix(fill, Color.BLACK, 0.3f), a));
        }
    }

    public static float barFill(float inner, float p, float ratio) {
        if (!(ratio > 0) || inner <= 0) return 0;
        if (ratio >= 1f) return inner;
        float pixels = Math.round(inner * ratio / p);
        return Math.max(1, Math.min(Math.round(inner / p) - 1, pixels)) * p;
    }

    public static void halo(UiCanvas canvas, String tier, float medalX, float medalY, float scale, float a) {
        sprite(canvas, "unlock_halo_" + tier, medalX - HALO_INSET * scale, medalY - HALO_INSET * scale, 44, scale, a);
    }

    public static final int HALO_INSET = 6;

    public static void levelMedal(UiCanvas canvas, long level, float x, float y, float scale, float a) {
        sprite(canvas, UnlockOverlay.MEDAL_STYLE.prefix + "level", x, y, 32, scale, a);
        medalNumber(canvas, level, x, y, scale, a);
    }

    static void medalNumber(UiCanvas canvas, long number, float medalX, float medalY, float scale, float a) {
        String text = Long.toString(Math.max(0, number));
        float room = 17 * scale;
        float size = 10 * scale + 20;
        while (size > 10 && measure(text, size) > room) size -= 10;
        levelText(canvas, text, medalX + 16 * scale, medalY + 16 * scale + 1, size, a, HorizontalAlign.CENTER);
    }

    public static final Color LEVEL_GREEN = new Color(206, 242, 156);
    public static final Color LEVEL_EDGE = new Color(24, 44, 16);

    public static void levelText(UiCanvas canvas, String value, float x, float y, float size, float a,
            HorizontalAlign align) {
        if (value == null || value.isEmpty() || a <= 0) return;
        float o = fontPixel(size);
        x += inkShift(align, o);
        Color edge = withAlpha(LEVEL_EDGE, a);
        text(canvas, value, Math.round(x + o), Math.round(y), size, edge, align);
        text(canvas, value, Math.round(x - o), Math.round(y), size, edge, align);
        text(canvas, value, Math.round(x), Math.round(y + o), size, edge, align);
        text(canvas, value, Math.round(x), Math.round(y - o), size, edge, align);
        text(canvas, value, Math.round(x), Math.round(y), size, withAlpha(LEVEL_GREEN, a), align);
    }

    public static void iconTile(UiCanvas canvas, String icon, float x, float y, float size, float p, Color accent, float a) {
        canvas.fillRect(x + p, y + p, size - 2 * p, size - 2 * p, withAlpha(color(CONTROL_INPUT), a));
        pixelBorder(canvas, x, y, size, size, p, withAlpha(accent, a));
        AssetManager.Asset art = icon == null ? null : asset(icon);
        String key = icon;
        if (art == null) {
            art = asset("icon");
            key = "icon";
        }
        if (art == null) return;
        float inner = size - 6 * p;
        int artWidth = Math.round(art.getWidth());
        if (artWidth <= 32) {
            float scale = Math.max(1, (float) Math.floor((size - 4 * p) / artWidth));
            float drawn = artWidth * scale;
            sprite(canvas, key, x + (size - drawn) / 2, y + (size - drawn) / 2, artWidth, scale, a);
        } else {
            canvas.drawImage(art.getImage(), x + 3 * p, y + 3 * p, inner, inner, Math.min(1f, a));
        }
    }

    static final int LEAF_GLYPH = 9;
    static final int LEAF_GAP = 2;

    public static float leafAmount(UiCanvas canvas, String amount, float x, float y, float size, float a, float p) {
        outlinedText(canvas, amount, x, y, size, color(CONTROL_SUCCESS), a, HorizontalAlign.LEFT);
        float s = fontPixel(size);
        float leafX = Math.round(x + outlinedInkWidth(amount, size) + LEAF_GAP * s);
        AssetManager.Asset leaf = asset("leaf_glyph");
        if (leaf != null && a > 0) {
            canvas.drawImage(leaf.getImage(), leafX, leafTop(y, size), LEAF_GLYPH * s, LEAF_GLYPH * s, Math.min(1f, a));
        }
        return leafX + LEAF_GLYPH * s;
    }

    public static float leafAmountWidth(String amount, float size, float p) {
        return outlinedInkWidth(amount, size) + (LEAF_GAP + LEAF_GLYPH) * fontPixel(size);
    }

    static float leafTop(float y, float size) {
        return Math.round(y) - 5 * fontPixel(size) + 0.5f;
    }

    public static float fontPixel(float size) {
        return Math.max(1, Math.round(size / 10));
    }

    public static float outlinedInkWidth(String value, float size) {
        return measure(value, size) + fontPixel(size);
    }

    public static AssetManager.Asset asset(String key) {
        AssetManager.Asset asset = SeqClient.assetManager == null ? null : SeqClient.assetManager.getAsset(key);
        return asset == null || asset.getImage() == null ? null : asset;
    }

    public static void sprite(UiCanvas canvas, String key, float x, float y, int artWidth, float scale, float a) {
        AssetManager.Asset asset = asset(key);
        if (asset == null || a <= 0) return;
        float width = artWidth * scale;
        float height = asset.getHeight() * (width / asset.getWidth());
        canvas.drawImage(asset.getImage(), Math.round(x), Math.round(y), width, height, Math.min(1f, a));
    }

    public static void outlinedText(UiCanvas canvas, String value, float x, float y, float size, Color colour, float a,
            HorizontalAlign align) {
        if (value == null || value.isEmpty() || a <= 0) return;
        float o = fontPixel(size);
        x += inkShift(align, o);
        Color dark = withAlpha(mix(colour, new Color(8, 6, 12), 0.82f), a);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) text(canvas, value, Math.round(x + dx * o), Math.round(y + dy * o), size, dark, align);
            }
        }
        text(canvas, value, Math.round(x), Math.round(y), size, withAlpha(colour, a), align);
    }

    private static float inkShift(HorizontalAlign align, float o) {
        return switch (align) {
            case LEFT -> o;
            case CENTER -> 0;
            case RIGHT -> -o;
        };
    }

    public static void fitted(UiCanvas canvas, String value, float x, float y, float width, float size, Color colour,
            float a) {
        if (value == null || a <= 0) return;
        text(canvas, fit(value, width, size), Math.round(x), Math.round(y), size, withAlpha(colour, a),
                HorizontalAlign.LEFT);
    }

    public static String fit(String value, float width, float size) {
        return fit(value, width, text -> measure(text, size));
    }

    public static String fit(String value, float width, java.util.function.Function<String, Float> textWidth) {
        if (value == null || width <= 0) return "";
        if (textWidth.apply(value) <= width) return value;
        String shown = value;
        while (!shown.isEmpty() && textWidth.apply(shown + "...") > width) {
            shown = shown.substring(0, shown.offsetByCodePoints(shown.length(), -1));
        }
        return shown.isEmpty() ? "" : shown + "...";
    }

    public static void text(UiCanvas canvas, String value, float x, float y, float size, Color colour,
            HorizontalAlign align) {
        if (align == HorizontalAlign.RIGHT) x += fontPixel(size);
        if (align == HorizontalAlign.CENTER) x += fontPixel(size) / 2;
        canvas.drawText(value, x, y, new UiCanvas.TextStyle(FONT, size, colour, align, UiCanvas.VerticalAlign.MIDDLE));
    }

    public static float measure(String value, float size) {
        return UiRenderer.measureText(value, FONT, size).width();
    }

    public static float snap(float value, float pixel) {
        return Math.round(value / pixel) * pixel;
    }

    public static Color withAlpha(Color colour, float a) {
        return new Color(colour.getRed(), colour.getGreen(), colour.getBlue(),
                Math.max(0, Math.min(255, Math.round(colour.getAlpha() * a))));
    }

    public static Color mix(Color from, Color to, float t) {
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t),
                from.getAlpha());
    }
}
