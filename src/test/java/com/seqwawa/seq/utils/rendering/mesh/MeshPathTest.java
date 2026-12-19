package com.seqwawa.seq.utils.rendering.mesh;

import static org.junit.jupiter.api.Assertions.*;

import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MeshPathTest extends MeshPath {
    private record Vertex(float x, float y, float u, float v, int argb) {
        float side(Vertex b, float px, float py) {
            return (b.x - x) * (py - y) - (b.y - y) * (px - x);
        }
    }

    private final List<Vertex> vertices = new ArrayList<>();

    private List<Integer> layers(float x, float y) {
        List<Integer> inks = new ArrayList<>();
        for (int i = 0; i < vertices.size(); i += 3) {
            var a = vertices.get(i);
            var b = vertices.get(i + 1);
            var c = vertices.get(i + 2);
            float ab = a.side(b, x, y);
            if (ab * b.side(c, x, y) > 0 && ab * c.side(a, x, y) > 0) inks.add(a.argb);
        }
        return inks;
    }

    @Test
    void overlappingCirclesAndTranslatedPolygonsKeepBothLayersOfInk() {
        var ink = new Color(255, 0, 0, 128);
        fillCircles(List.of(new Circle(18, 20, 10), new Circle(26, 20, 10)), ink);
        var square = List.of(new Point(0, 0), new Point(18, 0), new Point(18, 18), new Point(0, 18));
        fillAndStrokePolygons(List.of(new Polygon(square, 38, 48, true), new Polygon(square, 46, 48, true)),
                ink, null, 0);
        for (int y : List.of(20, 56)) {
            int x = y == 20 ? 12 : 40;
            assertEquals(List.of(ink.getRGB()), layers(x + .25f, y + .5f));
            assertEquals(List.of(ink.getRGB(), ink.getRGB()), layers(x + 10.25f, y + .5f));
        }
    }

    @Test
    void concaveHullsLeaveTheGapOpenInEitherWinding() {
        var hull = List.of(new Point(0, 0), new Point(6, 0), new Point(6, 5), new Point(4, 5),
                new Point(4, 1), new Point(2, 1), new Point(2, 5), new Point(0, 5));
        for (var points : List.of(hull, hull.reversed())) {
            vertices.clear();
            fillAndStrokePolygon(points, Color.RED, null, 0, true);
            assertEquals(1, layers(.5f, 4).size());
            assertEquals(1, layers(5, 4).size());
            assertTrue(layers(3, 4).isEmpty());
        }
    }

    @Test
    void dashedRangeDoesNotConnectSeparateSegments() {
        beginPath();
        moveTo(0, 0);
        lineTo(2, 0);
        moveTo(4, 0);
        lineTo(6, 0);
        strokePath(2, Color.GREEN);
        assertEquals(1, layers(.5f, 0).size());
        assertTrue(layers(3, 0).isEmpty());
        assertEquals(1, layers(4.5f, 0).size());
    }

    @Test
    void frameBandReusesItsPathAndClampsTheFade() {
        beginPixelRect(1, 0, 10, 30);
        fillPath(Color.RED);
        fillCurrentPathWithVerticalGradient(10, 10, Color.GREEN, Color.BLUE);
        assertEquals(List.of(Color.RED.getRGB(), Color.GREEN.getRGB()), layers(6, 1));
        assertEquals(List.of(Color.RED.getRGB(), Color.BLUE.getRGB()), layers(6, 29));
    }

    @Test
    void clockwiseRaidSectorKeepsTheOriginalImageCoordinates() {
        record Icon(int width, int height) implements UiImage {}
        beginPath();
        moveTo(10, 10);
        arc(10, 10, 10, 0, (float) Math.PI / 2, ArcDirection.CLOCKWISE);
        closePath();
        fillCurrentPathWithImage(new Icon(20, 20), 0, 0, 20, 20, 1);
        assertEquals(1, layers(12, 14).size());
        assertTrue(layers(12, 6).isEmpty());
        for (var v : vertices) {
            assertEquals(v.x / 20, v.u, 1e-6);
            assertEquals(v.y / 20, v.v, 1e-6);
        }
    }

    @Override void vertex(float x, float y, float u, float v, int argb) {
        vertices.add(new Vertex(x, y, u, v, argb));
    }

    @Override void texture(UiImage image) {}
    @Override float rasterScale() { return 2; }
    @Override public UiRenderMetrics metrics() { return new UiRenderMetrics(100, 100, 1, 1); }
    @Override public void fillRect(float x, float y, float w, float h, Color c) {}
    @Override public void fillHorizontalGradient(float x, float y, float w, float h, Color a, Color b) {}
    @Override public void fillVerticalGradient(float x, float y, float w, float h, Color a, Color b) {}
    @Override public void drawImage(UiImage image, float x, float y, float w, float h, float alpha) {}
    @Override public void drawText(String s, float x, float y, TextStyle style) {}
    @Override public void save() {}
    @Override public void restore() {}
    @Override public void translate(float x, float y) {}
    @Override public void rotateDegrees(float angle) {}
    @Override public void scale(float x, float y) {}
    @Override public void scissor(float x, float y, float w, float h) {}
    @Override public void resetScissor() {}
}
