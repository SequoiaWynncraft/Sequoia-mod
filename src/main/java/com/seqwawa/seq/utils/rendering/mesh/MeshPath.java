package com.seqwawa.seq.utils.rendering.mesh;

import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.awt.Color;
import java.util.Arrays;
import java.util.List;

abstract class MeshPath implements UiCanvas {
    private float[] x = new float[64], y = new float[64];
    private int[] starts = new int[8];
    private int size, contours;
    private float[] levels = new float[0], upper = new float[0], lower = new float[0];

    abstract float rasterScale();
    abstract void texture(UiImage image);
    abstract void vertex(float x, float y, float u, float v, int argb);

    @Override public void beginPath() {
        size = contours = 0;
    }

    @Override public void moveTo(float px, float py) {
        if (contours == starts.length) starts = Arrays.copyOf(starts, contours * 2);
        starts[contours++] = size;
        lineTo(px, py);
    }

    @Override public void lineTo(float px, float py) {
        if (contours == 0) starts[contours++] = size;
        if (size > starts[contours - 1] && x[size - 1] == px && y[size - 1] == py) return;
        if (size == x.length) {
            x = Arrays.copyOf(x, size * 2);
            y = Arrays.copyOf(y, size * 2);
        }
        x[size] = px;
        y[size++] = py;
    }

    @Override public void closePath() {
        if (contours > 0) {
            int first = starts[contours - 1];
            lineTo(x[first], y[first]);
        }
    }

    @Override public void beginPixelRect(float left, float top, float width, float height) {
        beginPath();
        moveTo(left, top);
        lineTo(left + width, top);
        lineTo(left + width, top + height);
        lineTo(left, top + height);
        closePath();
    }

    @Override public void fillRoundedRect(float left, float top, float width, float height, float radius, Color color) {
        float r = Math.min(radius, Math.min(width, height) * .5f);
        if (r <= 0) {
            fillRect(left, top, width, height, color);
            return;
        }
        beginPath();
        double quarter = Math.PI / 2;
        curve(left + width - r, top + r, r, -quarter, quarter);
        curve(left + width - r, top + height - r, r, 0, quarter);
        curve(left + r, top + height - r, r, quarter, quarter);
        curve(left + r, top + r, r, Math.PI, quarter);
        fillPath(color);
    }

    @Override public void fillCircle(float cx, float cy, float radius, Color color) {
        beginPath();
        circle(cx, cy, radius);
        fillPath(color);
    }

    @Override public void strokeCircle(float cx, float cy, float radius, float thickness, Color color) {
        if (thickness >= 2 * radius) {
            fillCircle(cx, cy, radius + thickness / 2, color);
            return;
        }
        beginPath();
        circle(cx, cy, radius);
        strokePath(thickness, color);
    }

    @Override public void circle(float cx, float cy, float radius) {
        if (radius <= 0) return;
        moveTo(cx + radius, cy);
        curve(cx, cy, radius, 0, Math.TAU);
        closePath();
    }

    @Override public void arc(float cx, float cy, float radius, float start, float end, ArcDirection direction) {
        double sweep = end - start;
        double turn = direction == ArcDirection.CLOCKWISE ? Math.TAU : -Math.TAU;
        if (Math.abs(sweep) >= Math.TAU) sweep = turn;
        else if (turn * sweep < 0) sweep += turn;
        curve(cx, cy, radius, start, sweep);
    }

    private void curve(float cx, float cy, float radius, double start, double sweep) {
        double quarterSteps = Math.clamp(Math.ceil(Math.sqrt(radius * rasterScale() * 1.25)), 2, 128);
        int n = Math.max(1, (int) Math.ceil(quarterSteps * Math.abs(sweep) * 4 / Math.TAU));
        double cos = Math.cos(sweep / n), sin = Math.sin(sweep / n);
        double dx = radius * Math.cos(start), dy = radius * Math.sin(start);
        float firstX = (float) (cx + dx), firstY = (float) (cy + dy);
        for (int i = 0; i < n; i++) {
            lineTo((float) (cx + dx), (float) (cy + dy));
            double next = dx * cos - dy * sin;
            dy = dx * sin + dy * cos;
            dx = next;
        }
        if (Math.abs(sweep) == Math.TAU) lineTo(firstX, firstY);
        else lineTo((float) (cx + dx), (float) (cy + dy));
    }

    @Override public void fillAndStrokePolygons(List<Polygon> polygons, Color fill, Color stroke, float width) {
        for (Polygon polygon : polygons) {
            polygon(polygon.points(), polygon.offsetX(), polygon.offsetY(), fill, stroke, width, polygon.closed());
        }
    }

    @Override public void fillAndStrokePolygon(List<Point> points, Color fill, Color stroke, float width, boolean closed) {
        polygon(points, 0, 0, fill, stroke, width, closed);
    }

    private void polygon(List<Point> points, float dx, float dy, Color fill, Color stroke, float width, boolean closed) {
        beginPath();
        for (Point point : points) lineTo(point.x() + dx, point.y() + dy);
        if (closed) closePath();
        if (fill != null) fillPath(fill);
        if (stroke != null && width > 0) strokePath(width, stroke);
    }

    @Override public void fillPath(Color color) {
        paint(null, 0, 0, 0, 0, color.getRGB(), color.getRGB());
    }

    @Override public void fillCurrentPathWithImage(UiImage image, float left, float top, float w, float h, float alpha) {
        if (w == 0 || h == 0 || alpha <= 0) return;
        int tint = Math.round(Math.min(alpha, 1) * 255) << 24 | 0xffffff;
        paint(image, left, top, w, h, tint, tint);
    }

    @Override public void fillCurrentPathWithVerticalGradient(float top, float height, Color start, Color end) {
        if (height == 0) {
            fillPath(start);
            return;
        }
        paint(null, 0, top, 0, height, start.getRGB(), end.getRGB());
    }

    private int limit(int contour) {
        return contour + 1 == contours ? size : starts[contour + 1];
    }

    private boolean closed(int first, int end) {
        return x[first] == x[end - 1] && y[first] == y[end - 1];
    }

    private void paint(UiImage image, float left, float top, float w, float h, int start, int end) {
        if (size < 3 || ((start | end) >>> 24) == 0) return;
        texture(image);
        float du = image == null ? 0 : 1 / w, dv = image == null ? 0 : 1 / h;
        for (int c = 0; c < contours; c++) {
            int first = starts[c], last = limit(c);
            if (closed(first, last)) last--;
            if (last - first < 3) continue;
            if (start != end || !convex(first, last)) {
                bands(first, last, left, top, du, dv, h, start, end);
                continue;
            }
            for (int i = first + 2; i < last; i++) {
                vertex(x[first], y[first], (x[first] - left) * du, (y[first] - top) * dv, start);
                vertex(x[i - 1], y[i - 1], (x[i - 1] - left) * du, (y[i - 1] - top) * dv, start);
                vertex(x[i], y[i], (x[i] - left) * du, (y[i] - top) * dv, start);
            }
        }
    }

    private boolean convex(int first, int last) {
        float sign = 0;
        int a = last - 2, b = last - 1;
        for (int i = first; i < last; i++) {
            float turn = (x[b] - x[a]) * (y[i] - y[b]) - (y[b] - y[a]) * (x[i] - x[b]);
            if (sign * turn < 0) return false;
            if (turn != 0) sign = turn;
            a = b;
            b = i;
        }
        return true;
    }

    private void bands(int first, int last, float left, float top, float du, float dv, float height, int start, int end) {
        if (levels.length < last - first + 2) {
            levels = new float[x.length + 2];
            upper = new float[x.length];
            lower = new float[x.length];
        }
        int count = last - first;
        System.arraycopy(y, first, levels, 0, count);
        if (start != end) {
            levels[count++] = top;
            levels[count++] = top + height;
        }
        Arrays.sort(levels, 0, count);
        for (int row = 1; row < count; row++) {
            float a = levels[row - 1], b = levels[row];
            if (a == b) continue;
            int edges = 0;
            for (int i = first, j = last - 1; i < last; j = i++) {
                if (Math.min(y[i], y[j]) > a || Math.max(y[i], y[j]) < b) continue;
                float slope = (x[j] - x[i]) / (y[j] - y[i]);
                upper[edges] = x[i] + (a - y[i]) * slope;
                lower[edges++] = x[i] + (b - y[i]) * slope;
            }
            Arrays.sort(upper, 0, edges);
            Arrays.sort(lower, 0, edges);
            int ca = start == end ? start : interpolate(start, end, (a - top) / height);
            int cb = start == end ? end : interpolate(start, end, (b - top) / height);
            for (int i = 1; i < edges; i += 2) {
                float l = upper[i - 1], r = upper[i], u = lower[i - 1], v = lower[i];
                float va = (a - top) * dv, vb = (b - top) * dv;
                vertex(l, a, (l - left) * du, va, ca);
                vertex(r, a, (r - left) * du, va, ca);
                vertex(v, b, (v - left) * du, vb, cb);
                vertex(v, b, (v - left) * du, vb, cb);
                vertex(u, b, (u - left) * du, vb, cb);
                vertex(l, a, (l - left) * du, va, ca);
            }
        }
    }

    private static int interpolate(int a, int b, float t) {
        if (t <= 0) return a;
        if (t >= 1) return b;
        int value = 0;
        for (int s = 0; s <= 24; s += 8) {
            int channel = (a >>> s) & 255;
            value |= Math.round(channel + (((b >>> s) & 255) - channel) * t) << s;
        }
        return value;
    }

    @Override public void strokeRect(float x, float y, float width, float height, float thickness, Color color) {
        if (thickness <= 0) return;
        float left = x - thickness / 2, top = y - thickness / 2;
        if (Math.min(width, height) <= thickness) {
            fillRect(left, top, width + thickness, height + thickness, color);
            return;
        }
        fillRect(left, top, width + thickness, thickness, color);
        fillRect(left, top + height, width + thickness, thickness, color);
        fillRect(left, top + thickness, thickness, height - thickness, color);
        fillRect(left + width, top + thickness, thickness, height - thickness, color);
    }

    @Override public void strokeLine(float x1, float y1, float x2, float y2, float thickness, Color color) {
        beginPath();
        moveTo(x1, y1);
        lineTo(x2, y2);
        strokePath(thickness, color);
    }

    @Override public void strokePath(float thickness, Color color) {
        if (size < 2 || thickness <= 0 || color.getAlpha() == 0) return;
        float scale = rasterScale();
        if (scale <= 0) return;
        texture(null);
        float pixel = 1 / scale;
        float core = Math.max(0, (thickness - pixel) / 2);
        int ink = color.getRGB(), clear = ink & 0xffffff;
        if (thickness < pixel) ink = clear | Math.round(color.getAlpha() * thickness / pixel) << 24;
        for (int c = 0; c < contours; c++) {
            int first = starts[c], end = limit(c);
            if (end - first < 2) continue;
            boolean loop = closed(first, end);
            float nx = 0, ny = 0, mx = 0, my = 0;
            if (loop) {
                float dx = x[first] - x[end - 2], dy = y[first] - y[end - 2];
                float length = (float) Math.sqrt(dx * dx + dy * dy);
                nx = -dy / length;
                ny = dx / length;
            }
            for (int i = first; i < end; i++) {
                float nextX = nx, nextY = ny;
                if (i + 1 < end || loop) {
                    int j = i + 1 < end ? i + 1 : first + 1;
                    float dx = x[j] - x[i], dy = y[j] - y[i];
                    float length = (float) Math.sqrt(dx * dx + dy * dy);
                    nextX = -dy / length;
                    nextY = dx / length;
                }
                float miter = 1 / Math.max(.125f, 1 + nx * nextX + ny * nextY);
                float ex = (nx + nextX) * miter, ey = (ny + nextY) * miter;
                if (i > first) {
                    if (core > 0) strip(i, mx, my, ex, ey, -core, core, ink, ink);
                    strip(i, mx, my, ex, ey, core, core + pixel, ink, clear);
                    strip(i, mx, my, ex, ey, -core - pixel, -core, clear, ink);
                }
                nx = nextX;
                ny = nextY;
                mx = ex;
                my = ey;
            }
        }
    }

    private void strip(int i, float nx, float ny, float mx, float my, float a, float b, int ca, int cb) {
        float x0 = x[i - 1], y0 = y[i - 1], x1 = x[i], y1 = y[i];
        vertex(x0 + nx * a, y0 + ny * a, 0, 0, ca);
        vertex(x1 + mx * a, y1 + my * a, 0, 0, ca);
        vertex(x1 + mx * b, y1 + my * b, 0, 0, cb);
        vertex(x1 + mx * b, y1 + my * b, 0, 0, cb);
        vertex(x0 + nx * b, y0 + ny * b, 0, 0, cb);
        vertex(x0 + nx * a, y0 + ny * a, 0, 0, ca);
    }
}
