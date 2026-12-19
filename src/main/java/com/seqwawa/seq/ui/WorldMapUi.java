package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import com.seqwawa.seq.managers.AssetManager;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

final class WorldMapUi {
    static final float SIDEBAR_WIDTH = 230;
    static final float PADDING = 12;
    private WorldMapUi() {}
    static boolean drawMapAsset(UiCanvas canvas, String assetName, float x, float y, float size) {
        UiImage asset = AssetManager.get(assetName);
        if (asset == null) {
            return false;
        }
        float scale = size / Math.max(asset.width(), asset.height());
        float width = asset.width() * scale;
        float height = asset.height() * scale;
        canvas.drawImage(asset, x - width / 2f, y - height / 2f, width, height, 1f);
        return true;
    }

    static void drawTotemMarker(
            UiCanvas canvas, float x, float y, float size, Color border, boolean highlighted) {
        float halfSize = size / 2f + 1;
        drawSquareMarker(canvas, x, y, halfSize, color(BACKGROUND_MODAL_OVERLAY));
        drawSquareMarkerOutline(canvas, x, y, halfSize, highlighted ? 1.5f : 1, border);
        if (!drawMapAsset(canvas, "shaman", x, y, size)) {
            drawSquareMarker(canvas, x, y, size / 4f, color(MAP_TOTEM));
        }
    }

    static void drawSquareMarker(UiCanvas canvas, float x, float y, float halfSize, Color color) {
        canvas.fillRect(x - halfSize, y - halfSize, halfSize * 2, halfSize * 2, color);
    }

    static void drawSquareMarkerOutline(
            UiCanvas canvas, float x, float y, float halfSize, float width, Color color) {
        canvas.strokeRect(x - halfSize, y - halfSize, halfSize * 2, halfSize * 2, width, color);
    }

    static void drawCircle(UiCanvas canvas, float x, float y, float radius, Color color) {
        canvas.fillCircle(x, y, radius, color);
    }

    static void drawCircleOutline(UiCanvas canvas, float x, float y, float radius, float width, Color color) {
        canvas.strokeCircle(x, y, radius, width, color);
    }

    static void drawText(
            UiCanvas canvas, float x, float y, float size, String text, Color color, TextAlignment align) {
        UiKit.label(canvas, text, x, y, size, color, align.horizontalAlign(), false);
    }

    static void drawFittedText(
            UiCanvas canvas,
            float x,
            float y,
            float size,
            String text,
            Color color,
            float maxWidth,
            TextAlignment align) {
        String fitted = text == null ? "" : UiKit.fit(text, maxWidth, size, false);
        drawText(canvas, x, y, size, fitted, color, align);
    }

    static void drawTooltip(UiCanvas canvas, WorldMapFrame frame, String title, String subtitle) {
        drawTooltip(canvas, frame, title, subtitle, 11, 8);
    }

    static void drawTooltip(UiCanvas canvas, WorldMapFrame frame, String title, String subtitle,
                            float subtitleSize, float topInset) {
        float inkWidth = Math.max(textWidth(title, 12), textWidth(subtitle, subtitleSize));
        var box = frame.tooltipBounds(Math.min(250, (float) Math.ceil(inkWidth) + 18), topInset);
        float room = box.width() - 16;
        if (room <= 0) return;
        UiKit.panel(canvas, box, color(MAP_SIDEBAR), color(MAP_BORDER));
        drawFittedText(canvas, box.x() + 8, box.y() + 15, 12, title, color(MAP_TEXT), room, TextAlignment.LEFT);
        drawFittedText(canvas, box.x() + 8, box.y() + 31, subtitleSize, subtitle, color(MAP_SUBTEXT), room, TextAlignment.LEFT);
    }

    static float drawWrappedText(
            UiCanvas canvas,
            float x,
            float y,
            float size,
            String text,
            Color color,
            float maxWidth,
            float lineHeight) {
        List<String> lines = wrapText(text, maxWidth, size);
        for (int index = 0; index < lines.size(); index++) {
            drawText(canvas, x, y + index * lineHeight, size, lines.get(index), color, TextAlignment.LEFT);
        }
        return y + lines.size() * lineHeight;
    }

    static int wrappedLineCount(String text, float maxWidth, float size) {
        return wrapText(text, maxWidth, size).size();
    }

    static List<String> wrapText(String text, float maxWidth, float size) {
        if (text == null || text.isBlank() || maxWidth <= 0) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.strip().split("\\R")) {
            String currentLine = "";
            for (String word : paragraph.trim().split("\\s+")) {
                String candidate = currentLine.isEmpty() ? word : currentLine + " " + word;
                if (currentLine.isEmpty() || textWidth(candidate, size) <= maxWidth) {
                    currentLine = candidate;
                } else {
                    lines.add(currentLine);
                    currentLine = word;
                }
            }
            if (!currentLine.isEmpty()) {
                lines.add(currentLine);
            }
        }
        return List.copyOf(lines);
    }

    static float textWidth(String text, float size) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return UiRenderer.measureText(text, UiRenderer.FONT, size).width();
    }

    enum TextAlignment {
        LEFT(UiCanvas.HorizontalAlign.LEFT),
        CENTER(UiCanvas.HorizontalAlign.CENTER),
        RIGHT(UiCanvas.HorizontalAlign.RIGHT);

        private final UiCanvas.HorizontalAlign horizontalAlign;

        TextAlignment(UiCanvas.HorizontalAlign horizontalAlign) {
            this.horizontalAlign = horizontalAlign;
        }

        UiCanvas.HorizontalAlign horizontalAlign() {
            return horizontalAlign;
        }
    }
    static void drawInsightsSectionTitle(UiCanvas canvas, float x, float y, String label) {
        UiKit.label(canvas, label, x, y, 12, color(MAP_TEXT), UiCanvas.HorizontalAlign.LEFT, true);
    }

    static void drawInsightRow(UiCanvas canvas, float x, float y, float width, String label, String value) {
        drawFittedText(canvas, x, y, 10, label, color(MAP_SUBTEXT), width * 0.42f, TextAlignment.LEFT);
        drawFittedText(canvas, x + width, y, 10, value, color(MAP_TEXT), width * 0.58f, TextAlignment.RIGHT);
    }
    static String displayEnumValue(String value) {
        String lower = value.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return lower.isEmpty() ? "" : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
