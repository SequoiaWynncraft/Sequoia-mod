package com.seqwawa.seq.utils.rendering;

import java.awt.Color;
import java.util.List;

public interface UiCanvas {
    UiRenderMetrics metrics();

    void fillRect(float x, float y, float width, float height, Color color);

    default void fillSteppedRect(float x, float y, float width, float height, float pixel, Color color, Color edge) {
        if (width <= 0 || height <= 0) return;
        float p = Math.min(pixel, Math.min(width, height) / 8);
        if (edge != null) {
            fillRect(x + 3 * p, y, width - 6 * p, p, edge);
            fillRect(x + 3 * p, y + height - p, width - 6 * p, p, edge);
            for (int row = 1; row <= 3; row++) {
                float left = x + (3 - row) * p;
                float right = x + width - (5 - row) * p;
                float bottom = y + height - (row + 1) * p;
                fillRect(left, y + row * p, 2 * p, p, edge);
                fillRect(right, y + row * p, 2 * p, p, edge);
                fillRect(left, bottom, 2 * p, p, edge);
                fillRect(right, bottom, 2 * p, p, edge);
            }
            fillRect(x, y + 4 * p, p, height - 8 * p, edge);
            fillRect(x + width - p, y + 4 * p, p, height - 8 * p, edge);
            x += p;
            y += p;
            width -= 2 * p;
            height -= 2 * p;
        }
        for (int row = 0; row < 3; row++) {
            float inset = (3 - row) * p;
            float span = width - 2 * inset;
            fillRect(x + inset, y + row * p, span, p, color);
            fillRect(x + inset, y + height - (row + 1) * p, span, p, color);
        }
        fillRect(x, y + 3 * p, width, height - 6 * p, color);
    }

    void fillRoundedRect(float x, float y, float width, float height, float radius, Color color);

    void strokeRect(float x, float y, float width, float height, float thickness, Color color);

    void strokeLine(float x1, float y1, float x2, float y2, float thickness, Color color);

    void fillCircle(float centerX, float centerY, float radius, Color color);

    default void fillCircles(List<Circle> circles, Color color) {
        for (Circle circle : circles) {
            fillCircle(circle.centerX(), circle.centerY(), circle.radius(), color);
        }
    }

    void strokeCircle(float centerX, float centerY, float radius, float thickness, Color color);

    void fillAndStrokePolygon(List<Point> points, Color fill, Color stroke, float strokeWidth, boolean closed);

    default void fillAndStrokePolygons(List<Polygon> polygons, Color fill, Color stroke, float strokeWidth) {
        for (Polygon polygon : polygons) {
            List<Point> translated = polygon.points().stream()
                    .map(point -> new Point(point.x() + polygon.offsetX(), point.y() + polygon.offsetY()))
                    .toList();
            fillAndStrokePolygon(translated, fill, stroke, strokeWidth, polygon.closed());
        }
    }

    void fillHorizontalGradient(
            float x, float y, float width, float height, Color startColor, Color endColor);

    void fillVerticalGradient(
            float x, float y, float width, float height, Color startColor, Color endColor);

    void fillCurrentPathWithVerticalGradient(float y, float height, Color start, Color end);

    void drawImage(UiImage image, float x, float y, float width, float height, float alpha);

    default void drawImageTile(UiImage image, float x, float y, float width, float height, float alpha) {
        drawImage(image, x, y, width, height, alpha);
    }

    void fillCurrentPathWithImage(UiImage image, float x, float y, float width, float height, float alpha);

    void beginPixelRect(float x, float y, float width, float height);

    void beginPath();

    void closePath();

    void moveTo(float x, float y);

    void lineTo(float x, float y);

    void circle(float centerX, float centerY, float radius);

    void arc(float centerX, float centerY, float radius, float startAngle, float endAngle, ArcDirection direction);

    void fillPath(Color color);

    void strokePath(float thickness, Color color);

    void drawText(String text, float x, float y, TextStyle style);

    void save();

    void restore();

    void translate(float x, float y);

    void rotateDegrees(float angleDegrees);

    void scale(float x, float y);

    void scissor(float x, float y, float width, float height);

    void resetScissor();

    enum HorizontalAlign {
        LEFT,
        CENTER,
        RIGHT
    }

    enum VerticalAlign {
        TOP,
        MIDDLE,
        BOTTOM,
        BASELINE
    }

    enum ArcDirection {
        CLOCKWISE,
        COUNTER_CLOCKWISE
    }

    record TextStyle(
            String font,
            float size,
            Color color,
            HorizontalAlign horizontalAlign,
            VerticalAlign verticalAlign) {
        public TextStyle {
            if (font == null || font.isBlank()) {
                throw new IllegalArgumentException("font must not be blank");
            }
            if (!Float.isFinite(size) || size <= 0f) {
                throw new IllegalArgumentException("size must be positive");
            }
            if (color == null || horizontalAlign == null || verticalAlign == null) {
                throw new IllegalArgumentException("text style fields must not be null");
            }
        }
    }

    record Point(float x, float y) {
    }

    record Circle(float centerX, float centerY, float radius) {
    }

    record Polygon(List<Point> points, float offsetX, float offsetY, boolean closed) {
        public Polygon {
            points = List.copyOf(points);
        }
    }
}
