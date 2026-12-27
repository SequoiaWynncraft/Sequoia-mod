package com.seqwawa.seq.ui;

import java.util.List;
import java.util.TreeSet;

record HudSnap(float x, float y, Guide across, Guide down) {
    static final float GAP = 12;
    private static final float GRIP = 2;

    record Guide(float at, float from, float to, float place) {
        boolean same(Guide other) {
            return other != null && other.at == at && other.place == place;
        }
    }

    static HudSnap free(float x, float y) {
        return new HudSnap(x, y, null, null);
    }

    static HudSnap lines(UiBounds box, UiBounds room, List<UiBounds> others, float reach, HudSnap last) {
        var across = new Axis(box.x(), box.width(), reach, last == null ? null : last.across());
        var down = new Axis(box.y(), box.height(), reach, last == null ? null : last.down());
        float wide = room.right() + room.x(), tall = room.bottom() + room.y();
        across.offer(room.centerX() - box.width() / 2, room.centerX(), 0, tall);
        across.offer(room.x(), room.x(), 0, tall);
        across.offer(room.right() - box.width(), room.right(), 0, tall);
        down.offer(room.centerY() - box.height() / 2, room.centerY(), 0, wide);
        down.offer(room.y(), room.y(), 0, wide);
        down.offer(room.bottom() - box.height(), room.bottom(), 0, wide);
        for (UiBounds other : others) {
            float top = Math.min(box.y(), other.y()), bottom = Math.max(box.bottom(), other.bottom());
            float left = Math.min(box.x(), other.x()), right = Math.max(box.right(), other.right());
            across.beside(other.x(), other.width(), top, bottom);
            down.beside(other.y(), other.height(), left, right);
            if (box.x() < other.right() && box.right() > other.x()) {
                down.offer(other.bottom() + GAP, other.bottom(), left, right);
                down.offer(other.y() - GAP - box.height(), other.y(), left, right);
            }
            if (box.y() < other.bottom() && box.bottom() > other.y()) {
                across.offer(other.right() + GAP, other.right(), top, bottom);
                across.offer(other.x() - GAP - box.width(), other.x(), top, bottom);
            }
        }
        return new HudSnap(across.place, down.place, across.guide, down.guide);
    }

    static HudSnap grid(UiBounds box, UiBounds room, float cell) {
        float wide = room.right() + room.x(), tall = room.bottom() + room.y();
        Guide across = cell(box.x(), box.width(), room.x(), room.right(), room.centerX(), cell, tall);
        Guide down = cell(box.y(), box.height(), room.y(), room.bottom(), room.centerY(), cell, wide);
        return new HudSnap(across.place(), down.place(), across, down);
    }

    private static Guide cell(float start, float size, float least, float most, float middle, float cell, float length) {
        float lead = start + size / 2 > middle ? size : 0;
        float line = middle + Math.round((start + lead - middle) / cell) * cell;
        float place = Math.clamp(line - lead, least, Math.max(least, most - size));
        return new Guide(place + lead, 0, length, place);
    }

    static float jump(float start, float size, float least, float most, List<float[]> others, int way) {
        var stops = new TreeSet<>(List.of(least, (least + most - size) / 2, most - size));
        for (float[] other : others) {
            stops.add(other[0]);
            stops.add(other[0] + other[1] - size);
            stops.add(other[0] + (other[1] - size) / 2);
        }
        stops.removeIf(stop -> stop < least || stop > most - size);
        Float next = way > 0 ? stops.higher(start + 0.5f) : stops.lower(start - 0.5f);
        return next == null ? way > 0 ? most - size : least : next;
    }

    private static final class Axis {
        private final float start;
        private final float size;
        private final Guide held;
        private float place;
        private float best;
        private Guide guide;

        Axis(float start, float size, float reach, Guide held) {
            this.start = start;
            this.size = size;
            this.held = held;
            place = start;
            best = reach;
        }

        void offer(float to, float line, float from, float until) {
            var offered = new Guide(line, from, until, to);
            float away = Math.abs(to - start) - (offered.same(held) ? GRIP : 0);
            if (away >= best) return;
            best = away;
            place = to;
            guide = offered;
        }

        void beside(float other, float length, float from, float until) {
            offer(other, other, from, until);
            offer(other + length - size, other + length, from, until);
            offer(other + (length - size) / 2, other + length / 2, from, until);
        }
    }
}
