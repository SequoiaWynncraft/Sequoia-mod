package com.seqwawa.seq.utils.rendering.mesh;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Objects;
import org.joml.Matrix3x2f;

final class MeshCanvas extends MeshPath {
    private static final Matrix3x2f IDENTITY = new Matrix3x2f();
    record Clip(int left, int top, int right, int bottom) {}
    record Batch(UiImage image, Clip clip, int first) {}

    private static final class State {
        final Matrix3x2f transform = new Matrix3x2f();
        Clip clip;
        float alpha = 1;
    }

    private final UiFonts fonts;
    private final ArrayList<State> stack = new ArrayList<>();
    private final State state = new State();
    private int depth;
    private UiRenderMetrics metrics;
    private VertexConsumer vertices;
    private UiImage white;
    private boolean solid;
    private Batch batch;
    private int count;
    final ArrayList<Batch> batches = new ArrayList<>();

    MeshCanvas(UiFonts fonts) {
        this.fonts = fonts;
    }

    void begin(UiRenderMetrics metrics, VertexConsumer vertices, UiImage white) {
        this.metrics = metrics;
        this.vertices = vertices;
        this.white = white;
        batch = null;
        batches.clear();
        count = 0;
        reset();
    }

    void reset() {
        depth = 0;
        state.transform.identity();
        state.clip = null;
        state.alpha = 1;
        beginPath();
    }

    @Override public UiRenderMetrics metrics() { return metrics; }

    @Override float rasterScale() {
        var t = state.transform;
        return metrics.pixelRatio() * (float) Math.sqrt(Math.abs(t.determinant()));
    }

    @Override public void save() {
        if (depth == stack.size()) stack.add(new State());
        var saved = stack.get(depth++);
        saved.transform.set(state.transform);
        saved.clip = state.clip;
        saved.alpha = state.alpha;
    }

    @Override public void restore() {
        if (depth == 0) return;
        var saved = stack.get(--depth);
        state.transform.set(saved.transform);
        state.clip = saved.clip;
        state.alpha = saved.alpha;
    }

    @Override public void fade(float alpha) { state.alpha *= Math.clamp(alpha, 0, 1); }
    @Override public void translate(float x, float y) { state.transform.translate(x, y); }
    @Override public void rotateDegrees(float angle) { state.transform.rotate((float) Math.toRadians(angle)); }
    @Override public void scale(float x, float y) { state.transform.scale(x, y); }
    @Override public void resetScissor() { state.clip = null; }

    @Override public void scissor(float x, float y, float width, float height) {
        var t = state.transform;
        float w = Math.max(0, width) * .5f, h = Math.max(0, height) * .5f;
        float cx = t.m00 * (x + w) + t.m10 * (y + h) + t.m20;
        float cy = t.m01 * (x + w) + t.m11 * (y + h) + t.m21;
        float dx = Math.abs(t.m00) * w + Math.abs(t.m10) * h;
        float dy = Math.abs(t.m01) * w + Math.abs(t.m11) * h;
        float p = metrics.pixelRatio();
        state.clip = new Clip(Math.max(0, Math.round((cx - dx) * p)), Math.max(0, Math.round((cy - dy) * p)),
                Math.min(metrics.framebufferWidth(), Math.round((cx + dx) * p)),
                Math.min(metrics.framebufferHeight(), Math.round((cy + dy) * p)));
    }

    @Override void texture(UiImage image) {
        solid = image == null;
        bind(solid ? white : image, state.clip);
    }

    private void bind(UiImage image, Clip clip) {
        if (batch != null && batch.image == image && Objects.equals(batch.clip, clip)) return;
        batch = new Batch(image, clip, count);
        batches.add(batch);
    }

    @Override void vertex(float x, float y, float u, float v, int argb) {
        var t = state.transform;
        if (solid) u = v = UiFonts.WHITE_UV;
        if (state.alpha < 1) argb = Math.round((argb >>> 24) * state.alpha) << 24 | argb & 0xffffff;
        vertices.addVertex(x * t.m00 + y * t.m10 + t.m20, x * t.m01 + y * t.m11 + t.m21, 0)
                .setUv(u, v).setColor(argb);
        count++;
    }

    private void quad(float x, float y, float right, float bottom, float u, float v, float u1, float v1,
                      int tl, int tr, int br, int bl) {
        vertex(x, y, u, v, tl);
        vertex(right, y, u1, v, tr);
        vertex(right, bottom, u1, v1, br);
        vertex(right, bottom, u1, v1, br);
        vertex(x, bottom, u, v1, bl);
        vertex(x, y, u, v, tl);
    }

    @Override public void fillRect(float x, float y, float w, float h, Color color) {
        if (color.getAlpha() == 0 || w == 0 || h == 0) return;
        texture(null);
        int c = color.getRGB();
        quad(x, y, x + w, y + h, 0, 0, 0, 0, c, c, c, c);
    }

    @Override public void fillHorizontalGradient(float x, float y, float w, float h, Color a, Color b) {
        texture(null);
        quad(x, y, x + w, y + h, 0, 0, 0, 0, a.getRGB(), b.getRGB(), b.getRGB(), a.getRGB());
    }

    @Override public void fillVerticalGradient(float x, float y, float w, float h, Color a, Color b) {
        texture(null);
        quad(x, y, x + w, y + h, 0, 0, 0, 0, a.getRGB(), a.getRGB(), b.getRGB(), b.getRGB());
    }

    @Override public void drawImage(UiImage image, float x, float y, float w, float h, float alpha) {
        if (alpha <= 0 || w == 0 || h == 0) return;
        texture(image);
        int tint = Math.round(Math.min(alpha, 1) * 255) << 24 | 0xffffff;
        quad(x, y, x + w, y + h, 0, 0, 1, 1, tint, tint, tint, tint);
    }

    @Override public void drawMask(UiImage mask, float x, float y, float w, float h, float u0, float v0, float u1, float v1,
                                   Color topLeft, Color topRight, Color bottomRight, Color bottomLeft) {
        if (mask == null || w == 0 || h == 0) return;
        texture(mask);
        quad(x, y, x + w, y + h, u0, v0, u1, v1, topLeft.getRGB(), topRight.getRGB(), bottomRight.getRGB(),
                bottomLeft.getRGB());
    }

    @Override public void drawText(String text, float x, float y, TextStyle style) {
        if (!text.isEmpty() && style.color().getAlpha() != 0) fonts.draw(this, text, x, y, style);
    }

    void glyph(UiImage image, float x, float y, float w, float h, float u, float v, float u1, float v1, int argb) {
        var clip = state.clip;
        if (clip != null && state.transform.equals(IDENTITY)) {
            float p = metrics.pixelRatio();
            float left = Math.max(x, clip.left / p), top = Math.max(y, clip.top / p);
            float right = Math.min(x + w, clip.right / p), bottom = Math.min(y + h, clip.bottom / p);
            if (right <= left || bottom <= top) return;
            float du = (u1 - u) / w, dv = (v1 - v) / h;
            solid = false;
            bind(image, null);
            quad(left, top, right, bottom, u + (left - x) * du, v + (top - y) * dv,
                    u1 - (x + w - right) * du, v1 - (y + h - bottom) * dv, argb, argb, argb, argb);
        } else {
            texture(image);
            quad(x, y, x + w, y + h, u, v, u1, v1, argb, argb, argb, argb);
        }
    }
}
